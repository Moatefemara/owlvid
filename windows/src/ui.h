// البومة والأيقونات، مرسومين بالكود.
#pragma once
#include <QQuickImageProvider>
#include <QQuickPaintedItem>

class Owl : public QQuickPaintedItem {
    Q_OBJECT
    Q_PROPERTY(qreal lookX MEMBER m_lookX NOTIFY moved)
    Q_PROPERTY(qreal lookY MEMBER m_lookY NOTIFY moved)
    Q_PROPERTY(qreal blink MEMBER m_blink NOTIFY moved)
    Q_PROPERTY(bool showPlay MEMBER m_showPlay NOTIFY moved)
public:
    explicit Owl(QQuickItem *parent = nullptr);
    void paint(QPainter *p) override;
signals:
    void moved();
private:
    qreal m_lookX = 0, m_lookY = 0, m_blink = 0;
    bool m_showPlay = true;
};

// image://icon/<name>/<color>
class IconProvider : public QQuickImageProvider {
public:
    IconProvider() : QQuickImageProvider(QQuickImageProvider::Image) {}
    QImage requestImage(const QString &id, QSize *size, const QSize &requested) override;
};
