#include "store.h"
#include <QDateTime>
#include <QDir>
#include <QFile>
#include <QFileInfo>
#include <QJsonDocument>
#include <QSaveFile>
#include <QStandardPaths>
#include <algorithm>

QString Store::dir()
{
    static const QString d = [] {
        QString p = QStandardPaths::writableLocation(QStandardPaths::AppDataLocation);
        QDir().mkpath(p);
        return p;
    }();
    return d;
}

Store::Store(QObject *parent) : QObject(parent)
{
    QFile f(dir() + "/owlvid.json");
    if (f.open(QIODevice::ReadOnly)) {
        QJsonParseError e;
        QJsonObject o = QJsonDocument::fromJson(f.readAll(), &e).object();
        if (e.error != QJsonParseError::NoError) {
            // نسيب نسخة من الملف البايظ بدل ما نمسحه من غير ما حد يعرف
            QFile::remove(dir() + "/owlvid.bad.json");
            f.copy(dir() + "/owlvid.bad.json");
        }
        m_settings = o["settings"].toObject();
        m_positions = o["positions"].toObject();
        m_lists = o["lists"].toArray();
        m_marks = o["marks"].toObject();
    }
    m_timer.setSingleShot(true);
    m_timer.setInterval(700);
    connect(&m_timer, &QTimer::timeout, this, &Store::flush);
}

Store::~Store() { flush(); }

void Store::touch()
{
    m_dirty = true;
    if (!m_timer.isActive()) m_timer.start();
}

void Store::flush()
{
    if (!m_dirty) return;
    m_dirty = false;
    QSaveFile f(dir() + "/owlvid.json");
    if (!f.open(QIODevice::WriteOnly)) return;
    f.write(QJsonDocument(QJsonObject{{"settings", m_settings}, {"positions", m_positions}, {"lists", m_lists}, {"marks", m_marks}}).toJson(QJsonDocument::Compact));
    f.commit();
}

QVariant Store::get(const QString &key, const QVariant &def) const
{
    auto it = m_settings.constFind(key);
    return it == m_settings.constEnd() ? def : it->toVariant();
}

void Store::set(const QString &key, const QVariant &value)
{
    QJsonValue v = QJsonValue::fromVariant(value);
    if (m_settings.value(key) == v) return;
    m_settings[key] = v;
    touch();
    emit changed(key);
}

double Store::position(const QString &path) const { return m_positions[path].toObject()["p"].toDouble(); }

double Store::progress(const QString &path) const
{
    QJsonObject o = m_positions[path].toObject();
    double p = o["p"].toDouble(), d = o["d"].toDouble();
    return d > 0 ? std::clamp(p / d, 0.0, 1.0) : 0;
}

void Store::savePosition(const QString &path, double pos, double dur)
{
    if (path.isEmpty()) return;
    bool finished = dur > 0 && pos > dur - 4;
    bool seen = m_positions[path].toObject()["s"].toBool() || finished || (dur > 60 && pos > dur * 0.92);
    if (finished || pos < 3) pos = 0;
    m_positions[path] = QJsonObject{{"p", pos}, {"d", dur}, {"t", double(QDateTime::currentSecsSinceEpoch())}, {"s", seen}};
    if (m_positions.size() > 3000) {
        QString oldest;
        double t = 1e18;
        for (auto it = m_positions.begin(); it != m_positions.end(); ++it)
            if (double x = it->toObject()["t"].toDouble(); x < t) { t = x; oldest = it.key(); }
        m_positions.remove(oldest);
    }
    touch();
    emit lastChanged();
}

bool Store::seen(const QString &path) const { return m_positions[path].toObject()["s"].toBool(); }

void Store::setSeen(const QString &path, bool on)
{
    QJsonObject o = m_positions[path].toObject();
    if (on) o["p"] = 0;
    o["s"] = on;
    if (!o.contains("t")) o["t"] = double(QDateTime::currentSecsSinceEpoch());
    m_positions[path] = o;
    touch();
    emit lastChanged();
}

QVariantList Store::marks(const QString &path) const { return m_marks[path].toArray().toVariantList(); }

void Store::setMarks(const QString &path, const QVariantList &marks)
{
    if (marks.isEmpty()) m_marks.remove(path);
    else m_marks[path] = QJsonArray::fromVariantList(marks);
    touch();
}

void Store::follow(const QString &from, const QString &to)
{
    for (QJsonObject *o : {&m_positions, &m_marks})
        if (o->contains(from)) { o->insert(to, o->value(from)); o->remove(from); }
    bool any = false;
    for (int i = 0; i < m_lists.size(); i++) {
        QJsonObject l = m_lists[i].toObject();
        QJsonArray items = l["items"].toArray();
        bool here = false;
        for (int k = 0; k < items.size(); k++) if (items[k].toString() == from) { items[k] = to; here = true; }
        if (!here) continue;
        l["items"] = items;
        m_lists[i] = l;
        any = true;
    }
    touch();
    flush(); // الملف اتحرّك خلاص، فالحفظ ميستناش
    if (any) emit listsChanged();
    emit lastChanged();
}

void Store::forget(const QString &path)
{
    m_positions.remove(path);
    touch();
    emit lastChanged();
}

void Store::clearHistory()
{
    m_positions = {};
    touch();
    emit lastChanged();
}

QStringList Store::recent() const
{
    QList<QPair<double, QString>> all;
    for (auto it = m_positions.begin(); it != m_positions.end(); ++it) if (it->toObject().contains("d")) all.append({it->toObject()["t"].toDouble(), it.key()});
    std::sort(all.begin(), all.end(), [](auto &a, auto &b) { return a.first > b.first; });
    QStringList out;
    for (auto &p : all) {
        out << p.second;
        if (out.size() >= 100) break;
    }
    return out;
}

// كل اللي لسه مخلصش، آخر واحد اتفتح في الأول
QVariantList Store::unfinished() const
{
    QVariantList out;
    for (const QString &p : recent()) {
        QJsonObject o = m_positions[p].toObject();
        if (o["p"].toDouble() <= 0 || !QFileInfo::exists(p)) continue;
        out << QVariantMap{{"path", p}, {"name", QFileInfo(p).completeBaseName()}, {"pos", o["p"].toDouble()}, {"dur", o["d"].toDouble()}};
        if (out.size() >= 12) break;
    }
    return out;
}

QVariantMap Store::last() const
{
    for (const QString &p : recent()) {
        QJsonObject o = m_positions[p].toObject();
        if (o["p"].toDouble() <= 0) continue;
        if (!QFileInfo::exists(p)) continue;
        return {{"path", p}, {"name", QFileInfo(p).completeBaseName()}, {"pos", o["p"].toDouble()}, {"dur", o["d"].toDouble()}};
    }
    return {};
}

int Store::indexOfList(const QString &id) const
{
    for (int i = 0; i < m_lists.size(); i++)
        if (m_lists[i].toObject()["id"].toString() == id) return i;
    return -1;
}

QVariantList Store::lists() const
{
    QVariantList out;
    for (const QJsonValue &v : m_lists) {
        QJsonObject o = v.toObject();
        QJsonArray it = o["items"].toArray();
        out << QVariantMap{{"id", o["id"].toString()}, {"name", o["name"].toString()}, {"count", it.size()}, {"first", it.isEmpty() ? QString() : it[0].toString()}};
    }
    return out;
}

QString Store::newList(const QString &name, const QStringList &paths)
{
    QString id = QString::number(QDateTime::currentMSecsSinceEpoch(), 36);
    m_lists.append(QJsonObject{{"id", id}, {"name", name.trimmed()}, {"items", QJsonArray::fromStringList(paths)}});
    touch();
    emit listsChanged();
    return id;
}

void Store::renameList(const QString &id, const QString &name)
{
    int i = indexOfList(id);
    if (i < 0 || name.trimmed().isEmpty()) return;
    QJsonObject o = m_lists[i].toObject();
    o["name"] = name.trimmed();
    m_lists[i] = o;
    touch();
    emit listsChanged();
}

void Store::removeList(const QString &id)
{
    int i = indexOfList(id);
    if (i < 0) return;
    m_lists.removeAt(i);
    touch();
    emit listsChanged();
}

QStringList Store::listItems(const QString &id) const
{
    int i = indexOfList(id);
    QStringList out;
    if (i >= 0)
        for (const QJsonValue &v : m_lists[i].toObject()["items"].toArray()) out << v.toString();
    return out;
}

QString Store::listName(const QString &id) const
{
    int i = indexOfList(id);
    return i < 0 ? QString() : m_lists[i].toObject()["name"].toString();
}

void Store::setListItems(const QString &id, const QStringList &paths)
{
    int i = indexOfList(id);
    if (i < 0) return;
    QJsonObject o = m_lists[i].toObject();
    o["items"] = QJsonArray::fromStringList(paths);
    m_lists[i] = o;
    touch();
    emit listsChanged();
}

int Store::addToList(const QString &id, const QStringList &paths)
{
    QStringList items = listItems(id);
    int n = 0;
    for (const QString &p : paths)
        if (!items.contains(p)) { items << p; n++; }
    if (n) setListItems(id, items);
    return n;
}

void Store::removeFromList(const QString &id, int index)
{
    QStringList items = listItems(id);
    if (index < 0 || index >= items.size()) return;
    items.removeAt(index);
    setListItems(id, items);
}

void Store::moveInList(const QString &id, int from, int to)
{
    QStringList items = listItems(id);
    if (from < 0 || to < 0 || from >= items.size() || to >= items.size() || from == to) return;
    items.move(from, to);
    setListItems(id, items);
}
