// الربط مع ويندوز: الاختصارات، شريط المهام، أزرار الميديا، فتح الملفات من برّه.
#pragma once
#include <QObject>
#include <QStringList>
#include <QVariant>

class QLocalServer;
class QSystemTrayIcon;
class QMenu;
class QAction;
class QQuickWindow;

class System : public QObject {
    Q_OBJECT
    Q_PROPERTY(QString version READ version CONSTANT)
    Q_PROPERTY(bool windows READ windows CONSTANT)
    Q_PROPERTY(bool trayVisible READ trayVisible NOTIFY trayChanged)
public:
    explicit System(QObject *parent = nullptr);
    ~System() override;

    static bool sendToRunning(const QStringList &files);
    void listen();
    void attach(QQuickWindow *w);
    static void registerTypes(bool on);
    void relabel(); // اللغة اتغيّرت

    QString version() const;
    bool windows() const;
    bool trayVisible() const;

    Q_INVOKABLE QStringList pickFiles();
    Q_INVOKABLE QString pickFolder();
    Q_INVOKABLE QString pickSubtitle(const QString &beside);
    Q_INVOKABLE void reveal(const QString &path);
    Q_INVOKABLE bool trash(const QString &path);
    Q_INVOKABLE bool erase(const QString &path); // نهائي
    Q_INVOKABLE QString pickTarget(const QString &start);
    Q_INVOKABLE void openDefaultApps();
    Q_INVOKABLE void openLicenses();
    Q_INVOKABLE void setAwake(int mode); // 0 عادي، 1 الجهاز صاحي، 2 الشاشة كمان
    Q_INVOKABLE void setTray(bool on);
    Q_INVOKABLE void media(const QString &title, bool active, bool playing, bool hasPrev, bool hasNext);
    Q_INVOKABLE QStringList localFiles(const QList<QUrl> &urls) const;
    Q_INVOKABLE void copy(const QString &text);

    bool eventFilter(QObject *o, QEvent *e) override;

signals:
    void opened(const QStringList &files, bool append);
    void raise();
    void key(const QString &action, double value, bool repeated);
    void keyUp(const QString &action);
    void mediaButton(const QString &action);
    void trayChanged();

private:
    void receive(const QByteArray &data);
    QLocalServer *m_server = nullptr;
    QQuickWindow *m_window = nullptr;
    QSystemTrayIcon *m_tray = nullptr;
    QMenu *m_menu = nullptr;
    QAction *m_trayTitle = nullptr, *m_trayPlay = nullptr, *m_trayNext = nullptr, *m_trayPrev = nullptr;
    qint64 m_lastOpen = 0;
    class WinMedia *m_media = nullptr;
};
