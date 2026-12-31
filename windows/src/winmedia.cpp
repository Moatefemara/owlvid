#include "winmedia.h"
#include "lang.h"
#ifdef Q_OS_WIN
#include "ui.h"
#include <QCoreApplication>
#include <QImage>
#include <QPointer>
#include <QVersionNumber>
#include <windows.h>
#include <inspectable.h>
#include <shobjidl.h>
#include <atomic>

// تعريفات واجهة الميديا في ويندوز، مكتوبة هنا لأنها مش موجودة في أدوات البناء.
// من غير namespace مجهول: وإلا المترجم يفتكر إن محدش بينفّذها فيبوّظ النداء عليها.
namespace owlrt {
typedef struct HSTRING__ *HStr;
struct Token { __int64 value; };

struct IButtonArgs : IInspectable { virtual HRESULT STDMETHODCALLTYPE get_Button(int *v) = 0; };
struct IVideoProps : IInspectable {
    virtual HRESULT STDMETHODCALLTYPE get_Title(HStr *) = 0;
    virtual HRESULT STDMETHODCALLTYPE put_Title(HStr) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_Subtitle(HStr *) = 0;
    virtual HRESULT STDMETHODCALLTYPE put_Subtitle(HStr) = 0;
};
struct IUpdater : IInspectable {
    virtual HRESULT STDMETHODCALLTYPE get_Type(int *) = 0;
    virtual HRESULT STDMETHODCALLTYPE put_Type(int) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_AppMediaId(HStr *) = 0;
    virtual HRESULT STDMETHODCALLTYPE put_AppMediaId(HStr) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_Thumbnail(IInspectable **) = 0;
    virtual HRESULT STDMETHODCALLTYPE put_Thumbnail(IInspectable *) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_MusicProperties(IInspectable **) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_VideoProperties(IVideoProps **) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_ImageProperties(IInspectable **) = 0;
    virtual HRESULT STDMETHODCALLTYPE CopyFromFileAsync(int, IInspectable *, IInspectable **) = 0;
    virtual HRESULT STDMETHODCALLTYPE ClearAll() = 0;
    virtual HRESULT STDMETHODCALLTYPE Update() = 0;
};
struct IControls : IInspectable {
    virtual HRESULT STDMETHODCALLTYPE get_PlaybackStatus(int *) = 0;
    virtual HRESULT STDMETHODCALLTYPE put_PlaybackStatus(int) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_DisplayUpdater(IUpdater **) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_SoundLevel(int *) = 0;
#define FLAG(N) virtual HRESULT STDMETHODCALLTYPE get_##N(unsigned char *) = 0; virtual HRESULT STDMETHODCALLTYPE put_##N(unsigned char) = 0;
    FLAG(IsEnabled) FLAG(IsPlayEnabled) FLAG(IsStopEnabled) FLAG(IsPauseEnabled) FLAG(IsRecordEnabled) FLAG(IsFastForwardEnabled)
    FLAG(IsRewindEnabled) FLAG(IsPreviousEnabled) FLAG(IsNextEnabled) FLAG(IsChannelUpEnabled) FLAG(IsChannelDownEnabled)
#undef FLAG
    virtual HRESULT STDMETHODCALLTYPE add_ButtonPressed(IUnknown *, Token *) = 0;
    virtual HRESULT STDMETHODCALLTYPE remove_ButtonPressed(Token) = 0;
    virtual HRESULT STDMETHODCALLTYPE add_PropertyChanged(IUnknown *, Token *) = 0;
    virtual HRESULT STDMETHODCALLTYPE remove_PropertyChanged(Token) = 0;
};
struct IInterop : IInspectable { virtual HRESULT STDMETHODCALLTYPE GetForWindow(HWND, REFIID, void **) = 0; };

const GUID kControls = {0x99FA3FF4, 0x1742, 0x42A6, {0x90, 0x2E, 0x08, 0x7D, 0x41, 0xF9, 0x65, 0xEC}};
const GUID kInterop = {0xDDB0472D, 0xC911, 0x4A1F, {0x86, 0xD9, 0xDC, 0x3D, 0x71, 0xA9, 0x5F, 0x5A}};
const GUID kHandler = {0x0557E996, 0x7B23, 0x5BAE, {0xAA, 0x81, 0xEA, 0x0D, 0x67, 0x11, 0x43, 0xA4}};
const GUID kAgile = {0x94EA2B94, 0xE9CC, 0x49E0, {0xC0, 0xFF, 0xEE, 0x64, 0xCA, 0x8F, 0x5B, 0x90}};
const GUID kTaskbar = {0xEA1AFB91, 0x9E28, 0x4B86, {0x90, 0xE9, 0x9E, 0x9F, 0x8A, 0x5E, 0xEF, 0xAF}};
const GUID kTaskbarClass = {0x56FDF344, 0xFD6D, 0x11D0, {0x95, 0x8A, 0x00, 0x60, 0x97, 0xC9, 0xA0, 0x90}};

// combase.dll مش موجودة في ويندوز القديم، فبنحمّلها وقت التشغيل
struct WinRt {
    HRESULT(WINAPI *create)(const wchar_t *, UINT32, HStr *) = nullptr;
    HRESULT(WINAPI *del)(HStr) = nullptr;
    HRESULT(WINAPI *factory)(HStr, REFIID, void **) = nullptr;
    WinRt()
    {
        HMODULE m = LoadLibraryExW(L"combase.dll", nullptr, LOAD_LIBRARY_SEARCH_SYSTEM32);
        if (!m) return;
        create = reinterpret_cast<decltype(create)>(reinterpret_cast<void *>(GetProcAddress(m, "WindowsCreateString")));
        del = reinterpret_cast<decltype(del)>(reinterpret_cast<void *>(GetProcAddress(m, "WindowsDeleteString")));
        factory = reinterpret_cast<decltype(factory)>(reinterpret_cast<void *>(GetProcAddress(m, "RoGetActivationFactory")));
    }
    bool ok() const { return create && del && factory; }
    HStr str(const QString &s) const
    {
        HStr h = nullptr;
        create(reinterpret_cast<const wchar_t *>(s.utf16()), UINT32(s.size()), &h);
        return h;
    }
};

class Handler : public IUnknown {
public:
    explicit Handler(WinMedia *o) : m_owner(o) {}
    HRESULT STDMETHODCALLTYPE QueryInterface(REFIID id, void **out) override
    {
        if (id == IID_IUnknown || id == kHandler || id == kAgile) { *out = this; AddRef(); return S_OK; }
        *out = nullptr;
        return E_NOINTERFACE;
    }
    ULONG STDMETHODCALLTYPE AddRef() override { return ++m_ref; }
    ULONG STDMETHODCALLTYPE Release() override { ULONG r = --m_ref; if (!r) delete this; return r; }
    virtual HRESULT STDMETHODCALLTYPE Invoke(IControls *, IButtonArgs *a)
    {
        int b = -1;
        if (!a || FAILED(a->get_Button(&b))) return S_OK;
        const char *n = b == 0 ? "play" : b == 1 ? "pause" : b == 2 ? "pause" : b == 6 ? "next" : b == 7 ? "prev" : nullptr;
        // الضغطة بتيجي من خيط تاني، فبنبعتها لخيط الواجهة
        if (n) QMetaObject::invokeMethod(QCoreApplication::instance(), [o = m_owner, n] { if (o) emit o->pressed(QString::fromLatin1(n)); }, Qt::QueuedConnection);
        return S_OK;
    }
    virtual ~Handler() = default;
private:
    std::atomic<ULONG> m_ref{1};
    QPointer<WinMedia> m_owner;
};
}
using namespace owlrt;

struct WinMedia::Private {
    HWND hwnd = nullptr;
    UINT created = 0;
    ITaskbarList3 *bar = nullptr;
    bool buttons = false;
    HICON play = nullptr, pause = nullptr, next = nullptr, prev = nullptr;
    IControls *controls = nullptr;
    Handler *handler = nullptr;
    Token token{};
    bool tried = false;
    WinRt rt;
    QString title;
    bool active = false, playing = false, hasPrev = false, hasNext = false;
};

static HICON icon(const char *name)
{
    IconProvider p;
    // شريط المهام ممكن يكون فاتح أو غامق حسب إعدادات ويندوز
    DWORD light = 0, size = sizeof light;
    RegGetValueW(HKEY_CURRENT_USER, L"Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize", L"SystemUsesLightTheme", RRF_RT_REG_DWORD, nullptr, &light, &size);
    int s = GetSystemMetrics(SM_CXSMICON);
    return p.requestImage(QString::fromLatin1(name) + (light ? "/2A2C30" : "/ECEDEF"), nullptr, QSize(s, s)).toHICON();
}

WinMedia::WinMedia(HWND h, QObject *parent) : QObject(parent), d(new Private)
{
    d->hwnd = h;
    d->created = RegisterWindowMessageW(L"TaskbarButtonCreated");
    ChangeWindowMessageFilterEx(h, d->created, MSGFLT_ALLOW, nullptr);
    d->play = icon("play");
    d->pause = icon("pause");
    d->next = icon("next");
    d->prev = icon("prev");
    QCoreApplication::instance()->installNativeEventFilter(this);
}

WinMedia::~WinMedia()
{
    QCoreApplication::instance()->removeNativeEventFilter(this);
    if (d->controls) {
        d->controls->remove_ButtonPressed(d->token);
        d->controls->put_IsEnabled(0);
        d->controls->Release();
    }
    if (d->handler) d->handler->Release();
    if (d->bar) d->bar->Release();
    for (HICON i : {d->play, d->pause, d->next, d->prev}) if (i) DestroyIcon(i);
    delete d;
}

bool WinMedia::nativeEventFilter(const QByteArray &, void *message, qintptr *result)
{
    MSG *m = static_cast<MSG *>(message);
    if (m->message == d->created && m->hwnd == d->hwnd) {
        if (!d->bar && SUCCEEDED(CoCreateInstance(kTaskbarClass, nullptr, CLSCTX_INPROC_SERVER, kTaskbar, reinterpret_cast<void **>(&d->bar))) && FAILED(d->bar->HrInit())) {
            d->bar->Release();
            d->bar = nullptr;
        }
        d->buttons = false;
        taskbar(true);
    } else if (m->message == WM_COMMAND && HIWORD(m->wParam) == THBN_CLICKED && m->hwnd == d->hwnd) {
        static const char *a[] = {"prev", "toggle", "next"};
        int id = LOWORD(m->wParam) - 100;
        if (id >= 0 && id < 3) emit pressed(QString::fromLatin1(a[id]));
        // خلصت هنا، وإلا نفس الرسالة بتعدّي علينا مرتين والضغطة تلغي نفسها
        if (result) *result = 0;
        return true;
    }
    return false;
}

void WinMedia::taskbar(bool create)
{
    if (!d->bar || (!create && !d->buttons)) return;
    THUMBBUTTON b[3] = {};
    const HICON ic[] = {d->prev, d->playing ? d->pause : d->play, d->next};
    const bool on[] = {d->active && d->hasPrev, d->active, d->active && d->hasNext};
    const std::wstring tip[] = {Ar("السابق").toStdWString(), (d->playing ? Ar("إيقاف مؤقت") : Ar("تشغيل")).toStdWString(), Ar("التالي").toStdWString()};
    for (int i = 0; i < 3; i++) {
        b[i].dwMask = THUMBBUTTONMASK(THB_ICON | THB_TOOLTIP | THB_FLAGS);
        b[i].iId = UINT(100 + i);
        b[i].hIcon = ic[i];
        wcscpy_s(b[i].szTip, 40, tip[i].c_str());
        b[i].dwFlags = on[i] ? THBF_ENABLED : THBF_DISABLED;
    }
    if (create) d->buttons = SUCCEEDED(d->bar->ThumbBarAddButtons(d->hwnd, 3, b));
    else d->bar->ThumbBarUpdateButtons(d->hwnd, 3, b);
}

void WinMedia::relabel() { taskbar(false); }

bool WinMedia::hasControls() const { return d->controls && d->active; }

void WinMedia::startControls()
{
    d->tried = true;
    if (!d->rt.ok()) return;
    HStr n = d->rt.str("Windows.Media.SystemMediaTransportControls");
    IInterop *f = nullptr;
    HRESULT r = d->rt.factory(n, kInterop, reinterpret_cast<void **>(&f));
    d->rt.del(n);
    if (FAILED(r) || !f) return;
    r = f->GetForWindow(d->hwnd, kControls, reinterpret_cast<void **>(&d->controls));
    f->Release();
    if (FAILED(r) || !d->controls) { d->controls = nullptr; return; }
    d->controls->put_IsPlayEnabled(1);
    d->controls->put_IsPauseEnabled(1);
    d->handler = new Handler(this);
    d->controls->add_ButtonPressed(d->handler, &d->token);
}

void WinMedia::update(const QString &title, bool active, bool playing, bool hasPrev, bool hasNext)
{
    bool newTitle = title != d->title || active != d->active;
    d->title = title;
    d->active = active;
    d->playing = playing;
    d->hasPrev = hasPrev;
    d->hasNext = hasNext;
    taskbar(false);
    if (active && !d->tried) startControls();
    if (!d->controls) return;
    d->controls->put_IsEnabled(active);
    d->controls->put_IsNextEnabled(hasNext);
    d->controls->put_IsPreviousEnabled(hasPrev);
    d->controls->put_PlaybackStatus(!active ? 0 : playing ? 3 : 4);
    if (!newTitle) return;
    IUpdater *u = nullptr;
    if (FAILED(d->controls->get_DisplayUpdater(&u)) || !u) return;
    if (active) {
        u->put_Type(2);
        IVideoProps *v = nullptr;
        if (SUCCEEDED(u->get_VideoProperties(&v)) && v) {
            HStr t = d->rt.str(title), s = d->rt.str("OWLVID");
            v->put_Title(t);
            v->put_Subtitle(s);
            d->rt.del(t);
            d->rt.del(s);
            v->Release();
        }
    } else {
        u->ClearAll();
    }
    u->Update();
    u->Release();
}
#endif
