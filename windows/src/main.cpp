#include "files.h"
#include "lang.h"
#include "library.h"
#include "player.h"
#include "store.h"
#include "system.h"
#include "ui.h"
#include <QFileInfo>
#include <QUrl>
#include <QApplication>
#include <QFontDatabase>
#include <QIcon>
#include <QLocale>
#include <QQmlApplicationEngine>
#include <QQmlContext>
#include <QQuickStyle>
#include <QQuickWindow>
#ifdef OWLVID_TESTS
#include "../tests/remote.h"
#endif
#ifdef Q_OS_WIN
#include <windows.h>
#include <GL/gl.h>

// بعض الأجهزة، وخصوصًا اللي من غير تعريف كارت شاشة، معندهاش OpenGL حديث. ساعتها بنرسم بالمعالج بدل ما البرنامج ميفتحش.
static bool goodOpenGL()
{
    HMODULE gl = LoadLibraryW(L"opengl32.dll");
    if (!gl) return false;
    auto create = reinterpret_cast<HGLRC(WINAPI *)(HDC)>(reinterpret_cast<void *>(GetProcAddress(gl, "wglCreateContext")));
    auto current = reinterpret_cast<BOOL(WINAPI *)(HDC, HGLRC)>(reinterpret_cast<void *>(GetProcAddress(gl, "wglMakeCurrent")));
    auto remove = reinterpret_cast<BOOL(WINAPI *)(HGLRC)>(reinterpret_cast<void *>(GetProcAddress(gl, "wglDeleteContext")));
    auto get = reinterpret_cast<const GLubyte *(APIENTRY *)(GLenum)>(reinterpret_cast<void *>(GetProcAddress(gl, "glGetString")));
    bool ok = false;
    HWND w = CreateWindowW(L"STATIC", L"", WS_POPUP, 0, 0, 8, 8, nullptr, nullptr, nullptr, nullptr);
    HDC dc = GetDC(w);
    PIXELFORMATDESCRIPTOR p{};
    p.nSize = sizeof p;
    p.nVersion = 1;
    p.dwFlags = PFD_DRAW_TO_WINDOW | PFD_SUPPORT_OPENGL | PFD_DOUBLEBUFFER;
    p.cColorBits = 24;
    int f = ChoosePixelFormat(dc, &p);
    if (create && current && remove && get && f && SetPixelFormat(dc, f, &p))
        if (HGLRC c = create(dc)) {
            if (current(dc, c)) {
                const char *v = reinterpret_cast<const char *>(get(GL_VERSION));
                ok = v && atof(v) >= 3.0;
                current(nullptr, nullptr);
            }
            remove(c);
        }
    ReleaseDC(w, dc);
    DestroyWindow(w);
    return ok;
}
#endif

int main(int argc, char **argv)
{
    QCoreApplication::setApplicationName("OWLVID");
    QCoreApplication::setApplicationVersion(OWLVID_VERSION);
#ifdef Q_OS_WIN
    if (!qEnvironmentVariableIsSet("QT_OPENGL")) qputenv("QT_OPENGL", goodOpenGL() ? "desktop" : "software");
#endif
    QGuiApplication::setHighDpiScaleFactorRoundingPolicy(Qt::HighDpiScaleFactorRoundingPolicy::PassThrough);
    QQuickWindow::setGraphicsApi(QSGRendererInterface::OpenGL);
    QApplication app(argc, argv);
    app.setQuitOnLastWindowClosed(false);
    Lang::load();
    app.setLayoutDirection(Lang::ar() ? Qt::RightToLeft : Qt::LeftToRight);
    QLocale::setDefault(QLocale::c());

    QStringList files;
    for (const QString &a : app.arguments().mid(1)) {
        if (a == "--register") { System::registerTypes(true); return 0; }
        if (a == "--unregister") { System::registerTypes(false); return 0; }
        if (a == "--quit") { System::sendToRunning({"--quit"}); return 0; }
        files << (a.startsWith("file:") ? QUrl(a).toLocalFile() : QFileInfo(a).absoluteFilePath());
    }
    if (System::sendToRunning(files)) return 0;

    for (const char *w : {"Regular", "Medium", "SemiBold", "Bold"})
        QFontDatabase::addApplicationFont(QCoreApplication::applicationDirPath() + "/fonts/IBMPlexSansArabic-" + w + ".ttf");
    QFont font("IBM Plex Sans Arabic");
    font.setPixelSize(14);
    app.setFont(font);
    QIcon icon;
    for (int px : {16, 20, 24, 32, 40, 48, 64, 256}) icon.addFile(QStringLiteral(":/icon/%1.png").arg(px), QSize(px, px));
    app.setWindowIcon(icon);
    QQuickStyle::setStyle("Basic");

    int code = 0;
    {
        Store store;
        Lang lang;
        System system;
        system.listen();
        Library library(&store);
        Extractor extractor;
        Cutter cutter;
        Player player(&store);
        {
            Preview preview;
            Mover mover;
            QObject::connect(&mover, &Mover::moved, &player, [&](const QString &from, const QString &to, bool reopen) {
                preview.clear(); // عشان ميفضلش ماسك الملف القديم
                player.follow(from, to, reopen);
                store.follow(from, to);
                library.follow(from, to);
            });
            qmlRegisterType<Eye>("Owlvid", 1, 0, "Eye");
            qmlRegisterType<VideoItem>("Owlvid", 1, 0, "VideoItem");
            QQmlApplicationEngine engine;
            engine.addImageProvider("icon", new IconProvider);
            engine.addImageProvider("thumb", new ThumbProvider(&library));
            engine.addImageProvider("preview", new PreviewProvider(&preview));
            QQmlContext *c = engine.rootContext();
            c->setContextProperty("lang", &lang);
            QObject::connect(&lang, &Lang::changed, &app, [&] {
                store.set("lang", Lang::ar() ? "ar" : "en");
                app.setLayoutDirection(Lang::ar() ? Qt::RightToLeft : Qt::LeftToRight);
                library.relabel();
                player.relabel();
                system.relabel();
            });
            c->setContextProperty("store", &store);
            c->setContextProperty("sys", &system);
            c->setContextProperty("library", &library);
            c->setContextProperty("player", &player);
            c->setContextProperty("preview", &preview);
            c->setContextProperty("extractor", &extractor);
            c->setContextProperty("cutter", &cutter);
            c->setContextProperty("mover", &mover);
            engine.load(QUrl("qrc:/qml/Main.qml"));
            if (engine.rootObjects().isEmpty()) return 1;
            auto *w = qobject_cast<QQuickWindow *>(engine.rootObjects().constFirst());
            w->setPersistentGraphics(true);
            w->setPersistentSceneGraph(true);
            system.attach(w);
            QMetaObject::invokeMethod(w, "start", Q_ARG(QVariant, files));
#ifdef OWLVID_TESTS
            startRemote(w);
#endif
            library.rescan();
            code = app.exec();
            // الشباك الأول، عشان الرسم يقفل قبل المحرّك
            delete w;
        }
        player.shutdown();
        store.flush();
    }
    return code;
}
