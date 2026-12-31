#include "lang.h"
#include "store.h"
#include <QFile>
#include <QHash>
#include <QJsonDocument>
#include <QJsonObject>
#include <QSettings>
#include <atomic>

static std::atomic_bool s_ar{true};

static const QHash<QString, QString> &table()
{
    static const QHash<QString, QString> t = [] {
        QHash<QString, QString> h;
        QFile f(":/en.json");
        if (f.open(QIODevice::ReadOnly)) {
            const QJsonObject o = QJsonDocument::fromJson(f.readAll()).object();
            for (auto i = o.begin(); i != o.end(); ++i) h.insert(i.key(), i.value().toString());
        }
        return h;
    }();
    return t;
}

QString Ar(const QString &s) { return s_ar ? s : table().value(s, s); }
QString Ar(const char *s) { return Ar(QString::fromUtf8(s)); }

bool Lang::ar() { return s_ar; }
QString Lang::en(const QString &s) const { return table().value(s, s); }

// على ويندوز اللغة في الريجستري، عشان برنامج التثبيت يكتبها ويقراها هو كمان
#ifdef Q_OS_WIN
static QSettings reg() { return QSettings("HKEY_CURRENT_USER\\Software\\OWLVID", QSettings::NativeFormat); }
#endif

void Lang::load()
{
    QString l;
#ifdef Q_OS_WIN
    l = reg().value("Lang").toString();
#endif
    if (l.isEmpty()) {
        QFile f(Store::dir() + "/owlvid.json");
        if (f.open(QIODevice::ReadOnly)) l = QJsonDocument::fromJson(f.readAll()).object()["settings"].toObject()["lang"].toString();
    }
    s_ar = l != "en";
}

void Lang::set(bool arabic)
{
    if (arabic == s_ar) return;
    s_ar = arabic;
#ifdef Q_OS_WIN
    reg().setValue("Lang", arabic ? "ar" : "en");
#endif
    emit changed();
}
