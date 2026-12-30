// اللي بيتحفظ بين مرة ومرة: الإعدادات، آخر مكان في كل فيديو، والقوايم.
#pragma once
#include <QJsonArray>
#include <QJsonObject>
#include <QObject>
#include <QStringList>
#include <QTimer>
#include <QVariant>

class Store : public QObject {
    Q_OBJECT
    Q_PROPERTY(QVariantList lists READ lists NOTIFY listsChanged)
    Q_PROPERTY(QVariantMap last READ last NOTIFY lastChanged)
    Q_PROPERTY(QVariantList unfinished READ unfinished NOTIFY lastChanged)
public:
    explicit Store(QObject *parent = nullptr);
    ~Store() override;

    static QString dir();
    Q_INVOKABLE QVariant get(const QString &key, const QVariant &def = {}) const;
    Q_INVOKABLE void set(const QString &key, const QVariant &value);

    double position(const QString &path) const;
    double progress(const QString &path) const;
    void savePosition(const QString &path, double pos, double dur);
    Q_INVOKABLE bool seen(const QString &path) const;
    Q_INVOKABLE void setSeen(const QString &path, bool on);
    Q_INVOKABLE QVariantList marks(const QString &path) const;
    void setMarks(const QString &path, const QVariantList &marks);
    void follow(const QString &from, const QString &to); // الملف اتغيّر اسمه أو مكانه
    Q_INVOKABLE void forget(const QString &path);
    Q_INVOKABLE void clearHistory();
    QStringList recent() const;
    QVariantMap last() const;
    QVariantList unfinished() const;

    QVariantList lists() const;
    Q_INVOKABLE QString newList(const QString &name, const QStringList &paths = {});
    Q_INVOKABLE void renameList(const QString &id, const QString &name);
    Q_INVOKABLE void removeList(const QString &id);
    Q_INVOKABLE int addToList(const QString &id, const QStringList &paths);
    Q_INVOKABLE void removeFromList(const QString &id, int index);
    Q_INVOKABLE void moveInList(const QString &id, int from, int to);
    void setListItems(const QString &id, const QStringList &paths);
    QStringList listItems(const QString &id) const;
    Q_INVOKABLE QString listName(const QString &id) const;

    void flush();

signals:
    void listsChanged();
    void lastChanged();
    void changed(const QString &key);

private:
    int indexOfList(const QString &id) const;
    void touch();
    QJsonObject m_settings, m_positions, m_marks;
    QJsonArray m_lists;
    QTimer m_timer;
    bool m_dirty = false;
};
