// لغة البرنامج: عربي (الأصل) وإنجليزي. الكلام مكتوب عربي في مكانه، والترجمة في res/en.json.
#pragma once
#include <QObject>
#include <QString>

QString Ar(const char *s);    // الجملة باللغة المختارة
QString Ar(const QString &s);

class Lang : public QObject {
    Q_OBJECT
    Q_PROPERTY(bool ar READ ar NOTIFY changed)
public:
    static void load(); // قبل أي حاجة تتكتب
    static bool ar();
    Q_INVOKABLE void set(bool arabic);
    Q_INVOKABLE QString en(const QString &s) const;

signals:
    void changed();
};
