#include "files.h"
#include "library.h"
#include "store.h"
#include <QCoreApplication>
#include <QCryptographicHash>
#include <QDateTime>
#include <QDir>
#include <QFile>
#include <QFileInfo>
#include <QRegularExpression>
#include <QStorageInfo>
#include <QThread>
#ifdef Q_OS_WIN
#include <io.h>
#include <windows.h>
#else
#include <cerrno>
#include <cstdio>
#include <unistd.h>
#endif

enum Err { Fine, Exists, OtherDisk, Open, Refused, Gone };

#ifdef Q_OS_WIN
static std::wstring wide(const QString &p)
{
    QString n = QDir::toNativeSeparators(p);
    if (n.size() > 240 && !n.startsWith("\\\\?\\")) n = n.startsWith("\\\\") ? "\\\\?\\UNC" + n.mid(1) : "\\\\?\\" + n;
    return n.toStdWString();
}
#endif

// تغيير مكان من غير ما يتكتب فوق أي حاجة، ومن غير نسخ.
static Err shift(const QString &from, const QString &to)
{
#ifdef Q_OS_WIN
    if (MoveFileExW(wide(from).c_str(), wide(to).c_str(), 0)) return Fine;
    switch (GetLastError()) {
    case ERROR_ALREADY_EXISTS: case ERROR_FILE_EXISTS: return Exists;
    case ERROR_NOT_SAME_DEVICE: return OtherDisk;
    case ERROR_SHARING_VIOLATION: case ERROR_LOCK_VIOLATION: return Open;
    case ERROR_FILE_NOT_FOUND: case ERROR_PATH_NOT_FOUND: return Gone;
    default: return Refused;
    }
#else
    if (from.compare(to, Qt::CaseInsensitive) && QFileInfo::exists(to)) return Exists;
    if (::rename(QFile::encodeName(from).constData(), QFile::encodeName(to).constData()) == 0) return Fine;
    return errno == EXDEV ? OtherDisk : errno == ENOENT ? Gone : Refused;
#endif
}

// الصورة المصغّرة أو المعاينة ممكن تكون لسه ماسكة الملف لحظة، فبنجرّب كام مرة.
static Err shiftPatiently(const QString &from, const QString &to)
{
    Err e = Fine;
    for (int i = 0; i < 25; i++) {
        e = shift(from, to);
        if (e != Open && e != Refused) return e;
        QThread::msleep(120);
    }
    return e;
}

static bool erasePatiently(const QString &path)
{
    for (int i = 0; i < 40; i++) {
        if (QFile::remove(path) || !QFileInfo::exists(path)) return true;
        if (i == 2) QFile::setPermissions(path, QFile::permissions(path) | QFile::WriteOwner | QFile::WriteUser); // ملف للقراءة بس
        QThread::msleep(120);
    }
    return false;
}

static QString why(Err e)
{
    switch (e) {
    case Exists: return QStringLiteral("فيه ملف بنفس الاسم هناك");
    case Open: return QStringLiteral("الفيديو مفتوح في برنامج تاني، اقفله وجرّب تاني");
    case Gone: return QStringLiteral("الفيديو ده مبقاش في مكانه");
    default: return QStringLiteral("ويندوز رفض التعديل على الملف ده");
    }
}

// ---------- الأسامي ----------

static QString cleaned(QString s)
{
    static const QRegularExpression bad("[\\\\/:*?\"<>|\\x00-\\x1F\\x{200E}\\x{200F}\\x{202A}-\\x{202E}\\x{2066}-\\x{2069}]");
    static const QRegularExpression reserved("^(con|prn|aux|nul|com[0-9]|lpt[0-9])(\\..*)?$", QRegularExpression::CaseInsensitiveOption);
    s = s.replace(bad, " ").simplified();
    while (s.startsWith('.')) s = s.mid(1).trimmed();
    s = s.left(180);
    while (s.endsWith('.') || s.endsWith(' ')) s.chop(1);
    if (reserved.match(s).hasMatch()) s += "_";
    return s;
}

QString Mover::cleanName(const QString &s) const { return cleaned(s); }
bool Mover::folderFree(const QString &parent, const QString &name) const { return !QFileInfo::exists(parent + '/' + name); }

static QString suffix(const QString &path) { QString s = QFileInfo(path).suffix(); return s.isEmpty() ? QString() : "." + s; }

static QString freeName(const QString &dir, const QString &file)
{
    QString p = QDir(dir).filePath(file);
    const QString b = QFileInfo(file).completeBaseName(), x = suffix(file);
    for (int i = 2; QFileInfo::exists(p); i++) p = QDir(dir).filePath(b + " (" + QString::number(i) + ")" + x);
    return p;
}

// ---------- الترجمة اللي جنب الفيديو ----------

static QList<QPair<QString, QString>> beside(const QString &video) // {مكان الملف، اللي بعد الاسم}
{
    static const QRegularExpression sub("^\\.([a-z]{2,3}([-_][a-z]{2,4})?\\.)?(srt|ass|ssa|vtt|sub|idx|smi|sup)$", QRegularExpression::CaseInsensitiveOption);
    QFileInfo v(video);
    const QString b = v.completeBaseName();
    QList<QPair<QString, QString>> out;
    for (const QFileInfo &i : QDir(v.absolutePath()).entryInfoList(QDir::Files))
        if (i.fileName().startsWith(b) && sub.match(i.fileName().mid(b.size())).hasMatch()) out << qMakePair(i.absoluteFilePath(), i.fileName().mid(b.size()));
    return out;
}

static bool shared(const QString &video) // فيديو تاني بنفس الاسم وامتداد مختلف
{
    QFileInfo v(video);
    for (const QFileInfo &i : QDir(v.absolutePath()).entryInfoList(QDir::Files))
        if (i.absoluteFilePath() != v.absoluteFilePath() && i.completeBaseName() == v.completeBaseName() && Library::videoExtensions().contains(i.suffix().toLower())) return true;
    return false;
}

// ---------- الشغل في الخلفية ----------

static QString partNote() { return Store::dir() + "/copying.txt"; }

static void notePart(const QString &part)
{
    if (part.isEmpty()) { QFile::remove(partNote()); return; }
    QFile f(partNote());
    if (f.open(QIODevice::WriteOnly)) f.write(part.toUtf8());
}

Mover::Mover(QObject *parent) : QObject(parent)
{
    m_pool.setMaxThreadCount(1);
    // لو البرنامج أو الجهاز وقف في نص نسخ، النص المكتوب بيتشال
    QFile f(partNote());
    if (f.open(QIODevice::ReadOnly)) {
        QString part = QString::fromUtf8(f.readAll());
        f.close();
        if (QFileInfo(part).fileName().startsWith(".owlvid-") && part.endsWith(".part")) QFile::remove(part);
        QFile::remove(partNote());
    }
}

Mover::~Mover()
{
    m_cancel = true;
    while (!m_pool.waitForDone(30)) QCoreApplication::sendPostedEvents(this); // الخلفية ممكن تكون مستنية رد من هنا
}

void Mover::tell(const QString &from, const QString &to, bool reopen)
{
    QMetaObject::invokeMethod(this, [this, from, to, reopen] { emit moved(from, to, reopen); }, Qt::BlockingQueuedConnection);
}

void Mover::step(double p, bool force)
{
    qint64 now = QDateTime::currentMSecsSinceEpoch();
    if (!force && now - m_told < 80) return;
    m_told = now;
    QMetaObject::invokeMethod(this, [this, p] { m_progress = p; m_showing = m_busy; emit changed(); }, Qt::QueuedConnection);
}

void Mover::run(const QString &label, std::function<QVariantMap()> job)
{
    if (m_busy) return;
    m_busy = true;
    m_showing = false;
    m_cancel = false;
    m_progress = 0;
    m_label = label;
    emit changed();
    m_pool.start([this, job] {
        QVariantMap r = job();
        QMetaObject::invokeMethod(this, [this, r] {
            m_busy = m_showing = false;
            emit changed();
            emit finished(r);
        }, Qt::QueuedConnection);
    });
}

void Mover::rename(const QString &path, const QString &base)
{
    run({}, [=, this]() -> QVariantMap {
        QVariantMap r{{"kind", "rename"}, {"path", path}};
        const QString b = cleaned(base), to = QDir(QFileInfo(path).absolutePath()).filePath(b + suffix(path));
        if (b.isEmpty()) { r["why"] = QStringLiteral("اكتب اسم للفيديو"); return r; }
        if (to == path) { r["same"] = true; return r; }
        const bool letters = !to.compare(path, Qt::CaseInsensitive); // حروف كبيرة وصغيرة بس
        if (!QFileInfo::exists(path)) { r["why"] = why(Gone); return r; }
        if (!letters && QFileInfo::exists(to)) { r["why"] = QStringLiteral("فيه فيديو تاني بالاسم ده في نفس الفولدر"); r["clash"] = true; return r; }
        const auto subs = beside(path);
        const bool both = shared(path);
        if (Err e = shiftPatiently(path, to); e != Fine) { r["why"] = why(e); return r; }
        QVariantList done{QVariantMap{{"from", path}, {"to", to}}};
        for (auto &s : subs) {
            const QString t = QDir(QFileInfo(to).absolutePath()).filePath(b + s.second);
            if (!letters && QFileInfo::exists(t)) continue;
            if (both ? QFile::copy(s.first, t) : shift(s.first, t) == Fine) if (!both) done << QVariantMap{{"from", s.first}, {"to", t}};
        }
        tell(path, to, false);
        r["done"] = done;
        r["count"] = 1;
        return r;
    });
}

void Mover::transfer(const QStringList &paths, const QString &dir, bool move)
{
    const QString d = QDir::cleanPath(dir), leaf = QFileInfo(d).fileName().isEmpty() ? QDir::toNativeSeparators(d) : QFileInfo(d).fileName();
    run((move ? QStringLiteral("بينقل لـ ") : QStringLiteral("بينسخ لـ ")) + leaf, [=, this]() -> QVariantMap {
        QVariantMap r{{"kind", move ? "move" : "copy"}, {"dir", d}, {"leaf", leaf}, {"asked", int(paths.size())}, {"renamed", 0}, {"crossed", false}};
        QVariantList done;
        double all = 0, gone = 0;
        int ok = 0, failed = 0;
        for (const QString &p : paths) all += std::max<qint64>(1, QFileInfo(p).size());
        for (const QString &p : paths) {
            if (m_cancel) break;
            const double size = std::max<qint64>(1, QFileInfo(p).size());
            const QString e = one(p, d, move, gone / all, (gone + size) / all, r, done);
            gone += size;
            if (e == "stop") break;
            if (e.isEmpty()) ok++;
            else { failed++; r["why"] = e; }
        }
        r["done"] = done;
        r["count"] = ok;
        r["failed"] = failed;
        r["stopped"] = bool(m_cancel);
        return r;
    });
}

QString Mover::one(const QString &from, const QString &dir, bool move, double a, double b, QVariantMap &r, QVariantList &done)
{
    const QFileInfo f(from);
    if (!f.exists()) return why(Gone);
    if (!QDir().mkpath(dir)) return QStringLiteral("مش قادر أعمل الفولدر ده");
    if (move && QDir(dir) == QDir(f.absolutePath())) return {};
    const auto subs = beside(from);
    const bool both = !move || shared(from);
    QString to = freeName(dir, f.fileName());
    auto takeSubs = [&] {
        for (auto &s : subs) {
            const QString t = QDir(dir).filePath(QFileInfo(to).completeBaseName() + s.second);
            if (QFileInfo::exists(t)) continue;
            if (!both && shift(s.first, t) == Fine) { done << QVariantMap{{"from", s.first}, {"to", t}}; continue; }
            if (QFile::copy(s.first, t) && !both) QFile::remove(s.first);
        }
    };
    if (move) {
        Err e = shiftPatiently(from, to);
        if (e == Fine) {
            if (QFileInfo(to).fileName() != f.fileName()) r["renamed"] = r["renamed"].toInt() + 1;
            done << QVariantMap{{"from", from}, {"to", to}};
            takeSubs();
            tell(from, to, false);
            return {};
        }
        if (e != OtherDisk) return why(e);
        r["crossed"] = true;
    }
    QStorageInfo disk(dir);
    if (disk.isValid() && disk.bytesAvailable() < f.size() + (8 << 20)) return QStringLiteral("المساحة الفاضية هناك مش كفاية");
    const QString part = QDir(dir).filePath(".owlvid-" + QString::number(QDateTime::currentMSecsSinceEpoch()) + ".part");
    notePart(part);
    QString e = duplicate(from, part, a, b);
    if (e.isEmpty()) {
        to = freeName(dir, f.fileName());
        if (shiftPatiently(part, to) != Fine) e = QStringLiteral("ويندوز رفض الكتابة في الفولدر ده");
    }
    if (!e.isEmpty()) { erasePatiently(part); notePart({}); return e; }
    notePart({});
    if (QFileInfo(to).fileName() != f.fileName()) r["renamed"] = r["renamed"].toInt() + 1;
    if (move) {
        tell(from, to, true); // اللي شغّال بيفتح النسخة الجديدة ويسيب القديمة
        if (!erasePatiently(from)) { takeSubs(); return QStringLiteral("النسخة الجديدة اتعملت، والأصلي فضل مكانه لأنه مفتوح في برنامج تاني"); }
    }
    takeSubs();
    return {};
}

// نسخة كاملة، وبعدها بتتقرا تاني وتتقارن بالأصلي.
QString Mover::duplicate(const QString &from, const QString &to, double a, double b)
{
    QFile in(from), out(to);
    if (!in.open(QIODevice::ReadOnly)) return why(Open);
    if (!out.open(QIODevice::WriteOnly | QIODevice::NewOnly)) return QStringLiteral("ويندوز رفض الكتابة في الفولدر ده");
    QCryptographicHash x(QCryptographicHash::Md5), y(QCryptographicHash::Md5);
    const double size = std::max<qint64>(1, in.size());
    QByteArray buf(4 << 20, Qt::Uninitialized);
    qint64 n = 0, k;
    while ((k = in.read(buf.data(), buf.size())) > 0) {
        if (m_cancel) return "stop";
        if (out.write(buf.constData(), k) != k) return QStringLiteral("المساحة خلصت في النص، والفيديو الأصلي سليم مكانه");
        x.addData(buf.constData(), k);
        n += k;
        step(a + (b - a) * .7 * n / size);
    }
    if (k < 0 || n != in.size()) return QStringLiteral("القراية وقفت في النص، والفيديو الأصلي سليم مكانه");
    bool ok = out.flush();
#ifdef Q_OS_WIN
    ok = ok && FlushFileBuffers(reinterpret_cast<HANDLE>(_get_osfhandle(out.handle())));
#else
    ok = ok && fsync(out.handle()) == 0;
#endif
    out.setFileTime(QFileInfo(from).lastModified(), QFileDevice::FileModificationTime);
    out.close();
    if (!ok || out.error() != QFileDevice::NoError || !out.open(QIODevice::ReadOnly)) return QStringLiteral("النسخ وقف في النص، والفيديو الأصلي سليم مكانه");
    n = 0;
    while ((k = out.read(buf.data(), buf.size())) > 0) {
        if (m_cancel) return "stop";
        y.addData(buf.constData(), k);
        n += k;
        step(a + (b - a) * (.7 + .3 * n / size));
    }
    if (n != in.size() || x.result() != y.result()) return QStringLiteral("النسخة طلعت ناقصة فاتشالت، والأصلي سليم مكانه");
    return {};
}

void Mover::putBack(const QVariantList &pairs)
{
    run({}, [=, this]() -> QVariantMap {
        int ok = 0, failed = 0;
        QString e;
        for (const QVariant &v : pairs) {
            const QString from = v.toMap()["to"].toString(), to = v.toMap()["from"].toString();
            if (Err x = shiftPatiently(from, to); x == Fine) { ok++; tell(from, to, false); }
            else { failed++; e = why(x); }
        }
        return {{"kind", "back"}, {"count", ok}, {"failed", failed}, {"why", e}};
    });
}
