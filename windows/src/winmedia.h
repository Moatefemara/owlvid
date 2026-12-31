// أزرار الصورة الصغيرة في شريط المهام، ولوحة الميديا وشاشة القفل في ويندوز.
#pragma once
#include <QAbstractNativeEventFilter>
#include <QObject>
#include <QString>

class WinMedia : public QObject, public QAbstractNativeEventFilter {
    Q_OBJECT
public:
#ifdef Q_OS_WIN
    WinMedia(struct HWND__ *h, QObject *parent);
    ~WinMedia() override;
    void update(const QString &title, bool active, bool playing, bool hasPrev, bool hasNext);
    void relabel(); // اللغة اتغيّرت
    bool hasControls() const;
    bool nativeEventFilter(const QByteArray &type, void *message, qintptr *result) override;
private:
    void taskbar(bool create);
    void startControls();
    struct Private;
    Private *d;
#else
    void update(const QString &, bool, bool, bool, bool) {}
    void relabel() {}
    bool nativeEventFilter(const QByteArray &, void *, qintptr *) override { return false; }
#endif
signals:
    void pressed(const QString &action);
};
