#include "library.h"
#include "lang.h"
#include "media.h"
#include "series.h"
#include "store.h"
#include <QCollator>
#include <QCryptographicHash>
#include <QDateTime>
#include <QDir>
#include <QDirIterator>
#include <QFile>
#include <QJsonDocument>
#include <QMutexLocker>
#include <QRandomGenerator>
#include <QRegularExpression>
#include <QSaveFile>
#include <QStandardPaths>
#include <algorithm>

static const QStringList kVideo = {"mp4", "mkv", "avi", "mov", "wmv", "flv", "webm", "m4v", "mpg", "mpeg", "ts", "m2ts", "mts", "3gp", "3g2", "vob",
                                   "ogv", "divx", "asf", "rm", "rmvb", "f4v", "mxf", "dv", "m2v", "ogm", "mpe", "mpv", "tp", "trp", "wtv", "amv"};
static const QStringList kAudio = {"mp3", "m4a", "aac", "flac", "wav", "ogg", "opus", "wma", "amr", "ac3", "dts", "mka", "aiff", "ape"};
static const QStringList kSubs = {"srt", "vtt", "ass", "ssa", "sub", "smi", "idx", "sup", "ttml"};

QStringList Library::videoExtensions() { return kVideo; }
QStringList Library::audioExtensions() { return kAudio; }

// امتداد ts بتستخدمه ملفات برمجة كمان، فبنبص على أول الملف نفسه.
static bool realTs(const QString &path)
{
    QFile f(path);
    if (!f.open(QIODevice::ReadOnly)) return false;
    QByteArray b = f.read(400);
    return b.size() > 200 && ((b[0] == 0x47 && b[188] == 0x47) || (b[4] == 0x47 && b.size() > 196 && b[196] == 0x47));
}

bool Library::isVideo(const QString &path)
{
    QString s = QFileInfo(path).suffix().toLower();
    return kVideo.contains(s) && (s != "ts" || realTs(path));
}
bool Library::isAudio(const QString &path) { return kAudio.contains(QFileInfo(path).suffix().toLower()); }
bool Library::isSubtitle(const QString &path) { return kSubs.contains(QFileInfo(path).suffix().toLower()); }

static QCollator make(QLocale l)
{
    QCollator x{l};
    x.setNumericMode(true);
    x.setCaseSensitivity(Qt::CaseInsensitive);
    return x;
}

static QCollator &collator()
{
    static thread_local QCollator ar = make(QLocale(QLocale::Arabic, QLocale::Egypt)), en = make(QLocale(QLocale::English, QLocale::UnitedStates));
    return Lang::ar() ? ar : en;
}

static Video fromInfo(const QFileInfo &i)
{
    Video v;
    v.path = i.absoluteFilePath();
    v.name = i.completeBaseName();
    v.folder = i.absolutePath();
    v.size = i.size();
    v.mtime = i.lastModified().toSecsSinceEpoch();
    return v;
}

// ---------- الموديل ----------

QHash<int, QByteArray> VideoModel::roleNames() const
{
    return {{Path, "path"}, {Name, "name"}, {Folder, "folder"}, {Size, "size"}, {Duration, "duration"}, {Quality, "quality"}, {Progress, "progress"}, {Missing, "missing"}, {Mtime, "mtime"}, {Seen, "seen"}, {Label, "label"}};
}

static QString quality(int w, int h)
{
    int s = std::min(w, h), l = std::max(w, h);
    if (s <= 0) return {};
    if (s >= 2000 || l >= 3800) return "4K";
    if (s >= 1400) return "1440p";
    if (s >= 1000 || l >= 1900) return "1080p";
    if (s >= 700 || l >= 1260) return "720p";
    if (s >= 470) return "480p";
    return QString::number(s) + "p";
}

QVariant VideoModel::data(const QModelIndex &i, int role) const
{
    if (!i.isValid() || i.row() >= m_rows.size()) return {};
    const Video &v = m_rows[i.row()];
    switch (role) {
    case Path: return v.path;
    case Name: return v.name;
    case Folder: return QFileInfo(v.folder).fileName().isEmpty() ? v.folder : QFileInfo(v.folder).fileName();
    case Size: return double(v.size);
    case Duration: return v.duration;
    case Quality: return quality(v.w, v.h);
    case Progress: return store ? store->progress(v.path) : 0;
    case Missing: return v.size < 0;
    case Mtime: return double(v.mtime);
    case Seen: return store && store->seen(v.path);
    case Label: { if (episodes) if (Episode e = parseEpisode(v.name); e.ok) return e.label(); return v.name; }
    }
    return {};
}

void VideoModel::reset(const QList<Video> &rows)
{
    // لو الملفات هي هي بترتيبها، نحدّث البيانات بس من غير ما القايمة ترجع لفوق
    bool same = rows.size() == m_rows.size();
    for (int i = 0; same && i < rows.size(); i++) same = rows[i].path == m_rows[i].path;
    if (same) {
        m_rows = rows;
        if (!rows.isEmpty()) emit dataChanged(index(0), index(int(rows.size()) - 1));
        return;
    }
    beginResetModel();
    m_rows = rows;
    endResetModel();
    emit countChanged();
}

void VideoModel::refresh(const Video &v)
{
    for (int i = 0; i < m_rows.size(); i++)
        if (m_rows[i].path == v.path) {
            m_rows[i] = v;
            emit dataChanged(index(i), index(i));
        }
}

void VideoModel::refreshProgress()
{
    if (!m_rows.isEmpty()) emit dataChanged(index(0), index(int(m_rows.size()) - 1), {Progress, Seen});
}

QStringList VideoModel::paths() const
{
    QStringList l;
    for (const Video &v : m_rows) l << v.path;
    return l;
}

// ---------- المكتبة ----------

Library::Library(Store *store, QObject *parent) : QObject(parent), m_store(store)
{
    m_view.store = store;
    m_sort = store->get("sort", 0).toInt();
    m_pool.setMaxThreadCount(2);
    loadCache();
    m_watchTimer.setSingleShot(true);
    m_watchTimer.setInterval(1500);
    connect(&m_watchTimer, &QTimer::timeout, this, &Library::rescan);
    connect(&m_watcher, &QFileSystemWatcher::directoryChanged, this, [this] { m_watchTimer.start(); });
    m_viewTimer.setSingleShot(true);
    m_viewTimer.setInterval(400);
    connect(&m_viewTimer, &QTimer::timeout, this, &Library::rebuildView);
    m_cacheTimer.setSingleShot(true);
    m_cacheTimer.setInterval(3000);
    connect(&m_cacheTimer, &QTimer::timeout, this, &Library::saveCache);
    m_folderTimer.setSingleShot(true);
    m_folderTimer.setInterval(500);
    connect(&m_folderTimer, &QTimer::timeout, this, &Library::rebuildFolders);
    connect(store, &Store::listsChanged, this, [this] { if (m_section == "list") rebuildView(); });
    connect(store, &Store::lastChanged, this, [this] {
        if (m_section == "recent") m_viewTimer.start();
        else m_view.refreshProgress();
        if (!m_folderTimer.isActive()) m_folderTimer.start(); // «شفت كام حلقة» بتتغيّر
    });
    rebuildFolders();
    rebuildView();
}

Library::~Library()
{
    m_generation++;
    m_pool.clear();
    m_pool.waitForDone();
    if (m_cacheTimer.isActive()) saveCache();
}

QStringList Library::roots() const
{
    QVariant v = m_store->get("roots");
    if (v.isValid()) return v.toStringList();
    QStringList out;
    for (auto loc : {QStandardPaths::MoviesLocation, QStandardPaths::DownloadLocation, QStandardPaths::DesktopLocation}) {
        QString p = QStandardPaths::writableLocation(loc);
        if (!p.isEmpty() && QFileInfo(p).isDir() && !out.contains(p) && QDir(p) != QDir::home()) out << p;
    }
    return out;
}

void Library::addRoot(const QString &path)
{
    QString p = QDir::cleanPath(path);
    QStringList r = roots();
    if (r.contains(p) || !QFileInfo(p).isDir()) return;
    r << p;
    m_store->set("roots", r);
    emit rootsChanged();
    rescan();
}

void Library::removeRoot(const QString &path)
{
    QStringList r = roots();
    r.removeAll(path);
    m_store->set("roots", r);
    emit rootsChanged();
    rescan();
}

void Library::rescan()
{
    if (m_scanning) { m_again = true; return; }
    m_scanning = true;
    emit scanningChanged();
    int gen = ++m_generation;
    QStringList r = roots();
    m_pool.start([this, r, gen] {
        static const QSet<QString> skip = {"windows", "program files", "program files (x86)", "programdata", "appdata", "$recycle.bin",
                                           "system volume information", "node_modules", "$windows.~bt", "windows.old", "recovery"};
        QList<Video> found;
        QSet<QString> seen;
        QStringList stack = r;
        while (!stack.isEmpty() && m_generation == gen) {
            QString d = stack.takeLast();
            if (seen.contains(d)) continue;
            seen.insert(d);
            const auto list = QDir(d).entryInfoList(QDir::Files | QDir::Dirs | QDir::NoDotAndDotDot | QDir::Readable);
            for (const QFileInfo &i : list) {
                if (i.isDir()) {
                    if (i.isSymLink() || i.isJunction() || i.fileName().startsWith('.') || skip.contains(i.fileName().toLower())) continue;
                    stack << i.absoluteFilePath();
                } else if (i.size() > 0 && !i.fileName().startsWith('.') && isVideo(i.absoluteFilePath())) {
                    found << fromInfo(i);
                }
            }
        }
        QMetaObject::invokeMethod(this, [this, found, gen] { if (m_generation == gen) finishScan(found); }, Qt::QueuedConnection);
    });
}

void Library::finishScan(QList<Video> found)
{
    QHash<QString, Video> now;
    m_probeQueue.clear();
    for (Video &v : found) {
        auto it = m_all.constFind(v.path);
        if (it != m_all.constEnd() && it->size == v.size && it->mtime == v.mtime && it->probed) v = *it;
        else m_probeQueue << v.path;
        now.insert(v.path, v);
    }
    m_all = now;
    m_scanning = false;
    watch();
    rebuildFolders();
    rebuildView();
    emit scanningChanged();
    m_cacheTimer.start();
    if (m_again) { m_again = false; m_watchTimer.start(); }
    probeNext();
}

void Library::watch()
{
    QStringList want = roots();
    for (const QVariant &f : m_folders)
        if (want.size() < 400) want << f.toMap()["path"].toString();
    want.removeDuplicates();
    QStringList have = m_watcher.directories(), gone;
    for (const QString &h : have) if (!want.contains(h)) gone << h;
    if (!gone.isEmpty()) m_watcher.removePaths(gone);
    for (const QString &w : want) if (!have.contains(w)) m_watcher.addPath(w);
}

void Library::probeNext()
{
    if (m_probing || m_probeQueue.isEmpty()) return;
    m_probing = true;
    QStringList batch = m_probeQueue.mid(0, 8);
    m_probeQueue = m_probeQueue.mid(8);
    int gen = m_generation;
    m_pool.start([this, batch, gen] {
        QList<QPair<QString, Probe>> out;
        for (const QString &p : batch) {
            if (m_generation != gen) break;
            out << qMakePair(p, probeFile(p));
        }
        QMetaObject::invokeMethod(this, [this, out] {
            for (auto &o : out) learned(o.first, o.second.duration, o.second.w, o.second.h, o.second.ok);
            m_probing = false;
            probeNext();
        }, Qt::QueuedConnection);
    });
}

void Library::learned(const QString &path, double duration, int w, int h, bool ok)
{
    auto it = m_all.find(path);
    bool inside = it != m_all.end();
    if (!inside) {
        it = m_outside.find(path);
        if (it == m_outside.end()) return;
    }
    if (it->probed && it->duration == duration) return;
    it->probed = true;
    it->bad = !ok;
    it->duration = duration;
    it->w = w;
    it->h = h;
    m_view.refresh(*it);
    if (!m_viewTimer.isActive()) m_viewTimer.start();
    if (inside) m_cacheTimer.start();
    if (it->bad) m_folderTimer.start();
}

void Library::rebuildFolders()
{
    struct F { int count = 0; double size = 0; qint64 latest = 0, coverTime = 0; QString cover; };
    QHash<QString, F> map;
    for (const Video &v : std::as_const(m_all)) {
        F &f = map[v.folder];
        f.count++;
        f.size += v.size;
        if (v.mtime >= f.latest) f.latest = v.mtime;
        if (!v.bad && (f.cover.isEmpty() || v.mtime >= f.coverTime)) { f.coverTime = v.mtime; f.cover = v.path; }
    }
    QList<QPair<qint64, QVariantMap>> list;
    for (auto it = map.begin(); it != map.end(); ++it) {
        QString n = QFileInfo(it.key()).fileName();
        list << qMakePair(it->latest, QVariantMap{{"path", it.key()}, {"name", n.isEmpty() ? QDir::toNativeSeparators(it.key()) : n}, {"count", it->count}, {"size", it->size}, {"cover", it->cover}});
    }
    std::sort(list.begin(), list.end(), [](auto &a, auto &b) { return a.first > b.first; });
    m_folders.clear();
    for (auto &p : list) m_folders << p.second;
    rebuildSeries();
    emit changed();
}

// ---------- المسلسلات ----------

void Library::rebuildSeries()
{
    static const QRegularExpression junk("[^\\p{L}\\p{N}]+", QRegularExpression::UseUnicodePropertiesOption);
    QHash<QString, Show> map;
    QHash<QString, Episode> eps;
    for (const Video &v : std::as_const(m_all)) {
        Episode e = parseEpisode(v.name);
        if (!e.ok || QFileInfo(v.folder).fileName() == QLatin1String("OWLVID")) continue; // المقاطع المقصوصة مش حلقات
        QString title = e.title.isEmpty() ? QFileInfo(v.folder).fileName() : e.title;
        QString key = title.toLower().remove(junk) + (e.title.isEmpty() ? "|" + v.folder : QString());
        Show &s = map[key];
        s.key = key;
        s.title = title;
        s.episodes << v.path;
        s.latest = std::max(s.latest, v.mtime);
        eps[v.path] = e;
    }
    m_series.clear();
    for (Show &s : map) {
        QSet<int> numbers;
        for (const QString &p : s.episodes) numbers.insert(eps[p].season * 10000 + eps[p].number);
        if (numbers.size() < 2) continue;
        std::sort(s.episodes.begin(), s.episodes.end(), [&](const QString &a, const QString &b) {
            const Episode &x = eps[a], &y = eps[b];
            return x.season != y.season ? x.season < y.season : x.number != y.number ? x.number < y.number : a < b;
        });
        m_series << s;
    }
    std::sort(m_series.begin(), m_series.end(), [](const Show &a, const Show &b) { return a.latest != b.latest ? a.latest > b.latest : a.title < b.title; });
}

QVariantList Library::series() const
{
    QVariantList out;
    for (const Show &s : m_series) {
        int seen = 0, last = -1, at = -1;
        for (int i = 0; i < s.episodes.size(); i++) {
            if (m_store->position(s.episodes[i]) > 0 && at < 0) at = i;
            if (m_store->seen(s.episodes[i])) { seen++; last = i; }
        }
        bool going = at >= 0;
        if (!going) at = last + 1 < s.episodes.size() ? last + 1 : 0;
        const QString &next = s.episodes[at];
        out << QVariantMap{{"id", s.key}, {"name", s.title}, {"count", int(s.episodes.size())}, {"seen", seen}, {"cover", next}, {"next", next}, {"index", at},
                           {"label", (going ? Ar("كمّل ") : Ar("شغّل ")) + parseEpisode(QFileInfo(next).completeBaseName()).label()}};
    }
    return out;
}

void Library::sortRows(QList<Video> &rows) const
{
    std::stable_sort(rows.begin(), rows.end(), [this](const Video &a, const Video &b) {
        switch (m_sort) {
        case 1: return collator().compare(a.name, b.name) < 0;
        case 2: return a.size > b.size;
        case 3: return a.duration > b.duration;
        default: return a.mtime != b.mtime ? a.mtime > b.mtime : a.path < b.path;
        }
    });
}

Video Library::lookup(const QString &path) const
{
    if (auto it = m_all.constFind(path); it != m_all.constEnd()) return *it;
    if (auto it = m_outside.constFind(path); it != m_outside.constEnd()) return *it;
    QFileInfo i(path);
    Video v = fromInfo(i);
    if (!i.exists()) v.size = -1;
    return v;
}

// بيشيل الهمزات والتشكيل عشان البحث يلاقي «أحمد» لما تكتب «احمد».
static QString plain(QString s)
{
    s = s.toLower();
    QString o;
    for (QChar c : s) {
        if ((c.unicode() >= 0x064B && c.unicode() <= 0x0652) || c.unicode() == 0x0640) continue;
        switch (c.unicode()) {
        case 0x0623: case 0x0625: case 0x0622: o += QChar(0x0627); break;
        case 0x0629: o += QChar(0x0647); break;
        case 0x0649: o += QChar(0x064A); break;
        case '_': case '.': case '-': o += ' '; break;
        default: o += c;
        }
    }
    return o;
}

void Library::rebuildView()
{
    QList<Video> rows;
    const bool searching = !m_query.trimmed().isEmpty();
    if (searching) {
        const QStringList words = plain(m_query).split(' ', Qt::SkipEmptyParts);
        for (const Video &v : std::as_const(m_all)) {
            QString n = plain(v.name + " " + QFileInfo(v.folder).fileName());
            if (std::all_of(words.begin(), words.end(), [&](const QString &w) { return n.contains(w); })) rows << v;
        }
        sortRows(rows);
    } else if (m_section == "series") {
        for (const Show &x : std::as_const(m_series))
            if (x.key == m_key) for (const QString &p : x.episodes) rows << lookup(p);
    } else if (m_section == "list" || m_section == "recent") {
        QStringList paths = m_section == "list" ? m_store->listItems(m_key) : m_store->recent();
        QStringList probe;
        for (const QString &p : paths) {
            Video v = lookup(p);
            if (m_section == "recent" && v.size < 0) continue;
            if (!m_all.contains(p) && !m_outside.contains(p)) {
                m_outside.insert(p, v);
                if (v.size >= 0) probe << p;
            }
            rows << v;
        }
        if (!probe.isEmpty()) { m_probeQueue << probe; QMetaObject::invokeMethod(this, &Library::probeNext, Qt::QueuedConnection); }
    } else {
        for (const Video &v : std::as_const(m_all))
            if (m_section != "folder" || v.folder == m_key) rows << v;
        sortRows(rows);
    }
    m_view.episodes = m_section == "series" && !searching;
    m_viewDuration = m_viewSize = 0;
    for (const Video &v : rows) { m_viewDuration += v.duration; m_viewSize += std::max<qint64>(0, v.size); }
    m_view.reset(rows);
    emit viewChanged();
}

void Library::relabel()
{
    rebuildView();
    emit changed();
}

void Library::show(const QString &section, const QString &key)
{
    m_section = section;
    m_key = key;
    m_query.clear();
    rebuildView();
}

void Library::setSort(int s)
{
    m_sort = s;
    m_store->set("sort", s);
    rebuildView();
}

void Library::setQuery(const QString &q)
{
    if (q == m_query) return;
    m_query = q;
    rebuildView();
}

QStringList Library::siblings(const QString &path) const
{
    for (const Show &s : m_series) if (s.episodes.contains(path)) return s.episodes;
    QDir d(QFileInfo(path).absolutePath());
    bool audio = isAudio(path);
    QStringList out;
    for (const QFileInfo &i : d.entryInfoList(QDir::Files | QDir::Readable))
        if (audio ? isAudio(i.filePath()) : isVideo(i.filePath())) out << i.absoluteFilePath();
    std::sort(out.begin(), out.end(), [](const QString &a, const QString &b) { return collator().compare(QFileInfo(a).fileName(), QFileInfo(b).fileName()) < 0; });
    QString p = QFileInfo(path).absoluteFilePath();
    if (!out.contains(p)) out.prepend(p);
    return out;
}

QStringList Library::expand(const QStringList &paths) const
{
    QStringList out;
    for (const QString &p : paths) {
        QFileInfo i(p);
        if (i.isDir()) {
            QStringList in;
            QDirIterator it(p, QDir::Files | QDir::Readable, QDirIterator::Subdirectories);
            while (it.hasNext() && in.size() < 5000) {
                QString f = it.next();
                if (isVideo(f)) in << QFileInfo(f).absoluteFilePath();
            }
            std::sort(in.begin(), in.end(), [](const QString &a, const QString &b) { return collator().compare(a, b) < 0; });
            out << in;
        } else if (i.exists() && !isSubtitle(p)) {
            out << i.absoluteFilePath();
        }
    }
    return out;
}

void Library::sortList(const QString &id, int how)
{
    QStringList items = m_store->listItems(id);
    auto nm = [](const QString &p) { return QFileInfo(p).completeBaseName(); };
    switch (how) {
    case 0: std::stable_sort(items.begin(), items.end(), [&](auto &a, auto &b) { return collator().compare(nm(a), nm(b)) < 0; }); break;
    case 1: std::stable_sort(items.begin(), items.end(), [&](auto &a, auto &b) { return collator().compare(nm(b), nm(a)) < 0; }); break;
    case 2: std::stable_sort(items.begin(), items.end(), [&](auto &a, auto &b) { return lookup(a).duration < lookup(b).duration; }); break;
    case 3: std::stable_sort(items.begin(), items.end(), [&](auto &a, auto &b) { return lookup(a).duration > lookup(b).duration; }); break;
    case 4: std::reverse(items.begin(), items.end()); break;
    default: for (int i = items.size() - 1; i > 0; i--) items.swapItemsAt(i, QRandomGenerator::global()->bounded(i + 1));
    }
    m_store->setListItems(id, items);
}

QVariantMap Library::details(const QString &path) const
{
    Video v = lookup(path);
    return {{"path", QDir::toNativeSeparators(v.path)}, {"name", v.name}, {"file", QFileInfo(v.path).fileName()}, {"folder", QDir::toNativeSeparators(v.folder)}, {"size", double(v.size)},
            {"duration", v.duration}, {"w", v.w}, {"h", v.h}, {"quality", quality(v.w, v.h)}, {"date", QDateTime::fromSecsSinceEpoch(v.mtime).toString("d/M/yyyy")}, {"exists", v.size >= 0}};
}

bool Library::isFolder(const QString &path) const { return QFileInfo(path).isDir(); }
bool Library::exists(const QString &path) const { return QFileInfo::exists(path); }

void Library::dropFile(const QString &path)
{
    m_all.remove(path);
    m_outside.remove(path);
    rebuildFolders();
    rebuildView();
    m_cacheTimer.start();
}

void Library::follow(const QString &from, const QString &to)
{
    Video v = lookup(from);
    const bool known = m_all.remove(from) || m_outside.remove(from);
    QFileInfo i(to);
    v.path = i.absoluteFilePath();
    v.name = i.completeBaseName();
    v.folder = i.absolutePath();
    v.size = i.size();
    v.mtime = i.lastModified().toSecsSinceEpoch();
    bool inside = false;
    for (const QString &r : roots()) inside |= v.path.startsWith(r.endsWith('/') ? r : r + '/');
    if (known) (inside && isVideo(to) ? m_all : m_outside).insert(v.path, v);
    m_probeQueue.replaceInStrings(from, to);
    rebuildFolders();
    if (m_section == "series" && !std::any_of(m_series.cbegin(), m_series.cend(), [this](const Show &s) { return s.key == m_key; })) {
        // اسم المسلسل نفسه اتغيّر
        m_section = "all";
        m_key.clear();
        for (const Show &s : std::as_const(m_series)) if (s.episodes.contains(v.path)) { m_section = "series"; m_key = s.key; }
    }
    rebuildView();
    m_cacheTimer.start();
    m_watchTimer.start(); // نبص تاني بهدوء: ممكن يكون فولدر جديد
}

void Library::loadCache()
{
    QFile f(Store::dir() + "/library.json");
    if (!f.open(QIODevice::ReadOnly)) return;
    for (const QJsonValue &j : QJsonDocument::fromJson(f.readAll()).array()) {
        QJsonArray a = j.toArray();
        if (a.size() < 7) continue;
        Video v;
        v.path = a[0].toString();
        QFileInfo i(v.path);
        v.name = i.completeBaseName();
        v.folder = i.absolutePath();
        v.size = qint64(a[1].toDouble());
        v.mtime = qint64(a[2].toDouble());
        v.duration = a[3].toDouble();
        v.w = a[4].toInt();
        v.h = a[5].toInt();
        v.probed = a[6].toInt() > 0;
        v.bad = a[6].toInt() == 2;
        m_all.insert(v.path, v);
    }
}

void Library::saveCache()
{
    QJsonArray out;
    for (const Video &v : std::as_const(m_all))
        out << QJsonArray{v.path, double(v.size), double(v.mtime), v.duration, v.w, v.h, v.probed ? (v.bad ? 2 : 1) : 0};
    QSaveFile f(Store::dir() + "/library.json");
    if (!f.open(QIODevice::WriteOnly)) return;
    f.write(QJsonDocument(out).toJson(QJsonDocument::Compact));
    f.commit();
}

// ---------- الصور المصغّرة ----------

class ThumbResponse : public QQuickImageResponse, public QRunnable {
public:
    ThumbResponse(const QString &path, Library *l) : m_path(path), m_library(l) { setAutoDelete(false); }
    QQuickTextureFactory *textureFactory() const override { return QQuickTextureFactory::textureFactoryForImage(m_image); }
    QString errorString() const override { return m_image.isNull() ? QStringLiteral("no picture") : QString(); }
    void cancel() override { m_cancelled = true; }
    void run() override
    {
        if (!m_cancelled) {
            QFileInfo i(m_path);
            QByteArray key = QCryptographicHash::hash((m_path + '|' + QString::number(i.size()) + '|' + QString::number(i.lastModified().toSecsSinceEpoch())).toUtf8(), QCryptographicHash::Sha1).toHex();
            QString dir = QStandardPaths::writableLocation(QStandardPaths::CacheLocation) + "/thumbs";
            QString file = dir + '/' + key + ".jpg";
            if (!m_image.load(file) && i.exists()) {
                Probe p;
                m_image = thumbnail(m_path, 480, 270, &p);
                if (!m_image.isNull()) {
                    QDir().mkpath(dir);
                    m_image.save(file, "JPG", 86);
                }
                QPointer<Library> lib = m_library;
                QString path = m_path;
                if (p.ok && lib) QMetaObject::invokeMethod(lib, [lib, path, p] { if (lib) lib->learned(path, p.duration, p.w, p.h, true); }, Qt::QueuedConnection);
            }
        }
        emit finished();
    }
private:
    QString m_path;
    Library *m_library;
    QImage m_image;
    std::atomic_bool m_cancelled{false};
};

ThumbProvider::ThumbProvider(Library *l) : m_library(l) { m_pool.setMaxThreadCount(std::clamp(QThread::idealThreadCount() / 2, 1, 4)); }

QQuickImageResponse *ThumbProvider::requestImageResponse(const QString &id, const QSize &)
{
    auto *r = new ThumbResponse(QUrl::fromPercentEncoding(id.toUtf8()), m_library);
    m_pool.start(r);
    return r;
}

// ---------- معاينة شريط الوقت ----------

Preview::Preview(QObject *parent) : QObject(parent), m_grabber(new Grabber), m_worker(new QObject)
{
    m_worker->moveToThread(&m_thread);
    connect(this, &Preview::wanted, m_worker, [this] { work(); });
    m_thread.start(QThread::LowPriority);
}

Preview::~Preview()
{
    { QMutexLocker l(&m_lock); m_path.clear(); m_sec = -1; m_serial++; }
    m_thread.quit();
    m_thread.wait();
    delete m_worker;
    delete m_grabber;
}

QImage Preview::image() const { QMutexLocker l(&m_lock); return m_image; }

void Preview::request(const QString &path, double sec)
{
    { QMutexLocker l(&m_lock); m_path = path; m_sec = sec; m_serial++; }
    emit wanted();
}

void Preview::clear()
{
    { QMutexLocker l(&m_lock); m_path.clear(); m_sec = -1; m_serial++; m_image = {}; }
    m_source.clear();
    m_at = -1;
    emit wanted();
    emit ready();
}

void Preview::work()
{
    QString path;
    double sec;
    int serial;
    { QMutexLocker l(&m_lock); path = m_path; sec = m_sec; serial = m_serial; m_sec = -1; }
    if (path.isEmpty()) { m_grabber->close(); return; }
    if (sec < 0) return;
    if (m_grabber->path() != path) m_grabber->open(path);
    QImage i = m_grabber->at(sec, 224, 126);
    if (i.isNull()) return;
    {
        QMutexLocker l(&m_lock);
        if (m_path != path) return;
        m_image = i;
    }
    QMetaObject::invokeMethod(this, [this, sec, serial] {
        m_at = sec;
        m_source = "image://preview/" + QString::number(serial);
        emit ready();
    }, Qt::QueuedConnection);
}

// ---------- استخراج الصوت ----------

Extractor::~Extractor()
{
    m_cancel = true;
    m_pool.waitForDone();
}

void Extractor::start(const QString &path)
{
    m_queue << path;
    emit changed();
    if (!m_busy) next();
}

void Extractor::cancel() { m_queue.clear(); m_cancel = true; emit changed(); }

void Extractor::next()
{
    if (m_queue.isEmpty()) { m_busy = false; emit changed(); return; }
    QString in = m_queue.takeFirst();
    m_busy = true;
    m_cancel = false;
    m_progress = 0;
    m_name = QFileInfo(in).completeBaseName();
    emit changed();
    QString dir = QStandardPaths::writableLocation(QStandardPaths::MusicLocation) + "/OWLVID";
    QDir().mkpath(dir);
    QString out = dir + '/' + m_name + ".mp3";
    for (int i = 2; QFileInfo::exists(out); i++) out = QString("%1/%2 (%3).mp3").arg(dir, m_name).arg(i);
    m_pool.start([this, in, out] {
        QString err = extractMp3(in, out, m_cancel, [this](double p) {
            QMetaObject::invokeMethod(this, [this, p] { m_progress = p; emit changed(); }, Qt::QueuedConnection);
        });
        bool cancelled = m_cancel;
        QMetaObject::invokeMethod(this, [this, out, err, cancelled] {
            if (!cancelled) emit finished(err.isEmpty() ? out : QString(), err);
            next();
        }, Qt::QueuedConnection);
    });
}

// ---------- حفظ مقطع ----------

Cutter::~Cutter()
{
    m_cancel = true;
    m_pool.waitForDone();
}

void Cutter::start(const QString &in, double from, double to, bool soundOnly)
{
    if (m_busy) return;
    m_busy = true;
    m_cancel = false;
    m_progress = 0;
    emit changed();
    QString dir = QStandardPaths::writableLocation(soundOnly ? QStandardPaths::MusicLocation : QStandardPaths::MoviesLocation) + "/OWLVID";
    QDir().mkpath(dir);
    QString base = dir + Ar("/مقطع من ") + QFileInfo(in).completeBaseName().left(80);
    m_pool.start([this, in, base, from, to, soundOnly] {
        QString ext = soundOnly ? QStringLiteral("mp3") : clipKind(in), out = base + "." + ext;
        for (int i = 2; QFileInfo::exists(out); i++) out = base + " (" + QString::number(i) + ")." + ext;
        auto step = [this](double p) { QMetaObject::invokeMethod(this, [this, p] { m_progress = p; emit changed(); }, Qt::QueuedConnection); };
        QString err = soundOnly ? extractMp3(in, out, m_cancel, step, from, to) : saveClip(in, out, from, to, m_cancel, step);
        bool cancelled = m_cancel;
        QMetaObject::invokeMethod(this, [this, out, err, cancelled] {
            m_busy = false;
            emit changed();
            if (!cancelled) emit finished(err.isEmpty() ? out : QString(), err);
        }, Qt::QueuedConnection);
    });
}
