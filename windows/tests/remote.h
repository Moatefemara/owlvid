// للتجارب بس: نسخة التجربة بتسمع أوامر على الجهاز نفسه. النسخة اللي بتتسلّم مفيهاش الملف ده.
#pragma once
#include <QHostAddress>
#include <QJsonDocument>
#include <QJsonValue>
#include <QJSValue>
#include <QQmlEngine>
#include <QQmlExpression>
#include <QQuickWindow>
#include <QTcpServer>
#include <QTcpSocket>

inline void startRemote(QQuickWindow *w)
{
    auto *s = new QTcpServer(w);
    s->listen(QHostAddress::LocalHost, 17999);
    QObject::connect(s, &QTcpServer::newConnection, w, [s, w] {
        QTcpSocket *c = s->nextPendingConnection();
        QObject::connect(c, &QTcpSocket::readyRead, w, [c, w] {
            while (c->canReadLine()) {
                QString line = QString::fromUtf8(c->readLine()).trimmed();
                QVariant r;
                if (line.startsWith("shot ")) r = w->grabWindow().save(line.mid(5));
                else {
                    QQmlExpression e(qmlContext(w), w, line);
                    r = e.evaluate();
                    if (e.hasError()) r = "ERR " + e.error().toString();
                    if (r.userType() == qMetaTypeId<QJSValue>()) r = r.value<QJSValue>().toVariant();
                }
                c->write(QJsonDocument(QJsonArray{QJsonValue::fromVariant(r)}).toJson(QJsonDocument::Compact) + "\n");
                c->flush();
            }
        });
    });
}
