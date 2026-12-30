// العلامة المتحركة والأيقونات.
#pragma once
#include <QQuickImageProvider>
#include <QQuickPaintedItem>

// العلامة وهي عايشة: الكمرتين بيفتحوا ويقفلوا زي الجفون، والبرج بيلف، والبؤبؤ بيبص ناحية الماوس.
class Eye : public QQuickPaintedItem {
    Q_OBJECT
    Q_PROPERTY(qreal lookX MEMBER m_lookX NOTIFY moved)
    Q_PROPERTY(qreal lookY MEMBER m_lookY NOTIFY moved)
    Q_PROPERTY(qreal open MEMBER m_open NOTIFY moved)
    Q_PROPERTY(qreal spin MEMBER m_spin NOTIFY moved)
public:
    explicit Eye(QQuickItem *parent = nullptr);
    void paint(QPainter *p) override;
signals:
    void moved();
private:
    qreal m_lookX = 0, m_lookY = 0, m_open = 1, m_spin = 0;
};

// image://icon/<name>/<color>
class IconProvider : public QQuickImageProvider {
public:
    IconProvider() : QQuickImageProvider(QQuickImageProvider::Image) {}
    QImage requestImage(const QString &id, QSize *size, const QSize &requested) override;
};
