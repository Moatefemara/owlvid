#include "media.h"
#include <QByteArray>
#include <QFile>
#include <QTransform>
#include <cmath>
extern "C" {
#include <libavcodec/avcodec.h>
#include <libavformat/avformat.h>
#include <libavutil/audio_fifo.h>
#include <libavutil/channel_layout.h>
#include <libavutil/display.h>
#include <libavutil/opt.h>
#include <libswresample/swresample.h>
#include <libswscale/swscale.h>
}
#include "cut.h"

static QByteArray url(const QString &path) { return "file:" + path.toUtf8(); }

static int pickVideo(AVFormatContext *f)
{
    for (unsigned i = 0; i < f->nb_streams; i++) {
        AVStream *s = f->streams[i];
        s->discard = AVDISCARD_ALL;
    }
    for (unsigned i = 0; i < f->nb_streams; i++) {
        AVStream *s = f->streams[i];
        if (s->codecpar->codec_type == AVMEDIA_TYPE_VIDEO && !(s->disposition & AV_DISPOSITION_ATTACHED_PIC)) {
            s->discard = AVDISCARD_DEFAULT;
            return int(i);
        }
    }
    return -1;
}

static int rotationOf(AVStream *s)
{
    size_t size = 0;
    const uint8_t *m = av_stream_get_side_data(s, AV_PKT_DATA_DISPLAYMATRIX, &size);
    if (!m || size < 36) return 0;
    double r = -av_display_rotation_get(reinterpret_cast<const int32_t *>(m));
    if (std::isnan(r)) return 0;
    int q = int(std::lround(r / 90.0)) * 90 % 360;
    return q < 0 ? q + 360 : q;
}

static Probe describe(AVFormatContext *f, int v)
{
    Probe p;
    p.ok = true;
    if (f->duration > 0) p.duration = f->duration / double(AV_TIME_BASE);
    if (v >= 0) {
        AVCodecParameters *c = f->streams[v]->codecpar;
        p.video = true;
        p.w = c->width;
        p.h = c->height;
        if (rotationOf(f->streams[v]) % 180) std::swap(p.w, p.h);
    }
    return p;
}

static AVFormatContext *openInput(const QString &path)
{
    static const bool quiet = [] { av_log_set_level(AV_LOG_QUIET); return true; }();
    Q_UNUSED(quiet)
    AVFormatContext *f = nullptr;
    if (avformat_open_input(&f, url(path).constData(), nullptr, nullptr) < 0) return nullptr;
    if (avformat_find_stream_info(f, nullptr) < 0) {
        avformat_close_input(&f);
        return nullptr;
    }
    return f;
}

Probe probeFile(const QString &path)
{
    AVFormatContext *f = openInput(path);
    if (!f) return {};
    Probe p = describe(f, pickVideo(f));
    avformat_close_input(&f);
    return p;
}

Grabber::~Grabber() { close(); }

void Grabber::close()
{
    avcodec_free_context(&m_dec);
    avformat_close_input(&m_fmt);
    m_stream = -1;
    m_info = {};
    m_path.clear();
}

bool Grabber::open(const QString &path)
{
    close();
    m_path = path;
    m_fmt = openInput(path);
    if (!m_fmt) return false;
    m_stream = pickVideo(m_fmt);
    m_info = describe(m_fmt, m_stream);
    if (m_stream < 0) return false;
    AVStream *s = m_fmt->streams[m_stream];
    m_rotation = rotationOf(s);
    const AVCodec *c = avcodec_find_decoder(s->codecpar->codec_id);
    if (!c) return false;
    m_dec = avcodec_alloc_context3(c);
    avcodec_parameters_to_context(m_dec, s->codecpar);
    m_dec->thread_count = 2;
    m_dec->thread_type = FF_THREAD_SLICE;
    m_dec->skip_loop_filter = AVDISCARD_ALL;
    if (avcodec_open2(m_dec, c, nullptr) < 0) {
        avcodec_free_context(&m_dec);
        return false;
    }
    return true;
}

static QImage toImage(AVFrame *f, AVRational sar, int maxW, int maxH, int rotation)
{
    double w = f->width, h = f->height;
    if (sar.num > 0 && sar.den > 0) w = w * sar.num / sar.den;
    if (rotation % 180) std::swap(maxW, maxH);
    double k = std::min({1.0, maxW / w, maxH / h});
    int ow = std::max(2, int(std::lround(w * k))), oh = std::max(2, int(std::lround(h * k)));
    SwsContext *sws = sws_getContext(f->width, f->height, AVPixelFormat(f->format), ow, oh, AV_PIX_FMT_BGRA,
                                     SWS_AREA, nullptr, nullptr, nullptr);
    if (!sws) return {};
    int *inv, *tab, srcRange, dstRange, b, c, s;
    if (sws_getColorspaceDetails(sws, &inv, &srcRange, &tab, &dstRange, &b, &c, &s) >= 0) {
        int cs = f->colorspace != AVCOL_SPC_UNSPECIFIED ? int(f->colorspace) : (f->height >= 720 ? SWS_CS_ITU709 : SWS_CS_ITU601);
        sws_setColorspaceDetails(sws, sws_getCoefficients(cs), f->color_range == AVCOL_RANGE_JPEG || srcRange,
                                 tab, dstRange, b, c, s);
    }
    QImage img(ow, oh, QImage::Format_RGB32);
    uint8_t *dst[4] = {img.bits(), nullptr, nullptr, nullptr};
    int stride[4] = {int(img.bytesPerLine()), 0, 0, 0};
    sws_scale(sws, f->data, f->linesize, 0, f->height, dst, stride);
    sws_freeContext(sws);
    for (int y = 0; y < oh; y++) {
        QRgb *line = reinterpret_cast<QRgb *>(img.scanLine(y));
        for (int x = 0; x < ow; x++) line[x] |= 0xFF000000u;
    }
    return rotation ? img.transformed(QTransform().rotate(rotation)) : img;
}

QImage Grabber::at(double sec, int maxW, int maxH, const std::function<bool()> &cancelled)
{
    if (!m_dec) return {};
    AVStream *s = m_fmt->streams[m_stream];
    int64_t ts = int64_t(sec / av_q2d(s->time_base));
    if (s->start_time != AV_NOPTS_VALUE) ts += s->start_time;
    if (av_seek_frame(m_fmt, m_stream, ts, AVSEEK_FLAG_BACKWARD) < 0)
        av_seek_frame(m_fmt, m_stream, ts, AVSEEK_FLAG_ANY);
    avcodec_flush_buffers(m_dec);
    AVPacket *p = av_packet_alloc();
    AVFrame *f = av_frame_alloc();
    QImage out;
    int packets = 0;
    bool eof = false;
    while (packets < 400 && !(cancelled && cancelled())) {
        if (!eof) {
            if (av_read_frame(m_fmt, p) < 0) {
                eof = true;
                avcodec_send_packet(m_dec, nullptr);
            } else {
                if (p->stream_index == m_stream) {
                    packets++;
                    avcodec_send_packet(m_dec, p);
                }
                av_packet_unref(p);
            }
        }
        int r = avcodec_receive_frame(m_dec, f);
        if (r == 0) {
            if (f->flags & AV_FRAME_FLAG_CORRUPT) { av_frame_unref(f); continue; }
            out = toImage(f, av_guess_sample_aspect_ratio(m_fmt, s, f), maxW, maxH, m_rotation);
            av_frame_unref(f);
            break;
        }
        if (eof) break;
    }
    av_frame_free(&f);
    av_packet_free(&p);
    return out;
}

static bool mostlyDark(const QImage &i)
{
    if (i.isNull()) return true;
    qint64 sum = 0;
    int n = 0;
    for (int y = 0; y < i.height(); y += 8)
        for (int x = 0; x < i.width(); x += 8, n++) sum += qGray(i.pixel(x, y));
    return n && sum / n < 14;
}

QImage thumbnail(const QString &path, int maxW, int maxH, Probe *info)
{
    Grabber g;
    bool ok = g.open(path);
    if (info) *info = g.info();
    if (!ok) return {};
    double d = g.info().duration;
    QImage best;
    for (double at : {std::min(d * 0.1, 60.0), d * 0.3, d * 0.55}) {
        QImage i = g.at(at, maxW, maxH);
        if (!i.isNull()) best = i;
        if (!mostlyDark(i)) return i;
        if (d <= 0) break;
    }
    return best;
}

QString extractMp3(const QString &in, const QString &out, const std::atomic_bool &cancel,
                   const std::function<void(double)> &progress, double from, double to)
{
    AVFormatContext *src = openInput(in), *dst = nullptr;
    if (!src) return QStringLiteral("مش قادر أفتح الفيديو ده");
    AVCodecContext *dec = nullptr, *enc = nullptr;
    SwrContext *swr = nullptr;
    AVAudioFifo *fifo = nullptr;
    AVPacket *pkt = av_packet_alloc(), *op = av_packet_alloc();
    AVFrame *fr = av_frame_alloc(), *of = av_frame_alloc();
    QString err;
    const AVCodec *dc = nullptr;
    int a = av_find_best_stream(src, AVMEDIA_TYPE_AUDIO, -1, -1, &dc, 0);
    AVStream *is = nullptr, *os = nullptr;
    int64_t pts = 0;
    bool header = false;
    auto fail = [&](const char *t) { err = QString::fromUtf8(t); };

    auto writeOut = [&](AVFrame *f) {
        if (avcodec_send_frame(enc, f) < 0) return false;
        while (avcodec_receive_packet(enc, op) == 0) {
            op->stream_index = 0;
            av_packet_rescale_ts(op, enc->time_base, os->time_base);
            if (av_interleaved_write_frame(dst, op) < 0) return false;
        }
        return true;
    };
    auto drain = [&](bool last) {
        while (av_audio_fifo_size(fifo) >= enc->frame_size || (last && av_audio_fifo_size(fifo) > 0)) {
            int n = std::min(av_audio_fifo_size(fifo), enc->frame_size);
            of->nb_samples = n;
            of->format = enc->sample_fmt;
            of->sample_rate = enc->sample_rate;
            av_channel_layout_copy(&of->ch_layout, &enc->ch_layout);
            if (av_frame_get_buffer(of, 0) < 0) return false;
            av_audio_fifo_read(fifo, reinterpret_cast<void **>(of->data), n);
            of->pts = pts;
            pts += n;
            bool ok = writeOut(of);
            av_frame_unref(of);
            if (!ok) return false;
        }
        return true;
    };
    auto convert = [&](AVFrame *f) {
        int n = swr_get_out_samples(swr, f ? f->nb_samples : 0);
        if (n <= 0) return true;
        uint8_t **buf = nullptr;
        int ls = 0;
        if (av_samples_alloc_array_and_samples(&buf, &ls, 2, n, enc->sample_fmt, 0) < 0) return false;
        int got = swr_convert(swr, buf, n, f ? const_cast<const uint8_t **>(f->extended_data) : nullptr, f ? f->nb_samples : 0);
        if (got > 0) av_audio_fifo_write(fifo, reinterpret_cast<void **>(buf), got);
        av_freep(&buf[0]);
        av_freep(&buf);
        return got >= 0;
    };

    do {
        if (a < 0 || !dc) { fail("الفيديو ده مفيهوش صوت"); break; }
        is = src->streams[a];
        for (unsigned i = 0; i < src->nb_streams; i++) src->streams[i]->discard = int(i) == a ? AVDISCARD_DEFAULT : AVDISCARD_ALL;
        dec = avcodec_alloc_context3(dc);
        avcodec_parameters_to_context(dec, is->codecpar);
        dec->pkt_timebase = is->time_base;
        if (avcodec_open2(dec, dc, nullptr) < 0) { fail("مش قادر أقرا صوت الفيديو ده"); break; }
        if (dec->ch_layout.order == AV_CHANNEL_ORDER_UNSPEC) av_channel_layout_default(&dec->ch_layout, dec->ch_layout.nb_channels);

        const AVCodec *ec = avcodec_find_encoder_by_name("libmp3lame");
        enc = avcodec_alloc_context3(ec);
        enc->sample_fmt = AV_SAMPLE_FMT_S16P;
        enc->sample_rate = dec->sample_rate == 44100 || dec->sample_rate == 32000 ? dec->sample_rate : (dec->sample_rate % 11025 ? 48000 : 44100);
        av_channel_layout_default(&enc->ch_layout, 2);
        enc->bit_rate = 192000;
        enc->time_base = {1, enc->sample_rate};
        if (!ec || avcodec_open2(enc, ec, nullptr) < 0) { fail("مش قادر أجهّز ملف الصوت"); break; }
        if (swr_alloc_set_opts2(&swr, &enc->ch_layout, enc->sample_fmt, enc->sample_rate, &dec->ch_layout, dec->sample_fmt,
                                dec->sample_rate, 0, nullptr) < 0 || swr_init(swr) < 0) { fail("مش قادر أحوّل الصوت ده"); break; }
        fifo = av_audio_fifo_alloc(enc->sample_fmt, 2, enc->frame_size * 4);

        avformat_alloc_output_context2(&dst, nullptr, "mp3", nullptr);
        os = avformat_new_stream(dst, nullptr);
        avcodec_parameters_from_context(os->codecpar, enc);
        os->time_base = enc->time_base;
        if (avio_open(&dst->pb, url(out).constData(), AVIO_FLAG_WRITE) < 0) { fail("مش قادر أكتب الملف في فولدر الموسيقى"); break; }
        if (avformat_write_header(dst, nullptr) < 0) { fail("مش قادر أكتب ملف الصوت"); break; }
        header = true;

        double total = src->duration > 0 ? src->duration / double(AV_TIME_BASE) : 0, shown = -1;
        bool ok = true, past = false;
        // جزء بس من الصوت: نبدأ من قبله بشوية، ونرمي اللي برّه الحدود
        const double base = src->start_time != AV_NOPTS_VALUE ? src->start_time / double(AV_TIME_BASE) : 0;
        if (from > 0) av_seek_frame(src, -1, int64_t((base + std::max(0.0, from - 1)) * AV_TIME_BASE), AVSEEK_FLAG_BACKWARD);
        auto wanted = [&](AVFrame *f) {
            if (to <= 0 || f->best_effort_timestamp == AV_NOPTS_VALUE) return true;
            double t = f->best_effort_timestamp * av_q2d(is->time_base) - base;
            if (t >= to) past = true;
            return !past && t >= from - 0.012;
        };
        while (ok && !cancel && !past && av_read_frame(src, pkt) >= 0) {
            if (pkt->stream_index == a) {
                if (total > 0 && pkt->pts != AV_NOPTS_VALUE) {
                    double t = pkt->pts * av_q2d(is->time_base) - base, f = std::clamp(to > 0 ? (t - from) / (to - from) : t / total, 0.0, 1.0);
                    if (f - shown > 0.005) progress(shown = f);
                }
                if (avcodec_send_packet(dec, pkt) >= 0)
                    while (ok && avcodec_receive_frame(dec, fr) == 0) {
                        if (wanted(fr)) ok = convert(fr) && drain(false);
                        av_frame_unref(fr);
                    }
            }
            av_packet_unref(pkt);
        }
        if (cancel) break;
        if (ok) {
            avcodec_send_packet(dec, nullptr);
            while (ok && avcodec_receive_frame(dec, fr) == 0) {
                if (wanted(fr)) ok = convert(fr) && drain(false);
                av_frame_unref(fr);
            }
            ok = ok && convert(nullptr) && drain(true) && writeOut(nullptr);
        }
        if (av_write_trailer(dst) < 0) ok = false;
        if (!ok) fail("حصلت مشكلة وأنا بكتب ملف الصوت، اتأكد إن فيه مساحة فاضية");
        else if (pts == 0) fail("الفيديو ده مفيهوش صوت");
    } while (false);
    Q_UNUSED(header)

    if (dst) {
        if (dst->pb) avio_closep(&dst->pb);
        avformat_free_context(dst);
    }
    if (fifo) av_audio_fifo_free(fifo);
    swr_free(&swr);
    avcodec_free_context(&dec);
    avcodec_free_context(&enc);
    avformat_close_input(&src);
    av_frame_free(&fr);
    av_frame_free(&of);
    av_packet_free(&pkt);
    av_packet_free(&op);
    if (cancel || !err.isEmpty()) QFile::remove(out);
    return err;
}

QString clipKind(const QString &in)
{
    AVFormatContext *src = openInput(in);
    if (!src) return QStringLiteral("mp4");
    QString k = QString::fromLatin1(owl_cut_kind(src));
    avformat_close_input(&src);
    return k;
}

QString saveClip(const QString &in, const QString &out, double from, double to, const std::atomic_bool &cancel,
                 const std::function<void(double)> &progress)
{
    AVFormatContext *src = openInput(in);
    if (!src) return QStringLiteral("مش قادر أفتح الفيديو ده");
    struct State { const std::atomic_bool *cancel; const std::function<void(double)> *progress; volatile int stop; } st{&cancel, &progress, 0};
    int r = owl_cut(src, nullptr, url(out).constData(), out.endsWith(".mkv") ? "mkv" : "mp4", from, to, &st.stop, [](void *u, double f) {
        auto *s = static_cast<State *>(u);
        if (*s->cancel) s->stop = 1;
        (*s->progress)(f);
    }, &st);
    avformat_close_input(&src);
    if (r == OWL_CUT_OK) return {};
    QFile::remove(out);
    return r == OWL_CUT_EMPTY ? QStringLiteral("المكان ده مفيهوش صورة ولا صوت")
         : r == OWL_CUT_WRITE ? QStringLiteral("المقطع متكتبش، اتأكد إن فيه مساحة فاضية") : QStringLiteral("مقدرتش أقص الفيديو ده");
}
