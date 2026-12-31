#include "system.h"
#include "lang.h"
#include "library.h"
#include "winmedia.h"
#include <QAction>
#include <QApplication>
#include <QClipboard>
#include <QDateTime>
#include <QDesktopServices>
#include <QDir>
#include <QFile>
#include <QFileDialog>
#include <QFileInfo>
#include <QKeyEvent>
#include <QLocalServer>
#include <QLocalSocket>
#include <QMenu>
#include <QQuickItem>
#include <QQuickWindow>
#include <QSettings>
#include <QStandardPaths>
#include <QSystemTrayIcon>
#include <QThread>
#include <QUrl>
#ifdef Q_OS_WIN
#include <windows.h>
#include <dwmapi.h>
#include <shellapi.h>
#include <shlobj.h>
#endif

static QString serverName()
{
    return "OWLVID-" + QString::fromLatin1(QDir::home().absolutePath().toUtf8().toHex()).right(40);
}

System::System(QObject *parent) : QObject(parent) {}

System::~System()
{
    delete m_media;
    delete m_tray;
    delete m_menu;
}

QString System::version() const { return QCoreApplication::applicationVersion(); }

bool System::windows() const
{
#ifdef Q_OS_WIN
    return true;
#else
    return false;
#endif
}

// ---------- نسخة واحدة شغّالة ----------

bool System::sendToRunning(const QStringList &files)
{
    QLocalSocket s;
    s.connectToServer(serverName());
    if (!s.waitForConnected(400)) return false;
#ifdef Q_OS_WIN
    AllowSetForegroundWindow(ASFW_ANY);
#endif
    s.write(files.join('\n').toUtf8() + '\0');
    s.waitForBytesWritten(1000);
    s.waitForDisconnected(1500);
    return true;
}

void System::listen()
{
    m_server = new QLocalServer(this);
    m_server->setSocketOptions(QLocalServer::UserAccessOption);
    if (!m_server->listen(serverName())) {
        QLocalServer::removeServer(serverName());
        m_server->listen(serverName());
    }
    connect(m_server, &QLocalServer::newConnection, this, [this] {
        while (QLocalSocket *c = m_server->nextPendingConnection()) {
            connect(c, &QLocalSocket::disconnected, c, &QObject::deleteLater);
            auto buf = std::make_shared<QByteArray>();
            auto read = [this, c, buf] {
                buf->append(c->readAll());
                if (!buf->endsWith('\0')) return;
                buf->chop(1);
                receive(*buf);
                c->disconnectFromServer();
            };
            connect(c, &QLocalSocket::readyRead, this, read);
            if (c->bytesAvailable()) read();
        }
    });
}

void System::receive(const QByteArray &data)
{
    if (data == "--quit") { emit mediaButton("quit"); return; }
    QStringList files;
    for (const QString &f : QString::fromUtf8(data).split('\n', Qt::SkipEmptyParts)) files << QFileInfo(f).absoluteFilePath();
    // لو اتفتح كذا ملف مع بعض من ويندوز، كل واحد بييجي لوحده، فبنجمّعهم في قايمة واحدة
    qint64 now = QDateTime::currentMSecsSinceEpoch();
    bool append = now - m_lastOpen < 1500;
    if (!files.isEmpty()) {
        m_lastOpen = now;
        emit opened(files, append);
    }
    emit raise();
}

// ---------- الشباك ----------

void System::attach(QQuickWindow *w)
{
    m_window = w;
    w->installEventFilter(this);
#ifdef Q_OS_WIN
    HWND h = reinterpret_cast<HWND>(w->winId());
    BOOL dark = TRUE;
    if (FAILED(DwmSetWindowAttribute(h, 20, &dark, sizeof dark))) DwmSetWindowAttribute(h, 19, &dark, sizeof dark);
    COLORREF bar = RGB(0x0E, 0x0F, 0x10), text = RGB(0xF2, 0xF3, 0xF4);
    DwmSetWindowAttribute(h, 35, &bar, sizeof bar);
    DwmSetWindowAttribute(h, 36, &text, sizeof text);
    m_media = new WinMedia(h, this);
    connect(m_media, &WinMedia::pressed, this, &System::mediaButton);
#endif
}

struct Bind { int key; int mods; const char *action; double value; };
static const Bind kBinds[] = {
    {Qt::Key_Space, 0, "toggle", 0}, {Qt::Key_K, 0, "toggle", 0}, {Qt::Key_MediaPlay, 0, "toggle", 0}, {Qt::Key_MediaTogglePlayPause, 0, "toggle", 0}, {Qt::Key_MediaPause, 0, "toggle", 0},
    {Qt::Key_Right, 0, "seek", 5}, {Qt::Key_Left, 0, "seek", -5}, {Qt::Key_L, 0, "seek", 10}, {Qt::Key_J, 0, "seek", -10},
    {Qt::Key_Right, Qt::ControlModifier, "seek", 60}, {Qt::Key_Left, Qt::ControlModifier, "seek", -60},
    {Qt::Key_Right, Qt::ShiftModifier, "seek", 1}, {Qt::Key_Left, Qt::ShiftModifier, "seek", -1},
    {Qt::Key_Up, 0, "volume", 5}, {Qt::Key_Down, 0, "volume", -5}, {Qt::Key_M, 0, "mute", 0},
    {Qt::Key_F, 0, "full", 0}, {Qt::Key_F11, 0, "full", 0}, {Qt::Key_Return, 0, "full", 0}, {Qt::Key_Enter, 0, "full", 0}, {Qt::Key_Return, Qt::AltModifier, "full", 0},
    {Qt::Key_Escape, 0, "escape", 0}, {Qt::Key_Backspace, 0, "back", 0}, {Qt::Key_Back, 0, "back", 0},
    {Qt::Key_N, 0, "next", 0}, {Qt::Key_PageDown, 0, "next", 0}, {Qt::Key_MediaNext, 0, "next", 0}, {Qt::Key_P, 0, "prev", 0}, {Qt::Key_PageUp, 0, "prev", 0}, {Qt::Key_MediaPrevious, 0, "prev", 0},
    {Qt::Key_BracketRight, 0, "speed", 1}, {Qt::Key_BracketLeft, 0, "speed", -1}, {Qt::Key_Equal, 0, "speed", 0},
    {Qt::Key_Period, 0, "step", 1}, {Qt::Key_Comma, 0, "step", -1}, {Qt::Key_Home, 0, "percent", 0}, {Qt::Key_End, 0, "percent", 99.5},
    {Qt::Key_S, 0, "shot", 0}, {Qt::Key_V, 0, "subs", 0}, {Qt::Key_H, 0, "subdelay", 0.1}, {Qt::Key_G, 0, "subdelay", -0.1}, {Qt::Key_C, 0, "nextsub", 0}, {Qt::Key_U, 0, "nextaudio", 0},
    {Qt::Key_I, 0, "mini", 0}, {Qt::Key_T, 0, "ontop", 0}, {Qt::Key_A, 0, "aspect", 0}, {Qt::Key_R, 0, "repeat", 0}, {Qt::Key_B, 0, "loop", 0},
    {Qt::Key_D, 0, "night", 0}, {Qt::Key_Z, 0, "mark", 0}, {Qt::Key_X, 0, "clip", 0}, {Qt::Key_Y, 0, "nightsound", 0}, {Qt::Key_W, 0, "sleep", 0}, {Qt::Key_Q, 0, "queue", 0}, {Qt::Key_E, 0, "tune", 0}, {Qt::Key_L, Qt::ControlModifier, "lock", 0},
    {Qt::Key_Plus, Qt::ControlModifier, "zoom", 1.15}, {Qt::Key_Equal, Qt::ControlModifier, "zoom", 1.15}, {Qt::Key_Minus, Qt::ControlModifier, "zoom", 1 / 1.15}, {Qt::Key_0, Qt::ControlModifier, "zoom", 0},
    {Qt::Key_O, Qt::ControlModifier, "open", 0}, {Qt::Key_F, Qt::ControlModifier, "search", 0}, {Qt::Key_F1, 0, "help", 0}, {Qt::Key_F5, 0, "rescan", 0},
    {Qt::Key_F2, 0, "rename", 0}, {Qt::Key_Delete, 0, "delete", 0}, {Qt::Key_A, Qt::ControlModifier, "pickall", 0},
};

// المفتاح نفسه مش الحرف، عشان الاختصارات تشتغل والكيبورد على العربي.
static int realKey(QKeyEvent *k)
{
#ifdef Q_OS_WIN
    quint32 vk = k->nativeVirtualKey();
    if ((vk >= 'A' && vk <= 'Z') || (vk >= '0' && vk <= '9')) return int(vk);
    if (vk >= VK_NUMPAD0 && vk <= VK_NUMPAD9) return Qt::Key_0 + int(vk - VK_NUMPAD0);
    switch (vk) {
    case VK_OEM_4: return Qt::Key_BracketLeft;
    case VK_OEM_6: return Qt::Key_BracketRight;
    case VK_OEM_COMMA: return Qt::Key_Comma;
    case VK_OEM_PERIOD: return Qt::Key_Period;
    case VK_OEM_PLUS: return Qt::Key_Equal;
    case VK_OEM_MINUS: return Qt::Key_Minus;
    case VK_ADD: return Qt::Key_Plus;
    case VK_SUBTRACT: return Qt::Key_Minus;
    }
#endif
    return k->key();
}

bool System::eventFilter(QObject *o, QEvent *e)
{
    if (o != m_window || (e->type() != QEvent::KeyPress && e->type() != QEvent::KeyRelease)) return QObject::eventFilter(o, e);
    auto *k = static_cast<QKeyEvent *>(e);
    int key = realKey(k);
    int mods = int(k->modifiers() & (Qt::ControlModifier | Qt::ShiftModifier | Qt::AltModifier));
    QQuickItem *f = m_window->activeFocusItem();
    bool typing = f && (f->inherits("QQuickTextInput") || f->inherits("QQuickTextEdit"));
    if (typing && key != Qt::Key_Escape && !(mods & Qt::ControlModifier && (key == Qt::Key_O || key == Qt::Key_F))) return false;
#ifdef Q_OS_WIN
    // زراير الميديا اللي على الكيبورد ويندوز بيبعتها لينا بنفسه، ولو خدناها هنا كمان الضغطة هتتحسب مرتين
    if (m_media && m_media->hasControls() && (key == Qt::Key_MediaPlay || key == Qt::Key_MediaPause || key == Qt::Key_MediaTogglePlayPause || key == Qt::Key_MediaNext || key == Qt::Key_MediaPrevious)) return false;
#endif
    for (const Bind &b : kBinds)
        if (b.key == key && b.mods == mods) {
            if (e->type() == QEvent::KeyPress) emit this->key(QString::fromLatin1(b.action), b.value, k->isAutoRepeat());
            return true;
        }
    if (!mods && key >= Qt::Key_0 && key <= Qt::Key_9) {
        if (e->type() == QEvent::KeyPress) emit this->key("percent", (key - Qt::Key_0) * 10, k->isAutoRepeat());
        return true;
    }
    return false;
}

// ---------- الملفات ----------

static QString patterns(const QStringList &ext)
{
    QStringList l;
    for (const QString &e : ext) l << "*." + e;
    return l.join(' ');
}

QStringList System::pickFiles()
{
    static QString last = QStandardPaths::writableLocation(QStandardPaths::MoviesLocation);
    QStringList f = QFileDialog::getOpenFileNames(nullptr, Ar("افتح فيديو"), last,
        Ar("فيديو وصوت (%1 %2);;كل الملفات (*)").arg(patterns(Library::videoExtensions()), patterns(Library::audioExtensions())));
    if (!f.isEmpty()) last = QFileInfo(f[0]).absolutePath();
    return f;
}

QString System::pickFolder()
{
    return QFileDialog::getExistingDirectory(nullptr, Ar("اختار فولدر فيه فيديوهات"), QStandardPaths::writableLocation(QStandardPaths::MoviesLocation));
}

QString System::pickSubtitle(const QString &beside)
{
    return QFileDialog::getOpenFileName(nullptr, Ar("اختار ملف الترجمة"), beside.isEmpty() ? QString() : QFileInfo(beside).absolutePath(),
        Ar("ترجمة (*.srt *.vtt *.ass *.ssa *.sub *.smi *.sup);;كل الملفات (*)"));
}

void System::reveal(const QString &path)
{
#ifdef Q_OS_WIN
    QString p = QDir::toNativeSeparators(path);
    if (PIDLIST_ABSOLUTE id = ILCreateFromPathW(reinterpret_cast<PCWSTR>(p.utf16()))) {
        SHOpenFolderAndSelectItems(id, 0, nullptr, 0);
        ILFree(id);
        return;
    }
#endif
    QFileInfo i(path);
    QDesktopServices::openUrl(QUrl::fromLocalFile(i.isDir() ? path : i.absolutePath()));
}

bool System::trash(const QString &path)
{
    // المشغّل أو الصورة المصغّرة ممكن يكونوا لسه سايبين الملف حالًا
    for (int i = 0; i < 8; i++) {
        if (QFile::moveToTrash(path)) return true;
        if (!QFileInfo::exists(path)) return false;
        QThread::msleep(120);
    }
    return false;
}

bool System::erase(const QString &path) { return QFile::remove(path); }

QString System::pickTarget(const QString &start)
{
    return QFileDialog::getExistingDirectory(nullptr, Ar("اختار المكان"), start.isEmpty() ? QStandardPaths::writableLocation(QStandardPaths::MoviesLocation) : start);
}

void System::openLicenses() { QDesktopServices::openUrl(QUrl::fromLocalFile(QCoreApplication::applicationDirPath() + "/licenses")); }

QStringList System::localFiles(const QList<QUrl> &urls) const
{
    QStringList l;
    for (const QUrl &u : urls) if (u.isLocalFile()) l << QFileInfo(u.toLocalFile()).absoluteFilePath();
    return l;
}

void System::copy(const QString &text) { QGuiApplication::clipboard()->setText(text); }

// ---------- ويندوز ----------

void System::registerTypes(bool on)
{
#ifdef Q_OS_WIN
    QString exe = QDir::toNativeSeparators(QCoreApplication::applicationFilePath());
    QString cmd = "\"" + exe + "\" \"%1\"";
    QSettings c("HKEY_CURRENT_USER\\Software\\Classes", QSettings::NativeFormat);
    QSettings reg("HKEY_CURRENT_USER\\Software\\RegisteredApplications", QSettings::NativeFormat);
    QStringList exts = Library::videoExtensions();
    if (on) {
        for (const QString &id : {QStringLiteral("OWLVID.Video"), QStringLiteral("Applications/OWLVID.exe")}) {
            c.setValue(id + "/shell/open/command/Default", cmd);
            c.setValue(id + "/shell/open/MultiSelectModel", "Player");
            c.setValue(id + "/shell/open/FriendlyAppName", "OWLVID");
            c.setValue(id + "/DefaultIcon/Default", "\"" + exe + "\",0");
        }
        c.setValue("OWLVID.Video/Default", Ar("فيديو"));
        QSettings cap("HKEY_CURRENT_USER\\Software\\OWLVID\\Capabilities", QSettings::NativeFormat);
        cap.setValue("ApplicationName", "OWLVID");
        cap.setValue("ApplicationDescription", Ar("مشغّل فيديو بهوية البومة"));
        cap.setValue("ApplicationIcon", "\"" + exe + "\",0");
        for (const QString &e : exts) {
            c.setValue("Applications/OWLVID.exe/SupportedTypes/." + e, "");
            if (e != "ts") {
                c.setValue("." + e + "/OpenWithProgids/OWLVID.Video", "");
                cap.setValue("FileAssociations/." + e, "OWLVID.Video");
            }
        }
        reg.setValue("OWLVID", "Software\\OWLVID\\Capabilities");
    } else {
        c.remove("OWLVID.Video");
        c.remove("Applications/OWLVID.exe");
        for (const QString &e : exts) c.remove("." + e + "/OpenWithProgids/OWLVID.Video");
        QSettings("HKEY_CURRENT_USER\\Software\\OWLVID", QSettings::NativeFormat).remove("Capabilities");
        reg.remove("OWLVID");
    }
    c.sync();
    reg.sync();
    SHChangeNotify(SHCNE_ASSOCCHANGED, SHCNF_IDLIST, nullptr, nullptr);
#else
    Q_UNUSED(on)
#endif
}

void System::openDefaultApps()
{
    registerTypes(true);
#ifdef Q_OS_WIN
    ShellExecuteW(nullptr, L"open", L"ms-settings:defaultapps?registeredAppUser=OWLVID", nullptr, nullptr, SW_SHOWNORMAL);
#endif
}

void System::setAwake(int mode)
{
#ifdef Q_OS_WIN
    SetThreadExecutionState(ES_CONTINUOUS | (mode ? ES_SYSTEM_REQUIRED : 0) | (mode > 1 ? ES_DISPLAY_REQUIRED : 0));
#else
    Q_UNUSED(mode)
#endif
}

// ---------- جنب الساعة ----------

bool System::trayVisible() const { return m_tray && m_tray->isVisible(); }

void System::setTray(bool on)
{
    if (on && !m_tray) {
        m_menu = new QMenu;
        m_menu->setLayoutDirection(Lang::ar() ? Qt::RightToLeft : Qt::LeftToRight);
        m_trayTitle = m_menu->addAction(QString());
        m_trayTitle->setEnabled(false);
        m_menu->addSeparator();
        m_trayPlay = m_menu->addAction(Ar("إيقاف مؤقت"));
        m_trayNext = m_menu->addAction(Ar("التالي"));
        m_trayPrev = m_menu->addAction(Ar("السابق"));
        m_menu->addSeparator();
        QAction *show = m_menu->addAction(Ar("افتح البرنامج"));
        QAction *quit = m_menu->addAction(Ar("اقفل البرنامج"));
        connect(m_trayPlay, &QAction::triggered, this, [this] { emit mediaButton("toggle"); });
        connect(m_trayNext, &QAction::triggered, this, [this] { emit mediaButton("next"); });
        connect(m_trayPrev, &QAction::triggered, this, [this] { emit mediaButton("prev"); });
        connect(show, &QAction::triggered, this, &System::raise);
        connect(quit, &QAction::triggered, this, [this] { emit mediaButton("quit"); });
        m_tray = new QSystemTrayIcon(QApplication::windowIcon());
        m_tray->setContextMenu(m_menu);
        m_tray->setToolTip("OWLVID");
        connect(m_tray, &QSystemTrayIcon::activated, this, [this](QSystemTrayIcon::ActivationReason r) {
            if (r == QSystemTrayIcon::Trigger || r == QSystemTrayIcon::DoubleClick) emit raise();
        });
    }
    if (m_tray) m_tray->setVisible(on);
    emit trayChanged();
}

void System::relabel()
{
    registerTypes(true);
    if (m_media) m_media->relabel();
    if (!m_tray) return;
    // القايمة بتتعمل من جديد أول ما نحتاجها
    const bool on = m_tray->isVisible();
    delete m_tray;
    delete m_menu;
    m_tray = nullptr;
    m_menu = nullptr;
    if (on) setTray(true);
}

void System::media(const QString &title, bool active, bool playing, bool hasPrev, bool hasNext)
{
    if (m_tray) {
        m_trayTitle->setText(title.left(60));
        m_tray->setToolTip(title.isEmpty() ? QStringLiteral("OWLVID") : title.left(100));
        m_trayPlay->setText(playing ? Ar("إيقاف مؤقت") : Ar("تشغيل"));
        m_trayNext->setEnabled(hasNext);
        m_trayPrev->setEnabled(hasPrev);
    }
    if (m_media) m_media->update(title, active, playing, hasPrev, hasNext);
}
