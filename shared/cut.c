#include "cut.h"
#include <libavcodec/avcodec.h>
#include <string.h>

static int fits_mp4(const AVCodecParameters *c)
{
    switch (c->codec_id) {
    case AV_CODEC_ID_H264: case AV_CODEC_ID_HEVC: case AV_CODEC_ID_AV1: case AV_CODEC_ID_VP9:
    case AV_CODEC_ID_AAC: case AV_CODEC_ID_MP3: case AV_CODEC_ID_AC3: case AV_CODEC_ID_EAC3:
        return 1;
    default:
        return 0;
    }
}

static int is_picture(const AVStream *s)
{
    return s->codecpar->codec_type == AVMEDIA_TYPE_VIDEO && !(s->disposition & (AV_DISPOSITION_ATTACHED_PIC | AV_DISPOSITION_TIMED_THUMBNAILS));
}

static int seek_to(AVFormatContext *in, int stream, int64_t ts)
{
    // near the start a TS file finds nothing to step back to, so it is read from its first byte
    int64_t us = stream >= 0 ? av_rescale_q(ts, in->streams[stream]->time_base, AV_TIME_BASE_Q) : ts;
    if (in->start_time != AV_NOPTS_VALUE && us < in->start_time + AV_TIME_BASE / 2 && (in->iformat->flags & AVFMT_TS_DISCONT)
        && !(in->iformat->flags & AVFMT_NO_BYTE_SEEK) && av_seek_frame(in, -1, 0, AVSEEK_FLAG_BYTE) >= 0) return 0;
    if (av_seek_frame(in, stream, ts, AVSEEK_FLAG_BACKWARD) >= 0) return 0;
    return av_seek_frame(in, -1, in->start_time != AV_NOPTS_VALUE ? in->start_time : 0, AVSEEK_FLAG_BACKWARD);
}

const char *owl_cut_kind(AVFormatContext *in)
{
    // AVI files keep no display times, and the mp4 writer needs them
    if (in->iformat && strstr(in->iformat->name, "avi")) return "mkv";
    int v = av_find_best_stream(in, AVMEDIA_TYPE_VIDEO, -1, -1, NULL, 0);
    if (v >= 0 && !fits_mp4(in->streams[v]->codecpar)) return "mkv";
    for (unsigned i = 0; i < in->nb_streams; i++)
        if (in->streams[i]->codecpar->codec_type == AVMEDIA_TYPE_AUDIO && !fits_mp4(in->streams[i]->codecpar)) return "mkv";
    return "mp4";
}

int owl_cut(AVFormatContext *in, AVIOContext *pb, const char *path, const char *kind, double from, double to,
            const volatile int *cancel, void (*progress)(void *, double), void *user)
{
    int mp4 = !strcmp(kind, "mp4"), result = OWL_CUT_WRITE, opened = 0, wrote = 0, started = 0;
    AVFormatContext *out = NULL;
    AVPacket *p = av_packet_alloc();
    int *map = av_malloc_array(in->nb_streams, sizeof(int)), *done = av_calloc(in->nb_streams, sizeof(int));
    int64_t *last = av_malloc_array(in->nb_streams, sizeof(int64_t));
    int video = av_find_best_stream(in, AVMEDIA_TYPE_VIDEO, -1, -1, NULL, 0);
    double base = in->start_time != AV_NOPTS_VALUE ? in->start_time / (double)AV_TIME_BASE : 0;
    double a = base + from, b = base + to, shown = -1;
    if (!p || !map || !done || !last || to <= from) goto end;
    if (video >= 0 && !is_picture(in->streams[video])) video = -1;

    if (avformat_alloc_output_context2(&out, NULL, mp4 ? "mp4" : "matroska", path) < 0) goto end;
    for (unsigned i = 0; i < in->nb_streams; i++) {
        AVStream *s = in->streams[i];
        enum AVMediaType t = s->codecpar->codec_type;
        int keep = (int)i == video || t == AVMEDIA_TYPE_AUDIO
                || (t == AVMEDIA_TYPE_SUBTITLE && (mp4 ? s->codecpar->codec_id == AV_CODEC_ID_MOV_TEXT : s->codecpar->codec_id != AV_CODEC_ID_MOV_TEXT));
        map[i] = -1;
        last[i] = AV_NOPTS_VALUE;
        s->discard = keep ? AVDISCARD_DEFAULT : AVDISCARD_ALL;
        if (!keep) continue;
        AVStream *o = avformat_new_stream(out, NULL);
        if (!o || avcodec_parameters_copy(o->codecpar, s->codecpar) < 0) goto end;
        o->codecpar->codec_tag = mp4 && s->codecpar->codec_id == AV_CODEC_ID_HEVC ? MKTAG('h', 'v', 'c', '1') : 0;
        o->time_base = s->time_base;
        o->avg_frame_rate = s->avg_frame_rate;
        o->sample_aspect_ratio = s->sample_aspect_ratio;
        o->disposition = s->disposition;
        av_dict_copy(&o->metadata, s->metadata, 0);
        map[i] = o->index;
    }
    if (!out->nb_streams) { result = OWL_CUT_EMPTY; goto end; }

    if (pb) { out->pb = pb; out->flags |= AVFMT_FLAG_CUSTOM_IO; }
    else if (avio_open(&out->pb, path, AVIO_FLAG_WRITE) < 0) goto end;
    opened = !pb;

    // نبدأ من أقرب صورة كاملة قبل البداية. في mp4 اللي قبل البداية بيتسجّل إنه ميتعرضش، فالمقطع يبدأ من مكانه بالظبط
    for (int back = 0; back < 5; back++) {   // some files (TS) land in the middle of a group of pictures: step further back
        double want = a - (back ? 2 << (2 * back - 1) : 0);
        int64_t ts = (int64_t)(want * AV_TIME_BASE);
        if (video >= 0) ts = (int64_t)(want / av_q2d(in->streams[video]->time_base));
        if (seek_to(in, video, ts) < 0 && from > 1) { result = OWL_CUT_READ; goto end; }
        if (video < 0) break;
        double key = -1;
        while (key < 0 && av_read_frame(in, p) >= 0) {
            if (p->stream_index == video && (p->flags & AV_PKT_FLAG_KEY)) key = (p->pts != AV_NOPTS_VALUE ? p->pts : p->dts) * av_q2d(in->streams[video]->time_base);
            av_packet_unref(p);
        }
        int early = key >= 0 && key <= a + .02;
        seek_to(in, video, ts);
        if (early || want <= base) break;
    }
    AVDictionary *o = NULL;
    if (mp4) av_dict_set(&o, "movflags", "+faststart", 0);
    if (mp4 && pb && !(pb->seekable & AVIO_SEEKABLE_NORMAL)) av_dict_free(&o);
    if (mp4 && pb) av_dict_free(&o); // faststart has to reopen the file by its name
    int head = avformat_write_header(out, &o);
    av_dict_free(&o);
    if (head < 0) goto end;

    result = OWL_CUT_OK;
    while (1) {
        if (cancel && *cancel) { result = OWL_CUT_CANCELLED; break; }
        int r = av_read_frame(in, p);
        if (r < 0) break;
        int i = p->stream_index;
        if (i >= (int)in->nb_streams || map[i] < 0 || done[i]) { av_packet_unref(p); goto check; }
        AVStream *s = in->streams[i];
        double tb = av_q2d(s->time_base);
        int64_t t = p->dts != AV_NOPTS_VALUE ? p->dts : p->pts;
        if (t == AV_NOPTS_VALUE) { av_packet_unref(p); continue; }
        if (i == video && !started) {
            if (!(p->flags & AV_PKT_FLAG_KEY)) { av_packet_unref(p); continue; }
            started = 1;
        }
        double at = t * tb;
        if (at > b) { done[i] = 1; av_packet_unref(p); goto check; }
        if (i != video && at + p->duration * tb <= a - (mp4 ? 0 : .02)) { av_packet_unref(p); continue; }
        if (i == video && progress) {
            double f = (at - a) / (b - a);
            if (f > shown + .01) progress(user, shown = f < 0 ? 0 : f);
        }
        int64_t shift = (int64_t)(a / tb);
        if (p->pts != AV_NOPTS_VALUE) p->pts -= shift;
        if (p->dts != AV_NOPTS_VALUE) p->dts -= shift;
        AVStream *os = out->streams[map[i]];
        av_packet_rescale_ts(p, s->time_base, os->time_base);
        // files that keep no decoding times (MKV) get rising ones
        if (p->dts == AV_NOPTS_VALUE) p->dts = last[i] != AV_NOPTS_VALUE ? last[i] + 1 : p->pts - av_rescale_q(1, (AVRational){1, 10}, os->time_base);
        if (last[i] != AV_NOPTS_VALUE && p->dts <= last[i]) p->dts = last[i] + 1;
        if (p->pts != AV_NOPTS_VALUE && p->pts < p->dts) p->pts = p->dts;
        last[i] = p->dts;
        p->stream_index = os->index;
        p->pos = -1;
        r = av_interleaved_write_frame(out, p);
        av_packet_unref(p);
        if (r < 0 && r != AVERROR(EINVAL)) { result = OWL_CUT_WRITE; break; }
        if (r >= 0) wrote++;
        continue;
check:  {
            int left = 0;
            for (unsigned k = 0; k < in->nb_streams; k++)
                if (map[k] >= 0 && !done[k] && in->streams[k]->codecpar->codec_type != AVMEDIA_TYPE_SUBTITLE) left = 1;
            if (!left) break;
        }
    }
    if (av_write_trailer(out) < 0 && result == OWL_CUT_OK) result = OWL_CUT_WRITE;
    if (result == OWL_CUT_OK && !wrote) result = OWL_CUT_EMPTY;
    if (out->pb && out->pb->error < 0 && result == OWL_CUT_OK) result = OWL_CUT_WRITE;
end:
    if (opened) avio_closep(&out->pb);
    if (out) avformat_free_context(out);
    av_packet_free(&p);
    av_free(map);
    av_free(done);
    av_free(last);
    return result;
}
