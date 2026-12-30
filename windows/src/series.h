// بيعرف حلقات المسلسل الواحد من أساميها. نفس قواعد نسخة أندرويد.
#pragma once
#include <QString>

struct Episode {
    bool ok = false;
    QString title;
    int season = 1, number = 0;
    QString label() const { return (season > 1 ? QStringLiteral("الموسم %1، ").arg(season) : QString()) + QStringLiteral("الحلقة %1").arg(number); }
};

Episode parseEpisode(const QString &baseName);
