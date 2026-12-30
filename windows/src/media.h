// قراية الفيديوهات: المدة والمقاس، الصور المصغّرة، واستخراج الصوت MP3.
#pragma once
#include <QImage>
#include <QString>
#include <atomic>
#include <functional>

struct Probe {
    bool ok = false;
    bool video = false;
    double duration = 0;
    int w = 0, h = 0;
};

Probe probeFile(const QString &path);

// بيفضل فاتح الملف، عشان معاينة شريط الوقت تبقى سريعة.
class Grabber {
public:
    ~Grabber();
    bool open(const QString &path);
    void close();
    QString path() const { return m_path; }
    const Probe &info() const { return m_info; }
    QImage at(double sec, int maxW, int maxH, const std::function<bool()> &cancelled = {});

private:
    QString m_path;
    Probe m_info;
    struct AVFormatContext *m_fmt = nullptr;
    struct AVCodecContext *m_dec = nullptr;
    int m_stream = -1;
    int m_rotation = 0;
};

QImage thumbnail(const QString &path, int maxW, int maxH, Probe *info = nullptr);

// بيرجّع نص الغلط، أو نص فاضي لو كله تمام.
QString extractMp3(const QString &in, const QString &out, const std::atomic_bool &cancel,
                   const std::function<void(double)> &progress, double from = 0, double to = 0);

// مقطع من الفيديو زي ما هو، من غير إعادة ضغط. clipKind بترجّع نوع الملف المناسب: mp4 أو mkv.
QString clipKind(const QString &in);
QString saveClip(const QString &in, const QString &out, double from, double to, const std::atomic_bool &cancel,
                 const std::function<void(double)> &progress);
