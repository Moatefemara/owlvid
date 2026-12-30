#include "series.h"
#include <QList>
#include <QRegularExpression>

static QString latinDigits(QString s)
{
    for (QChar &c : s) {
        ushort u = c.unicode();
        if (u >= 0x0660 && u <= 0x0669) c = QChar('0' + u - 0x0660);
        else if (u >= 0x06F0 && u <= 0x06F9) c = QChar('0' + u - 0x06F0);
    }
    return s;
}

static Episode make(QString title, int season, int number)
{
    static const QRegularExpression dots("[._]+"), tail("[\\s\\-\\[(]+$");
    Episode e;
    e.ok = true;
    e.title = title.replace(dots, " ").replace(tail, "").simplified();
    e.season = season;
    e.number = number;
    return e;
}

Episode parseEpisode(const QString &base)
{
    const auto f = QRegularExpression::CaseInsensitiveOption | QRegularExpression::UseUnicodePropertiesOption;
    static const QList<QRegularExpression> forms = {
        QRegularExpression("^(.*?)[\\s._\\-\\[(]*\\bs(\\d{1,2})[\\s._\\-]*e(?:p)?[\\s._\\-]*(\\d{1,4})(?!\\d)", f),
        QRegularExpression("^(.*?)[\\s._\\-\\[(]*\\bseason[\\s._\\-]*(\\d{1,2})[\\s._\\-]*(?:episode|ep|e)[\\s._\\-]*(\\d{1,4})(?!\\d)", f),
        QRegularExpression("^(.*?)[\\s._\\-\\[(]*(?<!\\d)(\\d{1,2})x(\\d{2,3})(?!\\d)", f),
        QRegularExpression(QStringLiteral("^(.*?)[\\s._\\-\\[(]*(?:ال)?(?:موسم|جزء)[\\s._\\-]*(\\d{1,2})[\\s._\\-]*(?:ال)?حلق[ةه][\\s._\\-]*(\\d{1,4})"), f)};
    static const QList<QRegularExpression> plain = {
        QRegularExpression(QStringLiteral("^(.*?)[\\s._\\-\\[(]*(?:ال)?حلق[ةه][\\s._\\-]*(?:رقم[\\s._\\-]*)?(\\d{1,4})(?!\\d)"), f),
        QRegularExpression("^(.*?)[\\s._\\-\\[(]*\\b(?:episode|ep|e|part|pt|lesson|lecture|chapter)[\\s._\\-]*(\\d{1,4})(?!\\d)", f),
        QRegularExpression(QStringLiteral("^(.*?)[\\s._\\-\\[(]*(?:ال)?(?:جزء|درس|محاضر[ةه])[\\s._\\-]*(\\d{1,4})(?!\\d)"), f),
        QRegularExpression("^(.*?\\p{L}.*?)[\\s._]+-[\\s._]+(\\d{1,3})(?!\\d)", f),
        QRegularExpression("^(.*?\\p{L}.*?)[\\s._\\-#]+(\\d{1,3})(?:[\\s._]*(?:\\[|\\().*)?$", f)};
    static const QRegularExpression group("^\\s*\\[[^\\]]*\\]\\s*"), four("\\d{4,}"),
        camera(QStringLiteral("(vid|img|video|screen|record|whatsapp|snap|dsc|mov|clip|فيديو|تسجيل)[\\s._-]*[\\d\\s._-]*$"), f);
    QString n = latinDigits(base).replace(group, "");
    for (const auto &r : forms)
        if (auto m = r.match(n); m.hasMatch()) return make(m.captured(1), m.captured(2).toInt(), m.captured(3).toInt());
    for (int i = 0; i < plain.size(); i++) {
        auto m = plain[i].match(n);
        if (!m.hasMatch()) continue;
        // صور الكاميرا وتسجيل الشاشة أساميها أرقام، ودي مش حلقات
        if (i >= 3 && (camera.match(m.captured(1)).hasMatch() || four.match(m.captured(1)).hasMatch())) return {};
        return make(m.captured(1), 1, m.captured(2).toInt());
    }
    return {};
}
