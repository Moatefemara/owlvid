// المكتبة: بتدوّر على الفيديوهات في الفولدرات، وتعرضها مرتّبة ومتفلترة.
#pragma once
#include <QAbstractListModel>
#include <QFileSystemWatcher>
#include <QHash>
#include <QMutex>
#include <QQuickAsyncImageProvider>
#include <QSet>
#include <QThread>
#include <QThreadPool>
#include <QTimer>
#include <atomic>

class Store;

struct Video {
    QString path, name, folder;
    qint64 size = 0, mtime = 0;
    double duration = 0;
    int w = 0, h = 0;
    bool probed = false, bad = false;
};

class VideoModel : public QAbstractListModel {
    Q_OBJECT
    Q_PROPERTY(int count READ count NOTIFY countChanged)
public:
    enum Role { Path = Qt::UserRole + 1, Name, Folder, Size, Duration, Quality, Progress, Missing, Mtime, Seen, Label };
    using QAbstractListModel::QAbstractListModel;
    int rowCount(const QModelIndex &p = {}) const override { return p.isValid() ? 0 : int(m_rows.size()); }
    QVariant data(const QModelIndex &i, int role) const override;
    QHash<int, QByteArray> roleNames() const override;
    int count() const { return int(m_rows.size()); }
    void reset(const QList<Video> &rows);
    void refresh(const Video &v);
    void refreshProgress();
    QStringList paths() const;
    Store *store = nullptr;
    bool episodes = false; // الأسامي تتعرض «الحلقة 3»
signals:
    void countChanged();
private:
    QList<Video> m_rows;
};

class Library : public QObject {
    Q_OBJECT
    Q_PROPERTY(VideoModel *videos READ videos CONSTANT)
    Q_PROPERTY(QVariantList folders READ folders NOTIFY changed)
    Q_PROPERTY(QVariantList series READ series NOTIFY changed)
    Q_PROPERTY(QStringList roots READ roots NOTIFY rootsChanged)
    Q_PROPERTY(bool scanning READ scanning NOTIFY scanningChanged)
    Q_PROPERTY(int total READ total NOTIFY changed)
    Q_PROPERTY(int sort READ sort WRITE setSort NOTIFY viewChanged)
    Q_PROPERTY(QString section READ section NOTIFY viewChanged)
    Q_PROPERTY(QString key READ key NOTIFY viewChanged)
    Q_PROPERTY(QString query READ query WRITE setQuery NOTIFY viewChanged)
    Q_PROPERTY(double viewDuration READ viewDuration NOTIFY viewChanged)
    Q_PROPERTY(double viewSize READ viewSize NOTIFY viewChanged)
public:
    Library(Store *store, QObject *parent = nullptr);
    ~Library() override;

    VideoModel *videos() { return &m_view; }
    QVariantList folders() const { return m_folders; }
    QVariantList series() const;
    QStringList roots() const;
    bool scanning() const { return m_scanning; }
    int total() const { return int(m_all.size()); }
    int sort() const { return m_sort; }
    void setSort(int s);
    QString section() const { return m_section; }
    QString key() const { return m_key; }
    QString query() const { return m_query; }
    void setQuery(const QString &q);
    double viewDuration() const { return m_viewDuration; }
    double viewSize() const { return m_viewSize; }

    void relabel(); // اللغة اتغيّرت
    Q_INVOKABLE void show(const QString &section, const QString &key = {});
    Q_INVOKABLE void addRoot(const QString &path);
    Q_INVOKABLE void removeRoot(const QString &path);
    Q_INVOKABLE void rescan();
    Q_INVOKABLE QStringList viewPaths() const { return m_view.paths(); }
    Q_INVOKABLE QStringList siblings(const QString &path) const;
    Q_INVOKABLE QStringList expand(const QStringList &paths) const;
    Q_INVOKABLE void sortList(const QString &id, int how);
    Q_INVOKABLE QVariantMap details(const QString &path) const;
    Q_INVOKABLE bool isFolder(const QString &path) const;
    Q_INVOKABLE bool exists(const QString &path) const;
    Q_INVOKABLE bool isSubtitleFile(const QString &path) const { return isSubtitle(path); }
    Q_INVOKABLE void dropFile(const QString &path);
    void follow(const QString &from, const QString &to);
    void learned(const QString &path, double duration, int w, int h, bool ok);

    static bool isVideo(const QString &path);
    static bool isAudio(const QString &path);
    static bool isSubtitle(const QString &path);
    static QStringList videoExtensions();
    static QStringList audioExtensions();

signals:
    void changed();
    void rootsChanged();
    void scanningChanged();
    void viewChanged();

private:
    void finishScan(QList<Video> found);
    void rebuildFolders();
    void rebuildSeries();
    void rebuildView();
    void probeNext();
    void loadCache();
    void saveCache();
    void watch();
    Video lookup(const QString &path) const;
    void sortRows(QList<Video> &rows) const;

    Store *m_store;
    VideoModel m_view;
    QHash<QString, Video> m_all;
    QHash<QString, Video> m_outside; // ملفات في القوايم أو السجل، مش جوه فولدرات المكتبة
    QVariantList m_folders;
    struct Show { QString key, title; QStringList episodes; qint64 latest = 0; };
    QList<Show> m_series;
    QThreadPool m_pool;
    QFileSystemWatcher m_watcher;
    QTimer m_watchTimer, m_viewTimer, m_cacheTimer, m_folderTimer;
    std::atomic_int m_generation{0};
    bool m_scanning = false, m_again = false, m_probing = false;
    QStringList m_probeQueue;
    int m_sort = 0;
    QString m_section = "all", m_key, m_query;
    double m_viewDuration = 0, m_viewSize = 0;
};

class ThumbProvider : public QQuickAsyncImageProvider {
public:
    explicit ThumbProvider(Library *l);
    QQuickImageResponse *requestImageResponse(const QString &id, const QSize &size) override;
private:
    Library *m_library;
    QThreadPool m_pool;
};

// معاينة الصورة لما الماوس يقف على شريط الوقت.
class Preview : public QObject {
    Q_OBJECT
    Q_PROPERTY(QString source READ source NOTIFY ready)
    Q_PROPERTY(double at READ at NOTIFY ready)
public:
    explicit Preview(QObject *parent = nullptr);
    ~Preview() override;
    Q_INVOKABLE void request(const QString &path, double sec);
    Q_INVOKABLE void clear();
    QString source() const { return m_source; }
    double at() const { return m_at; }
    QImage image() const;
signals:
    void ready();
    void wanted();
private:
    void work();
    QThread m_thread;
    class Grabber *m_grabber;
    QObject *m_worker;
    mutable QMutex m_lock;
    QString m_path;
    double m_sec = -1, m_at = -1;
    int m_serial = 0;
    QImage m_image;
    QString m_source;
};

class PreviewProvider : public QQuickImageProvider {
public:
    explicit PreviewProvider(Preview *p) : QQuickImageProvider(QQuickImageProvider::Image), m_preview(p) {}
    QImage requestImage(const QString &, QSize *size, const QSize &) override
    {
        QImage i = m_preview->image();
        if (size) *size = i.size();
        return i;
    }
private:
    Preview *m_preview;
};

// استخراج الصوت MP3، ملف ورا التاني.
class Extractor : public QObject {
    Q_OBJECT
    Q_PROPERTY(bool busy READ busy NOTIFY changed)
    Q_PROPERTY(double progress READ progress NOTIFY changed)
    Q_PROPERTY(QString name READ name NOTIFY changed)
    Q_PROPERTY(int waiting READ waiting NOTIFY changed)
public:
    using QObject::QObject;
    ~Extractor() override;
    bool busy() const { return m_busy; }
    double progress() const { return m_progress; }
    QString name() const { return m_name; }
    int waiting() const { return int(m_queue.size()); }
    Q_INVOKABLE void start(const QString &path);
    Q_INVOKABLE void cancel();
signals:
    void changed();
    void finished(const QString &file, const QString &error);
private:
    void next();
    QStringList m_queue;
    bool m_busy = false;
    double m_progress = 0;
    QString m_name;
    std::atomic_bool m_cancel{false};
    QThreadPool m_pool;
};

// حفظ مقطع من الفيديو: صورة وصوت من غير ما الجودة تقل، أو صوت بس.
class Cutter : public QObject {
    Q_OBJECT
    Q_PROPERTY(bool busy READ busy NOTIFY changed)
    Q_PROPERTY(double progress READ progress NOTIFY changed)
public:
    using QObject::QObject;
    ~Cutter() override;
    bool busy() const { return m_busy; }
    double progress() const { return m_progress; }
    Q_INVOKABLE void start(const QString &path, double from, double to, bool soundOnly);
    Q_INVOKABLE void cancel() { m_cancel = true; }
signals:
    void changed();
    void finished(const QString &file, const QString &error);
private:
    bool m_busy = false;
    double m_progress = 0;
    std::atomic_bool m_cancel{false};
    QThreadPool m_pool;
};
