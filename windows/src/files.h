// الشغل على ملفات الفيديو نفسها: اسم ونقل ونسخ.
// القاعدة: مفيش ملف بيتكتب فوق ملف، والأصلي مبيتمسحش غير بعد ما النسخة تتقرا تاني وتطلع زيه بالظبط.
#pragma once
#include <QObject>
#include <QStringList>
#include <QThreadPool>
#include <QVariant>
#include <atomic>
#include <functional>

class Mover : public QObject {
    Q_OBJECT
    Q_PROPERTY(bool busy READ busy NOTIFY changed)
    Q_PROPERTY(bool showing READ showing NOTIFY changed)
    Q_PROPERTY(double progress READ progress NOTIFY changed)
    Q_PROPERTY(QString label READ label NOTIFY changed)
public:
    explicit Mover(QObject *parent = nullptr);
    ~Mover() override;
    bool busy() const { return m_busy; }
    bool showing() const { return m_showing; }
    double progress() const { return m_progress; }
    QString label() const { return m_label; }

    // كلهم بيشتغلوا في الخلفية، والنتيجة بتيجي في finished
    Q_INVOKABLE void rename(const QString &path, const QString &base);
    Q_INVOKABLE void transfer(const QStringList &paths, const QString &dir, bool move);
    Q_INVOKABLE void putBack(const QVariantList &pairs); // تراجع
    Q_INVOKABLE void cancel() { m_cancel = true; }
    Q_INVOKABLE bool folderFree(const QString &parent, const QString &name) const;
    Q_INVOKABLE QString cleanName(const QString &s) const;

signals:
    void changed();
    // الملف بقى في مكان جديد. reopen: القديم هيتمسح، فاللي فاتحه يفتح الجديد
    void moved(const QString &from, const QString &to, bool reopen);
    void finished(const QVariantMap &result);

private:
    void run(const QString &label, std::function<QVariantMap()> job);
    void tell(const QString &from, const QString &to, bool reopen);
    void step(double p, bool force = false);
    QString one(const QString &from, const QString &dir, bool move, double a, double b, QVariantMap &r, QVariantList &done);
    QString duplicate(const QString &from, const QString &to, double a, double b);

    QThreadPool m_pool;
    std::atomic_bool m_cancel{false};
    bool m_busy = false, m_showing = false;
    double m_progress = 0;
    qint64 m_told = 0;
    QString m_label;
};
