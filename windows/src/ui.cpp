#include "ui.h"
#include <QHash>
#include <QPainter>
#include <QPainterPath>
#include <QSvgRenderer>
#include <QtMath>
#include <cmath>

// مقاسات الرسمة الأصلية
static constexpr qreal W = 417, H = 402, MID = 201, EX = 165, EY = 201, SHUT = 18.8;

Eye::Eye(QQuickItem *parent) : QQuickPaintedItem(parent)
{
    setAntialiasing(true);
    connect(this, &Eye::moved, this, [this] { update(); });
}

void Eye::paint(QPainter *p)
{
    enum { Up, Down, Post, Steel, Rim, Pupil };
    static const char *names[] = {"up", "down", "post", "steel", "rim", "pupil"};
    // القطع بتتصغّر مرة واحدة لكل مقاس، عشان الحركة تفضل خفيفة
    static QHash<int, QList<QImage>> cache;
    const qreal s = std::min(width() / W, height() / H), dpr = p->device()->devicePixelRatioF() * p->deviceTransform().m11();
    const int px = std::max(8, int(std::ceil(W * s * std::max(1.0, dpr))));
    if (!cache.contains(px)) {
        QList<QImage> l;
        for (const char *n : names) l << QImage(QStringLiteral(":/eye/%1.png").arg(n)).convertToFormat(QImage::Format_ARGB32_Premultiplied).scaledToWidth(px, Qt::SmoothTransformation);
        if (cache.size() > 12) cache.clear();
        cache[px] = l;
    }
    const QList<QImage> &im = cache[px];
    const QRectF box(0, 0, W, H);
    auto turn = [&](int part, qreal deg, qreal cx, qreal cy) {
        p->save();
        p->translate(cx, cy);
        p->rotate(deg);
        p->translate(-cx, -cy);
        p->drawImage(box, im[part]);
        p->restore();
    };
    p->setRenderHints(QPainter::Antialiasing | QPainter::SmoothPixmapTransform);
    p->translate((width() - W * s) / 2, (height() - H * s) / 2);
    p->scale(s, s);
    const qreal o = std::max(0.0, m_open), a = SHUT * (1 - o);
    if (o > 0.02) {
        const qreal gap = std::tan(qDegreesToRadians(SHUT - a)) * (W + 4) + 2;
        QPainterPath in;
        in.addPolygon(QPolygonF{{W, MID - 2}, {0, MID - gap}, {0, MID + gap}, {W, MID + 2}});
        in.closeSubpath();
        p->save();
        p->setClipPath(in);
        p->fillPath(in, QColor(8, 9, 10));
        p->drawImage(box, im[Post]);
        turn(Steel, m_spin, EX, EY);
        p->drawImage(box, im[Rim]);
        p->drawImage(box.translated(m_lookX * 34, m_lookY * 34), im[Pupil]);
        p->restore();
    }
    turn(Down, a, W, MID);
    turn(Up, -a, W, MID);
}

// f = مليان، s = خط. كل الأيقونات على مربع 24×24.
static const QHash<QString, const char *> &icons()
{
    static const QHash<QString, const char *> m = {
        {"back", "<path class='s' d='M5 12h14M13 6l6 6-6 6'/>"},
        {"play", "<path class='f' d='M7.6 4.9v14.2a.8.8 0 0 0 1.2.7l11.3-7.1a.8.8 0 0 0 0-1.4L8.8 4.2a.8.8 0 0 0-1.2.7z'/>"},
        {"pause", "<rect class='f' x='6' y='4.8' width='4.2' height='14.4' rx='1.2'/><rect class='f' x='13.8' y='4.8' width='4.2' height='14.4' rx='1.2'/>"},
        {"next", "<path class='f' d='M5 6.2v11.6a.7.7 0 0 0 1.1.6l8.8-5.8a.7.7 0 0 0 0-1.2L6.1 5.6a.7.7 0 0 0-1.1.6z'/><rect class='f' x='16.4' y='5.4' width='2.6' height='13.2' rx='1'/>"},
        {"prev", "<path class='f' d='M19 6.2v11.6a.7.7 0 0 1-1.1.6l-8.8-5.8a.7.7 0 0 1 0-1.2l8.8-5.8a.7.7 0 0 1 1.1.6z'/><rect class='f' x='5' y='5.4' width='2.6' height='13.2' rx='1'/>"},
        {"lock", "<rect class='f' x='5' y='10.5' width='14' height='10' rx='2.2'/><path class='s' d='M8 10.5v-3a4 4 0 0 1 8 0v3'/>"},
        {"unlock", "<rect class='f' x='5' y='10.5' width='14' height='10' rx='2.2'/><path class='s' d='M8 10.5v-3a4 4 0 0 1 7.6-1.7'/>"},
        {"speed", "<path class='s' d='M5.2 18.6a8.5 8.5 0 1 1 13.6 0'/><path class='s' d='M12 13.6l4-4.6'/><circle class='f' cx='12' cy='13.8' r='1.7'/>"},
        {"subs", "<rect class='s' x='3' y='5' width='18' height='14' rx='2.6'/><path class='s' d='M6.8 11.6h3M13 11.6h4.2M6.8 15.2h6.4M16.4 15.2h.8'/>"},
        {"aspect", "<rect class='s' x='3' y='5.5' width='18' height='13' rx='2.2'/><path class='s' d='M6.6 11.4V9h2.6M17.4 12.6V15h-2.6'/>"},
        {"rotate", "<path class='s' d='M19.4 12.8A7.6 7.6 0 1 1 15.6 5.3'/><path class='f' d='M14.6 2.2l4.6 2.7-4 3.6z'/><rect class='s' x='9.6' y='9.2' width='4.8' height='6' rx='1'/>"},
        {"pip", "<rect class='s' x='3' y='5' width='18' height='14' rx='2.6'/><rect class='f' x='11.6' y='11.4' width='6.6' height='4.8' rx='1'/>"},
        {"search", "<circle class='s' cx='10.6' cy='10.6' r='6.1'/><path class='s' d='M15.2 15.2L20 20'/>"},
        {"sort", "<path class='s' d='M4 7h16M9 12h11M14 17h6'/>"},
        {"folder", "<path class='f' d='M3 7.2A1.8 1.8 0 0 1 4.8 5.4h4.1a1.8 1.8 0 0 1 1.3.5l1.3 1.4h7.7A1.8 1.8 0 0 1 21 9.1v8.1a1.8 1.8 0 0 1-1.8 1.8H4.8A1.8 1.8 0 0 1 3 17.2z'/>"},
        {"close", "<path class='s' d='M6 6l12 12M18 6L6 18'/>"},
        {"back10", "<path class='s' d='M9.2 4.6a7.9 7.9 0 1 0 5 -.2'/><path class='f' d='M13.4 1.4L8.8 4.3l4.4 3.1z'/><text class='f' x='11.9' y='14.9' text-anchor='middle' font-family='IBM Plex Sans Arabic' font-weight='bold' font-size='7'>10</text>"},
        {"fwd10", "<path class='s' d='M14.8 4.6a7.9 7.9 0 1 1 -5 -.2'/><path class='f' d='M10.6 1.4l4.6 2.9-4.4 3.1z'/><text class='f' x='12.1' y='14.9' text-anchor='middle' font-family='IBM Plex Sans Arabic' font-weight='bold' font-size='7'>10</text>"},
        {"sun", "<circle class='f' cx='12' cy='12' r='3.9'/><path class='s' d='M12 3.2v1.6M12 19.2v1.6M3.2 12h1.6M19.2 12h1.6M5.8 5.8l1.1 1.1M17.1 17.1l1.1 1.1M5.8 18.2l1.1-1.1M17.1 6.9l1.1-1.1'/>"},
        {"night", "<path class='f' d='M19.6 14.6A8.1 8.1 0 0 1 9.4 4.4a8.1 8.1 0 1 0 10.2 10.2z'/>"},
        {"volume", "<path class='f' d='M3.4 9.6v4.8a.8.8 0 0 0 .8.8h2.9l4.1 3.9a.8.8 0 0 0 1.3-.6v-13a.8.8 0 0 0-1.3-.6L7.1 8.8H4.2a.8.8 0 0 0-.8.8z'/><path class='s' d='M15.4 9.2a4 4 0 0 1 0 5.6M17.9 6.6a7.6 7.6 0 0 1 0 10.8'/>"},
        {"volume1", "<path class='f' d='M3.4 9.6v4.8a.8.8 0 0 0 .8.8h2.9l4.1 3.9a.8.8 0 0 0 1.3-.6v-13a.8.8 0 0 0-1.3-.6L7.1 8.8H4.2a.8.8 0 0 0-.8.8z'/><path class='s' d='M15.4 9.2a4 4 0 0 1 0 5.6'/>"},
        {"mute", "<path class='f' d='M3.4 9.6v4.8a.8.8 0 0 0 .8.8h2.9l4.1 3.9a.8.8 0 0 0 1.3-.6v-13a.8.8 0 0 0-1.3-.6L7.1 8.8H4.2a.8.8 0 0 0-.8.8z'/><path class='s' d='M15.8 9.6l4.8 4.8M20.6 9.6l-4.8 4.8'/>"},
        {"check", "<path class='s' d='M5 12.6l4.6 4.4L19 7'/>"},
        {"more", "<circle class='f' cx='12' cy='5.4' r='1.8'/><circle class='f' cx='12' cy='12' r='1.8'/><circle class='f' cx='12' cy='18.6' r='1.8'/>"},
        {"replay", "<path class='s' d='M8 5.6a7.6 7.6 0 1 0 5.6-1'/><path class='f' d='M12.8 1.6L8.4 4.6l4.4 3z'/>"},
        {"video", "<rect class='f' x='2.6' y='6' width='13' height='12' rx='2.2'/><path class='f' d='M17 10.6l3.4-2.2a.7.7 0 0 1 1.1.6v6a.7.7 0 0 1-1.1.6L17 13.4z'/>"},
        {"repeat", "<path class='s' d='M5.4 11V9.4a3 3 0 0 1 3-3h9.4'/><path class='s' d='M18.6 13v1.6a3 3 0 0 1-3 3H6.2'/><path class='s' d='M15.4 3.6l2.8 2.8-2.8 2.8M8.6 14.8l-2.8 2.8 2.8 2.8'/>"},
        {"repeat1", "<path class='s' d='M5.4 11V9.4a3 3 0 0 1 3-3h9.4'/><path class='s' d='M18.6 13v1.6a3 3 0 0 1-3 3H6.2'/><path class='s' d='M15.4 3.6l2.8 2.8-2.8 2.8M8.6 14.8l-2.8 2.8 2.8 2.8'/><path class='s' d='M11 10.8l1.4-.9v4.4'/>"},
        {"shuffle", "<path class='s' d='M3.6 7h3.2c4.6 0 5.8 10 10.4 10h2.6M3.6 17h3.2c1.6 0 2.8-1.2 3.8-2.8M13.4 9.8C14.4 8.2 15.6 7 17.2 7h2.6'/><path class='s' d='M17.4 4.4L20 7l-2.6 2.6M17.4 14.4L20 17l-2.6 2.6'/>"},
        {"list", "<path class='s' d='M20 6.5H8M20 11.5H8M20 16.5h-7'/><path class='f' d='M10 14.2v6.4l-5.6-3.2z'/>"},
        {"queue", "<path class='s' d='M4 6.5h12M4 11.5h12M4 16.5h7'/><path class='f' d='M14.4 14.2v6.6l5.8-3.3z'/>"},
        {"add", "<path class='s' d='M12 5v14M5 12h14'/>"},
        {"minus", "<path class='s' d='M5 12h14'/>"},
        {"tune", "<path class='s' d='M4 7h3.6M12.2 7H20M4 12h8.4M17 12h3M4 17h1.4M10 17h10'/><circle class='s' cx='9.9' cy='7' r='2.2'/><circle class='s' cx='14.7' cy='12' r='2.2'/><circle class='s' cx='7.7' cy='17' r='2.2'/>"},
        {"info", "<circle class='s' cx='12' cy='12' r='8.8'/><path class='s' d='M12 11.2v5'/><circle class='f' cx='12' cy='7.8' r='1.3'/>"},
        {"up", "<path class='s' d='M6 15l6-6 6 6'/>"},
        {"down", "<path class='s' d='M6 9l6 6 6-6'/>"},
        {"chevron", "<path class='s' d='M14.5 6l-6 6 6 6'/>"},
        {"trash", "<path class='s' d='M4.6 6.6h14.8M9.6 6.6V4.2h4.8v2.4M6.6 6.6l.9 12.6a1.4 1.4 0 0 0 1.4 1.3h6.2a1.4 1.4 0 0 0 1.4-1.3l.9-12.6M10.2 10.6v6M13.8 10.6v6'/>"},
        {"edit", "<path class='s' d='M4.6 19.4l.9-4L16.3 4.6a1.6 1.6 0 0 1 2.3 0l.8.8a1.6 1.6 0 0 1 0 2.3L8.6 18.5z'/><path class='s' d='M14.4 6.6l3 3'/>"},
        {"headphones", "<path class='s' d='M4.6 14.4V12a7.4 7.4 0 0 1 14.8 0v2.4'/><rect class='f' x='3.4' y='13' width='5' height='7.4' rx='1.8'/><rect class='f' x='15.6' y='13' width='5' height='7.4' rx='1.8'/>"},
        {"save", "<path class='s' d='M12 3.8v10.6M7.6 10.4l4.4 4.4 4.4-4.4M4.6 16v2.6a1.4 1.4 0 0 0 1.4 1.4h12a1.4 1.4 0 0 0 1.4-1.4V16'/>"},
        {"full", "<path class='s' d='M4.4 9V5.8a1.4 1.4 0 0 1 1.4-1.4H9M15 4.4h3.2a1.4 1.4 0 0 1 1.4 1.4V9M19.6 15v3.2a1.4 1.4 0 0 1-1.4 1.4H15M9 19.6H5.8a1.4 1.4 0 0 1-1.4-1.4V15'/>"},
        {"unfull", "<path class='s' d='M9 4.4v3.2A1.4 1.4 0 0 1 7.6 9H4.4M19.6 9h-3.2A1.4 1.4 0 0 1 15 7.6V4.4M15 19.6v-3.2a1.4 1.4 0 0 1 1.4-1.4h3.2M4.4 15h3.2A1.4 1.4 0 0 1 9 16.4v3.2'/>"},
        {"camera", "<path class='s' d='M8.4 7l1.2-2.2h4.8L15.6 7h3.2A1.8 1.8 0 0 1 20.600 8.800v8.400A1.800 1.800 0 0 1 18.800 19H5.200a1.800 1.800 0 0 1-1.800-1.800V8.800A1.800 1.800 0 0 1 5.200 7z'/><circle class='s' cx='12' cy='12.8' r='3.3'/>"},
        {"clock", "<circle class='s' cx='12' cy='12' r='8.6'/><path class='s' d='M12 7v5.200l3.400 2'/>"},
        {"grid", "<rect class='f' x='4' y='4.400' width='7' height='7' rx='1.700'/><rect class='f' x='13' y='4.400' width='7' height='7' rx='1.700'/><rect class='f' x='4' y='13.400' width='7' height='6.600' rx='1.700'/><rect class='f' x='13' y='13.400' width='7' height='6.600' rx='1.700'/>"},
        {"language", "<circle class='s' cx='12' cy='12' r='8.6'/><path class='s' d='M3.400 12h17.200M12 3.400c5 5 5 12.200 0 17.200M12 3.400c-5 5-5 12.200 0 17.200'/>"},
        {"keyboard", "<rect class='s' x='2.800' y='6' width='18.400' height='12' rx='2.200'/><path class='s' d='M6.600 10h.1M10.200 10h.1M13.800 10h.1M17.400 10h.1M8 14.400h8'/>"},
        {"pin", "<path class='s' d='M8.600 4.400h6.800M9.600 4.400v5.200L7 13h10l-2.600-3.400V4.400M12 13v6.600'/>"},
        {"loop", "<path class='s' d='M8.600 7.400H7a4.600 4.600 0 0 0 0 9.200h1.600M15.400 7.400H17a4.600 4.600 0 0 1 0 9.200h-1.600'/><path class='s' d='M9.600 12h4.800'/>"},
        {"music", "<path class='s' d='M9 17.400V6l10-2v11.400'/><circle class='f' cx='6.600' cy='17.400' r='2.600'/><circle class='f' cx='16.600' cy='15.400' r='2.600'/>"},
        {"show", "<path class='s' d='M2.800 12S6.200 5.800 12 5.800 21.200 12 21.200 12 17.800 18.200 12 18.200 2.800 12 2.800 12z'/><circle class='f' cx='12' cy='12' r='2.700'/>"},
        {"hide", "<path class='s' d='M9.400 6.200A9 9 0 0 1 12 5.800c5.800 0 9.200 6.200 9.200 6.200a16 16 0 0 1-2.500 3.200M6 7.600A15.600 15.600 0 0 0 2.800 12S6.200 18.200 12 18.200a9 9 0 0 0 4.100-1M4 4l16 16'/>"},
        {"zoom", "<circle class='s' cx='10.600' cy='10.600' r='6.100'/><path class='s' d='M15.200 15.200L20 20M8.200 10.600H13M10.600 8.200V13'/>"},
        {"screen", "<rect class='s' x='3' y='4.600' width='18' height='12' rx='2'/><path class='s' d='M8.600 20h6.800M12 16.800V20'/>"},
        {"mark", "<path class='f' d='M7.6 3.8h8.8a1.4 1.4 0 0 1 1.4 1.4v14.200a.7.7 0 0 1-1.100.6L12 16.600 7.300 20a.7.7 0 0 1-1.100-.6V5.200a1.400 1.400 0 0 1 1.400-1.400z'/>"},
        {"cut", "<circle class='s' cx='6.400' cy='6.600' r='2.600'/><circle class='s' cx='6.400' cy='17.400' r='2.600'/><path class='s' d='M8.600 8.200L20 17.600M8.600 15.800L20 6.400'/>"},
        {"timer", "<circle class='s' cx='12' cy='13.400' r='7.400'/><path class='s' d='M12 9.400v4.200l2.600 1.600M9.600 2.800h4.800M12 2.800V6'/>"},
        {"voice", "<path class='f' d='M20.200 13.600a7 7 0 0 1-8.900-8.800 7.300 7.300 0 1 0 8.900 8.800z'/><path class='s' d='M15.400 5.400v3M18.200 3.800v6M21 5.400v3'/>"},
        {"series", "<rect class='s' x='3' y='8.400' width='18' height='11.600' rx='2.400'/><path class='s' d='M5.600 5.400h12.800M8 2.600h8'/><path class='f' d='M10.400 11.400v5.600l4.800-2.800z'/>"},
        {"edgea", "<path class='s' d='M7 4.600v14.800M7 4.600h4M7 19.400h4'/><path class='f' d='M12.400 8.200v7.600l6.200-3.800z'/>"},
        {"edgeb", "<path class='s' d='M17 4.600v14.800M17 4.600h-4M17 19.400h-4'/><path class='f' d='M11.600 8.200v7.600L5.400 12z'/>"},
        {"subs2", "<rect class='s' x='3' y='4' width='18' height='16' rx='2.600'/><path class='s' d='M7 8.200h10M7 15.800h10M9 12h6'/>"},
        {"move", "<path class='s' d='M20.400 18.500V9.400A1.800 1.800 0 0 0 18.600 7.600h-7.200L9.700 5.700a1.400 1.400 0 0 0-1-.4H5.400A1.800 1.800 0 0 0 3.600 7.100v11.400a1 1 0 0 0 1 1h14.800a1 1 0 0 0 1-1z'/><path class='s' d='M15.800 13.600H8.600M11.200 11l-2.700 2.600 2.700 2.600'/>"},
        {"copy", "<rect class='s' x='8.600' y='8.600' width='11.600' height='11.600' rx='2.400'/><path class='s' d='M5.600 15.400A1.800 1.800 0 0 1 3.800 13.600V5.600a1.800 1.800 0 0 1 1.800-1.800h8a1.800 1.800 0 0 1 1.800 1.800'/>"},
        {"select", "<rect class='s' x='3.800' y='3.800' width='16.400' height='16.400' rx='4.600'/><path class='s' d='M8 12.400l2.800 2.700L16 9.400'/>"},
        {"warn", "<path class='s' d='M12 4.200l8.800 15.200H3.200z'/><path class='s' d='M12 10v4.200'/><circle class='f' cx='12' cy='16.800' r='1.100'/>"},
    };
    return m;
}

QImage IconProvider::requestImage(const QString &id, QSize *size, const QSize &requested)
{
    QString name = id.section('/', 0, 0), color = id.section('/', 1, 1);
    QSize s = requested.isValid() && requested.width() > 0 ? requested : QSize(48, 48);
    if (!color.startsWith('#')) color.prepend('#');
    QString body = QString::fromUtf8(icons().value(name, ""));
    body.replace("class='s'", "fill='none' stroke='" + color + "' stroke-width='1.9' stroke-linecap='round' stroke-linejoin='round'");
    body.replace("class='f'", "fill='" + color + "'");
    QSvgRenderer r(QString("<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 24 24'>%1</svg>").arg(body).toUtf8());
    QImage i(s, QImage::Format_ARGB32_Premultiplied);
    i.fill(Qt::transparent);
    QPainter p(&i);
    r.render(&p);
    if (size) *size = s;
    return i;
}
