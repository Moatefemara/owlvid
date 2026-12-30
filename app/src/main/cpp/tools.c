// صور من الفيديو، وقص مقطع، واستخراج الصوت MP3. كلها بتشتغل على رقم ملف مفتوح (fd) زي ما أندرويد بيدّيه.
#include "cut.h"
#include <android/bitmap.h>
#include <errno.h>
#include <jni.h>
#include <libavcodec/avcodec.h>
#include <libavutil/audio_fifo.h>
#include <libavutil/channel_layout.h>
#include <libavutil/display.h>
#include <libswresample/swresample.h>
#include <libswscale/swscale.h>
#include <math.h>
#include <stdlib.h>
#include <sys/stat.h>
#include <unistd.h>

extern JavaVM *owl_vm;

// ---------- قراءة وكتابة على fd ----------

typedef struct { int fd; int64_t at, size; } File;

static int file_read(void *u, uint8_t *b, int n)
{
    File *f = u;
    ssize_t r;
    do r = pread64(f->fd, b, (size_t)n, f->at); while (r < 0 && errno == EINTR);
    if (r < 0) return AVERROR(errno);
    if (r == 0) return AVERROR_EOF;
    f->at += r;
    return (int)r;
}

static int file_write(void *u, const uint8_t *b, int n)
{
    File *f = u;
    int left = n;
    while (left > 0) {
        ssize_t r = pwrite64(f->fd, b, (size_t)left, f->at);
        if (r < 0) { if (errno == EINTR) continue; return AVERROR(errno); }
        f->at += r; b += r; left -= (int)r;
    }
    if (f->at > f->size) f->size = f->at;
    return n;
}

static int64_t file_seek(void *u, int64_t o, int how)
{
    File *f = u;
    how &= ~AVSEEK_FORCE;
    if (how == AVSEEK_SIZE) return f->size;
    int64_t to = how == SEEK_SET ? o : how == SEEK_CUR ? f->at + o : f->size + o;
    if (to < 0) return AVERROR(EINVAL);
    return f->at = to;
}

static AVIOContext *io(int fd, int writes)
{
    File *f = av_mallocz(sizeof *f);
    struct stat64 st;
    f->fd = dup(fd);
    if (fstat64(fd, &st) == 0) f->size = writes ? 0 : st.st_size;
    int n = 1 << 16;
    return avio_alloc_context(av_malloc((size_t)n), n, writes, f, writes ? NULL : file_read, writes ? file_write : NULL, file_seek);
}

static void io_free(AVIOContext *c)
{
    if (!c) return;
    File *f = c->opaque;
    close(f->fd);
    av_free(f);
    av_freep(&c->buffer);
    avio_context_free(&c);
}

static AVFormatContext *open_fd(int fd)
{
    av_log_set_level(AV_LOG_QUIET);
    AVFormatContext *f = avformat_alloc_context();
    AVIOContext *pb = io(fd, 0);
    f->pb = pb;
    f->flags |= AVFMT_FLAG_GENPTS;
    if (avformat_open_input(&f, NULL, NULL, NULL) < 0) { io_free(pb); return NULL; }
    if (avformat_find_stream_info(f, NULL) < 0) { avformat_close_input(&f); io_free(pb); return NULL; }
    return f;
}

static void close_fd(AVFormatContext *f)
{
    if (!f) return;
    AVIOContext *pb = f->pb;
    avformat_close_input(&f);
    io_free(pb);
}

// ---------- صور ----------

typedef struct { AVFormatContext *f; AVCodecContext *dec; int v, rot; } Grab;

static int rotation(AVStream *s)
{
    for (int i = 0; i < s->codecpar->nb_coded_side_data; i++) {
        AVPacketSideData *d = &s->codecpar->coded_side_data[i];
        if (d->type != AV_PKT_DATA_DISPLAYMATRIX || d->size < 36) continue;
        double r = -av_display_rotation_get((const int32_t *)d->data);
        if (isnan(r)) return 0;
        int q = (int)lround(r / 90) * 90 % 360;
        return q < 0 ? q + 360 : q;
    }
    return 0;
}

static void grab_free(Grab *g)
{
    if (!g) return;
    avcodec_free_context(&g->dec);
    close_fd(g->f);
    free(g);
}

static Grab *grab_open(int fd)
{
    Grab *g = calloc(1, sizeof *g);
    if (!(g->f = open_fd(fd))) { free(g); return NULL; }
    g->v = -1;
    for (unsigned i = 0; i < g->f->nb_streams; i++) {
        AVStream *s = g->f->streams[i];
        int ok = g->v < 0 && s->codecpar->codec_type == AVMEDIA_TYPE_VIDEO && !(s->disposition & AV_DISPOSITION_ATTACHED_PIC);
        s->discard = ok ? AVDISCARD_DEFAULT : AVDISCARD_ALL;
        if (ok) g->v = (int)i;
    }
    if (g->v < 0) return g;
    AVStream *s = g->f->streams[g->v];
    g->rot = rotation(s);
    // هنا بنفك الضغط بالمعالج عشان ما ناخدش مكان الفيديو اللي شغّال
    const AVCodec *c = s->codecpar->codec_id == AV_CODEC_ID_AV1 ? avcodec_find_decoder_by_name("libdav1d") : avcodec_find_decoder(s->codecpar->codec_id);
    if (!c) return g;
    g->dec = avcodec_alloc_context3(c);
    avcodec_parameters_to_context(g->dec, s->codecpar);
    g->dec->thread_count = 2;
    g->dec->thread_type = FF_THREAD_SLICE;
    g->dec->skip_loop_filter = AVDISCARD_ALL;
    if (s->codecpar->width * s->codecpar->height >= 1920 * 1080 && c->max_lowres > 0) g->dec->lowres = 1;
    if (avcodec_open2(g->dec, c, NULL) < 0) avcodec_free_context(&g->dec);
    return g;
}

static AVFrame *grab_frame(Grab *g, double sec)
{
    if (!g->dec) return NULL;
    AVStream *s = g->f->streams[g->v];
    int64_t ts = (int64_t)(sec / av_q2d(s->time_base)) + (s->start_time != AV_NOPTS_VALUE ? s->start_time : 0);
    if (av_seek_frame(g->f, g->v, ts, AVSEEK_FLAG_BACKWARD) < 0) av_seek_frame(g->f, g->v, ts, AVSEEK_FLAG_ANY);
    avcodec_flush_buffers(g->dec);
    AVPacket *p = av_packet_alloc();
    AVFrame *f = av_frame_alloc();
    int got = 0, eof = 0;
    for (int n = 0; n < 300 && !got;) {
        if (!eof) {
            if (av_read_frame(g->f, p) < 0) { eof = 1; avcodec_send_packet(g->dec, NULL); }
            else {
                if (p->stream_index == g->v) { n++; avcodec_send_packet(g->dec, p); }
                av_packet_unref(p);
            }
        }
        while (avcodec_receive_frame(g->dec, f) == 0) {
            if (!(f->flags & AV_FRAME_FLAG_CORRUPT)) { got = 1; break; }
            av_frame_unref(f);
        }
        if (eof) break;
    }
    av_packet_free(&p);
    if (!got) av_frame_free(&f);
    return f;
}

#define FN(r, n) JNIEXPORT r JNICALL Java_com_owlvid_player_Native_##n

FN(jlong, grabOpen)(JNIEnv *env, jclass c, jint fd) { (void)env; (void)c; return (jlong)(intptr_t)grab_open(fd); }
FN(void, grabClose)(JNIEnv *env, jclass c, jlong h) { (void)env; (void)c; grab_free((Grab *)(intptr_t)h); }

// {المدة بالمللي، العرض، الطول، الدوران، فيه صورة، فيه صوت}
FN(jlongArray, grabInfo)(JNIEnv *env, jclass c, jlong h)
{
    (void)c;
    Grab *g = (Grab *)(intptr_t)h;
    jlong v[6] = {0};
    if (g) {
        v[0] = g->f->duration > 0 ? g->f->duration / 1000 : 0;
        if (g->v >= 0) {
            AVStream *s = g->f->streams[g->v];
            double w = s->codecpar->width;
            AVRational r = av_guess_sample_aspect_ratio(g->f, s, NULL);
            if (r.num > 0 && r.den > 0) w = w * r.num / r.den;
            v[1] = lround(w); v[2] = s->codecpar->height; v[3] = g->rot; v[4] = g->dec != NULL;
        }
        v[5] = av_find_best_stream(g->f, AVMEDIA_TYPE_AUDIO, -1, -1, NULL, 0) >= 0;
    }
    jlongArray a = (*env)->NewLongArray(env, 6);
    (*env)->SetLongArrayRegion(env, a, 0, 6, v);
    return a;
}

// بيرسم الصورة اللي عند الوقت ده جوّه الـ Bitmap (قبل الدوران)
FN(jboolean, grabAt)(JNIEnv *env, jclass c, jlong h, jlong ms, jobject bmp)
{
    (void)c;
    Grab *g = (Grab *)(intptr_t)h;
    AndroidBitmapInfo bi;
    void *px;
    if (!g || AndroidBitmap_getInfo(env, bmp, &bi) < 0 || bi.format != ANDROID_BITMAP_FORMAT_RGBA_8888) return JNI_FALSE;
    AVFrame *f = grab_frame(g, ms / 1000.0);
    if (!f) return JNI_FALSE;
    int ok = 0;
    struct SwsContext *s = sws_getContext(f->width, f->height, f->format, (int)bi.width, (int)bi.height, AV_PIX_FMT_RGBA, SWS_AREA, NULL, NULL, NULL);
    if (s) {
        int *inv, *tab, sr, dr, b, k, t;
        if (sws_getColorspaceDetails(s, &inv, &sr, &tab, &dr, &b, &k, &t) >= 0) {
            int cs = f->colorspace != AVCOL_SPC_UNSPECIFIED ? (int)f->colorspace : f->height >= 720 ? SWS_CS_ITU709 : SWS_CS_ITU601;
            sws_setColorspaceDetails(s, sws_getCoefficients(cs), f->color_range == AVCOL_RANGE_JPEG || sr, tab, dr, b, k, t);
        }
        if (AndroidBitmap_lockPixels(env, bmp, &px) >= 0) {
            uint8_t *d[4] = {px};
            int st[4] = {(int)bi.stride};
            ok = sws_scale(s, (const uint8_t *const *)f->data, f->linesize, 0, f->height, d, st) > 0;
            for (uint32_t y = 0; y < bi.height; y++) for (uint32_t x = 0; x < bi.width; x++) ((uint8_t *)px)[y * bi.stride + x * 4 + 3] = 255;
            AndroidBitmap_unlockPixels(env, bmp);
        }
        sws_freeContext(s);
    }
    av_frame_free(&f);
    return ok ? JNI_TRUE : JNI_FALSE;
}

// ---------- شغل طويل بيتوقف وبيبلّغ وصل لفين ----------

typedef struct { JNIEnv *env; jobject job; jmethodID tick; volatile int cancel; } Job;

static Job job_of(JNIEnv *env, jobject job)
{
    Job j = {env, job, (*env)->GetMethodID(env, (*env)->GetObjectClass(env, job), "tick", "(F)Z"), 0};
    return j;
}
static void tick(void *u, double f)
{
    Job *j = u;
    if (!(*j->env)->CallBooleanMethod(j->env, j->job, j->tick, (jfloat)f)) j->cancel = 1;
}

FN(jboolean, cutIsMp4)(JNIEnv *env, jclass c, jint fd)
{
    (void)env; (void)c;
    AVFormatContext *f = open_fd(fd);
    if (!f) return JNI_TRUE;
    int mp4 = owl_cut_kind(f)[1] == 'p';
    close_fd(f);
    return mp4 ? JNI_TRUE : JNI_FALSE;
}

FN(jint, cut)(JNIEnv *env, jclass c, jint in, jint out, jboolean mp4, jlong from, jlong to, jobject job)
{
    (void)c;
    AVFormatContext *f = open_fd(in);
    if (!f) return OWL_CUT_READ;
    AVIOContext *pb = io(out, 1);
    Job j = job_of(env, job);
    int r = owl_cut(f, pb, NULL, mp4 ? "mp4" : "mkv", from / 1000.0, to / 1000.0, &j.cancel, tick, &j);
    avio_flush(pb);
    io_free(pb);
    close_fd(f);
    return r;
}

// ---------- MP3 ----------

enum { MP3_OK = 0, MP3_CANCELLED = 1, MP3_OPEN = -1, MP3_NO_SOUND = -2, MP3_DECODE = -3, MP3_WRITE = -4 };

typedef struct {
    AVFormatContext *out; AVCodecContext *enc; SwrContext *swr; AVAudioFifo *fifo; AVStream *os; AVPacket *op; AVFrame *of; int64_t pts;
} Mp3;

static int mp3_write(Mp3 *m, AVFrame *f)
{
    if (avcodec_send_frame(m->enc, f) < 0) return 0;
    while (avcodec_receive_packet(m->enc, m->op) == 0) {
        m->op->stream_index = 0;
        av_packet_rescale_ts(m->op, m->enc->time_base, m->os->time_base);
        if (av_interleaved_write_frame(m->out, m->op) < 0) return 0;
    }
    return !(m->out->pb && m->out->pb->error < 0);
}

static int mp3_add(Mp3 *m, AVFrame *f, int last)
{
    int n = swr_get_out_samples(m->swr, f ? f->nb_samples : 0);
    if (n > 0) {
        uint8_t **b = NULL;
        int ls;
        if (av_samples_alloc_array_and_samples(&b, &ls, 2, n, m->enc->sample_fmt, 0) < 0) return 0;
        int got = swr_convert(m->swr, b, n, f ? (const uint8_t **)f->extended_data : NULL, f ? f->nb_samples : 0);
        if (got > 0) av_audio_fifo_write(m->fifo, (void **)b, got);
        av_freep(&b[0]);
        av_freep(&b);
        if (got < 0) return 0;
    }
    while (av_audio_fifo_size(m->fifo) >= m->enc->frame_size || (last && av_audio_fifo_size(m->fifo) > 0)) {
        int k = FFMIN(av_audio_fifo_size(m->fifo), m->enc->frame_size);
        m->of->nb_samples = k;
        m->of->format = m->enc->sample_fmt;
        m->of->sample_rate = m->enc->sample_rate;
        av_channel_layout_copy(&m->of->ch_layout, &m->enc->ch_layout);
        if (av_frame_get_buffer(m->of, 0) < 0) return 0;
        av_audio_fifo_read(m->fifo, (void **)m->of->data, k);
        m->of->pts = m->pts;
        m->pts += k;
        int ok = mp3_write(m, m->of);
        av_frame_unref(m->of);
        if (!ok) return 0;
    }
    return 1;
}

// from و to بالمللي، و to بصفر معناها الملف كله. track = -1 يعني الصوت الأساسي
FN(jint, mp3)(JNIEnv *env, jclass c, jint in, jint outFd, jlong from, jlong to, jobject job)
{
    (void)c;
    AVFormatContext *src = open_fd(in);
    if (!src) return MP3_OPEN;
    Mp3 m = {0};
    AVIOContext *pb = NULL;
    AVPacket *p = av_packet_alloc();
    AVFrame *f = av_frame_alloc();
    AVCodecContext *dec = NULL;
    const AVCodec *dc = NULL, *ec;
    Job j = job_of(env, job);
    int r = MP3_NO_SOUND, a = av_find_best_stream(src, AVMEDIA_TYPE_AUDIO, -1, -1, &dc, 0);
    m.op = av_packet_alloc();
    m.of = av_frame_alloc();
    if (a < 0 || !dc) goto end;
    AVStream *is = src->streams[a];
    for (unsigned i = 0; i < src->nb_streams; i++) src->streams[i]->discard = (int)i == a ? AVDISCARD_DEFAULT : AVDISCARD_ALL;
    r = MP3_DECODE;
    dec = avcodec_alloc_context3(dc);
    avcodec_parameters_to_context(dec, is->codecpar);
    dec->pkt_timebase = is->time_base;
    if (avcodec_open2(dec, dc, NULL) < 0) goto end;
    if (dec->ch_layout.order == AV_CHANNEL_ORDER_UNSPEC) av_channel_layout_default(&dec->ch_layout, dec->ch_layout.nb_channels);
    r = MP3_WRITE;
    if (!(ec = avcodec_find_encoder_by_name("libmp3lame"))) goto end;
    m.enc = avcodec_alloc_context3(ec);
    m.enc->sample_fmt = AV_SAMPLE_FMT_S16P;
    m.enc->sample_rate = dec->sample_rate == 44100 || dec->sample_rate == 32000 ? dec->sample_rate : dec->sample_rate % 11025 ? 48000 : 44100;
    av_channel_layout_default(&m.enc->ch_layout, 2);
    m.enc->bit_rate = 192000;
    m.enc->time_base = (AVRational){1, m.enc->sample_rate};
    if (avcodec_open2(m.enc, ec, NULL) < 0) goto end;
    if (swr_alloc_set_opts2(&m.swr, &m.enc->ch_layout, m.enc->sample_fmt, m.enc->sample_rate, &dec->ch_layout, dec->sample_fmt, dec->sample_rate, 0, NULL) < 0 || swr_init(m.swr) < 0) { r = MP3_DECODE; goto end; }
    m.fifo = av_audio_fifo_alloc(m.enc->sample_fmt, 2, m.enc->frame_size * 4);
    if (avformat_alloc_output_context2(&m.out, NULL, "mp3", NULL) < 0) goto end;
    m.os = avformat_new_stream(m.out, NULL);
    avcodec_parameters_from_context(m.os->codecpar, m.enc);
    m.os->time_base = m.enc->time_base;
    m.out->pb = pb = io(outFd, 1);
    m.out->flags |= AVFMT_FLAG_CUSTOM_IO;
    if (avformat_write_header(m.out, NULL) < 0) goto end;

    double base = is->start_time != AV_NOPTS_VALUE ? is->start_time * av_q2d(is->time_base) : 0;
    double t0 = from / 1000.0, t1 = to > 0 ? to / 1000.0 : src->duration > 0 ? src->duration / (double)AV_TIME_BASE : 0, shown = -1;
    if (from > 0) av_seek_frame(src, a, (int64_t)((base + t0) / av_q2d(is->time_base)), AVSEEK_FLAG_BACKWARD);
    int ok = 1;
    while (ok && !j.cancel && av_read_frame(src, p) >= 0) {
        if (p->stream_index == a) {
            double at = p->pts != AV_NOPTS_VALUE ? p->pts * av_q2d(is->time_base) - base : -1;
            if (to > 0 && at > t1) { av_packet_unref(p); break; }
            if (t1 > t0 && at >= 0) { double q = (at - t0) / (t1 - t0); if (q > shown + .005) tick(&j, shown = q); }
            if ((from <= 0 || at < 0 || at >= t0 - .03) && avcodec_send_packet(dec, p) >= 0)
                while (ok && avcodec_receive_frame(dec, f) == 0) { ok = mp3_add(&m, f, 0); av_frame_unref(f); }
        }
        av_packet_unref(p);
    }
    if (j.cancel) { r = MP3_CANCELLED; goto end; }
    if (ok) {
        avcodec_send_packet(dec, NULL);
        while (ok && avcodec_receive_frame(dec, f) == 0) { ok = mp3_add(&m, f, 0); av_frame_unref(f); }
        ok = ok && mp3_add(&m, NULL, 1) && mp3_write(&m, NULL);
    }
    if (av_write_trailer(m.out) < 0) ok = 0;
    avio_flush(pb);
    r = !ok || pb->error < 0 ? MP3_WRITE : m.pts == 0 ? MP3_DECODE : MP3_OK;
end:
    if (m.out) avformat_free_context(m.out);
    io_free(pb);
    if (m.fifo) av_audio_fifo_free(m.fifo);
    swr_free(&m.swr);
    avcodec_free_context(&dec);
    avcodec_free_context(&m.enc);
    av_packet_free(&p);
    av_packet_free(&m.op);
    av_frame_free(&f);
    av_frame_free(&m.of);
    close_fd(src);
    return r;
}
