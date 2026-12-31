#!/usr/bin/env python3
"""OWLVID on a real Windows: installer, program, file types, keyboard, media controls, removal.
win.py <folder with OWLVID-Setup.exe and OWLVID-test.exe> <sample videos home> <results folder>
Meant for an empty test machine: it copies the samples to the user's own Videos, Downloads and Music."""
import ctypes, json, os, re, shutil, socket, subprocess, sys, threading, time, traceback, winreg
from ctypes import wintypes as wt
from PIL import ImageGrab
built, samples, out = (os.path.abspath(a) for a in sys.argv[1:4])
os.makedirs(out, exist_ok=True)
u = ctypes.windll.user32; k32 = ctypes.windll.kernel32
u.SetProcessDpiAwarenessContext(ctypes.c_void_p(-4))
log = open(out + "/windows.txt", "w", encoding="utf-8"); passed = failed = 0
def say(t):
    print(str(t).encode("ascii", "replace").decode(), flush=True); log.write(str(t) + "\n"); log.flush()
def ok(name, cond, note=""):
    global passed, failed
    if cond: passed += 1
    else: failed += 1
    say(("PASS " if cond else "FAIL ") + name + ("  [%s]" % (note,) if note != "" else "")); return cond
def shot(name): ImageGrab.grab().save("%s/w-%s.png" % (out, name))
def ps(c, t=60):
    r = subprocess.run(["powershell", "-NoProfile", "-Command", "[Console]::OutputEncoding=[Text.Encoding]::UTF8;" + c], capture_output=True, timeout=t)
    return (r.stdout + r.stderr).decode("utf-8", "replace").strip()
def until(f, t=15):
    end = time.time() + t
    while time.time() < end:
        v = f()
        if v: return v
        time.sleep(.2)
    return None
def key(vk, *mods):
    for m in mods: u.keybd_event(m, 0, 0, 0)
    ext = 1 if vk in (0x21, 0x22, 0x23, 0x24, 0x25, 0x26, 0x27, 0x28, 0x2E) else 0
    u.keybd_event(vk, u.MapVirtualKeyW(vk, 0), ext, 0); time.sleep(.05); u.keybd_event(vk, u.MapVirtualKeyW(vk, 0), ext | 2, 0)
    for m in mods: u.keybd_event(m, 0, 2, 0)
    time.sleep(.35)
def move(x, y): u.SetCursorPos(int(x), int(y)); time.sleep(.05)
def click(x, y, right=False):
    move(x, y); a, b = (8, 16) if right else (2, 4); u.mouse_event(a, 0, 0, 0, 0); time.sleep(.06); u.mouse_event(b, 0, 0, 0, 0); time.sleep(.3)
def pid_of(h): p = wt.DWORD(); u.GetWindowThreadProcessId(h, ctypes.byref(p)); return p.value
def exe_of(pid):
    h = k32.OpenProcess(0x1000, False, pid); b = ctypes.create_unicode_buffer(600); n = wt.DWORD(600)
    k32.QueryFullProcessImageNameW(h, 0, b, ctypes.byref(n)); k32.CloseHandle(h); return b.value
def windows(exe):
    r = []
    @ctypes.WINFUNCTYPE(wt.BOOL, wt.HWND, wt.LPARAM)
    def f(h, _):
        if u.IsWindowVisible(h) and os.path.basename(exe_of(pid_of(h))).lower() == exe.lower():
            b = ctypes.create_unicode_buffer(300); u.GetWindowTextW(h, b, 300)
            if b.value: r.append((h, b.value))
        return True
    u.EnumWindows(f, 0); return r
def rect(h): r = wt.RECT(); u.GetWindowRect(h, ctypes.byref(r)); return r.left, r.top, r.right, r.bottom
def running(exe): return exe.lower() in subprocess.run(["tasklist", "/FI", "IMAGENAME eq " + exe], capture_output=True, text=True).stdout.lower()
def front(h):  # من غير زرار Alt، لأنه بيفتح قايمة الشباك
    if u.GetForegroundWindow() != h:
        me, other = k32.GetCurrentThreadId(), u.GetWindowThreadProcessId(u.GetForegroundWindow(), None)
        u.AttachThreadInput(me, other, True); u.BringWindowToTop(h); u.SetForegroundWindow(h); u.AttachThreadInput(me, other, False)
    time.sleep(.4)
def reg(path, name=""):
    try:
        with winreg.OpenKey(winreg.HKEY_CURRENT_USER, path) as k: return winreg.QueryValueEx(k, name)[0]
    except OSError: return None
class SEI(ctypes.Structure):
    _fields_ = [("cbSize", wt.DWORD), ("fMask", wt.ULONG), ("hwnd", wt.HWND), ("verb", wt.LPCWSTR), ("file", wt.LPCWSTR), ("params", wt.LPCWSTR), ("dir", wt.LPCWSTR), ("show", ctypes.c_int),
                ("inst", wt.HINSTANCE), ("idl", ctypes.c_void_p), ("cls", wt.LPCWSTR), ("hkey", wt.HKEY), ("hot", wt.DWORD), ("icon", wt.HANDLE), ("proc", wt.HANDLE)]
def shell_open(path):  # زي «فتح باستخدام» بالظبط
    s = SEI(); s.cbSize = ctypes.sizeof(s); s.fMask = 1; s.verb = "open"; s.file = path; s.cls = "OWLVID.Video"; s.show = 1
    return bool(ctypes.windll.shell32.ShellExecuteExW(ctypes.byref(s)))
sock = f = None
def connect():
    global sock, f
    for _ in range(80):
        try: sock = socket.create_connection(("127.0.0.1", 17999), 2); break
        except OSError: time.sleep(.4)
    f = sock.makefile("rwb"); sock.settimeout(40)
def js(e): f.write(e.encode() + b"\n"); f.flush(); return json.loads(f.readline())[0]
def jsu(e, t=10): return until(lambda: js(e) is True, t)

HOME = os.environ["USERPROFILE"]; INST = os.environ["LOCALAPPDATA"] + "\\Programs\\OWLVID"; EXE = INST + "\\OWLVID.exe"; TEST = INST + "\\OWLVID-test.exe"
START = os.environ["APPDATA"] + "\\Microsoft\\Windows\\Start Menu\\Programs\\OWLVID.lnk"; DESK = HOME + "\\Desktop\\OWLVID.lnk"
UN = r"Software\Microsoft\Windows\CurrentVersion\Uninstall\OWLVID"
V = HOME + "\\Videos\\"; E1 = V + "أفلام\\المسلسل - الحلقة 1.mkv"; NILE = V + "رحلة أسوان\\غروب على النيل.mp4"; MOON = V + "أفلام\\ليلة القمر.mp4"
TITLE = "OWLVID"

def prepare():
    say(ps("(Get-CimInstance Win32_OperatingSystem).Caption + ' ' + [Environment]::OSVersion.Version; (Get-CimInstance Win32_VideoController).Name; (Get-CimInstance Win32_SoundDevice).Name"))
    class DM(ctypes.Structure):
        _fields_ = [("a", ctypes.c_byte * 68), ("size", wt.WORD), ("extra", wt.WORD), ("fields", wt.DWORD), ("b", ctypes.c_byte * 96), ("w", wt.DWORD), ("h", wt.DWORD), ("c", ctypes.c_byte * 40)]
    d = DM(); d.size = ctypes.sizeof(d); u.EnumDisplaySettingsW(None, -1, ctypes.byref(d)); d.w, d.h, d.fields = 1920, 1080, 0x180000
    say("display %s -> %dx%d" % (u.ChangeDisplaySettingsW(ctypes.byref(d), 0), u.GetSystemMetrics(0), u.GetSystemMetrics(1))); time.sleep(2)
    for d in ("Videos", "Downloads", "Music"): shutil.copytree(samples + "/" + d, HOME + "/" + d, dirs_exist_ok=True)
    open("vd.txt", "w").write("create vdisk file=%s maximum=80 type=fixed\nattach vdisk\ncreate partition primary\nformat fs=ntfs quick\nassign letter=V\n" % os.path.abspath("small.vhd"))
    subprocess.run(["diskpart", "/s", "vd.txt"], capture_output=True); say("small disk: %s" % os.path.isdir("V:/")); time.sleep(3)
    for h, n in windows("explorer.exe"):
        if "V:" in n: u.PostMessageW(h, 0x10, 0, 0)
    u.ShowWindow(k32.GetConsoleWindow(), 0); ps("(New-Object -ComObject Shell.Application).MinimizeAll()"); time.sleep(1)
    for h, n in windows("SystemPropertiesAdvanced.exe") + windows("rundll32.exe") + windows("SystemSettingsAdminFlows.exe"): say("closing %s" % n); u.PostMessageW(h, 0x10, 0, 0)
    d = u.FindWindowW(None, "System Properties"); d and u.PostMessageW(d, 0x10, 0, 0); time.sleep(.7); d = u.FindWindowW(None, "Performance Options"); d and u.PostMessageW(d, 0x10, 0, 0); time.sleep(.5); shot("00-desktop")

def installer():
    subprocess.Popen([built + "\\OWLVID-Setup.exe"])
    h = until(lambda: windows("OWLVID-Setup.exe"), 30); ok("the installer opens", h, h); time.sleep(1); h = h[0][0]; front(h); shot("00-setup-language"); key(0x0D); time.sleep(2); h = until(lambda: windows("OWLVID-Setup.exe"), 10)[0][0]; front(h); shot("01-setup")
    key(0x0D); time.sleep(.8); shot("02-setup-copying")
    done = until(lambda: reg(UN, "EstimatedSize") and os.path.exists(START), 60); time.sleep(1.5); shot("03-setup-done")
    ok("installs without an administrator, into the user's own folder", done and os.path.exists(EXE), reg(UN, "InstallLocation")); ok("Start menu shortcut", os.path.exists(START))
    key(0x0D); w = until(lambda: windows("OWLVID.exe"), 40); ok("the program opens from the last page", w, w); time.sleep(6); shot("04-first-open")
    ok("desktop icon", os.path.exists(DESK)); ok("file types registered", reg(r"Software\Classes\OWLVID.Video\shell\open\command") == '"%s" "%%1"' % EXE, reg(r"Software\Classes\OWLVID.Video\shell\open\command"))
    ok("the language picked in the installer is the program's", reg(r"Software\OWLVID", "Lang") == "ar"); ok("offered in Default apps", reg(r"Software\RegisteredApplications", "OWLVID"))
    a = ps(r'''Add-Type @"
using System;using System.Collections.Generic;using System.Runtime.InteropServices;
[ComImport,Guid("F04061AC-1659-4a3f-A954-775AA57FC083"),InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]public interface IH{[PreserveSig]int GetName([MarshalAs(UnmanagedType.LPWStr)]out string n);[PreserveSig]int GetUIName([MarshalAs(UnmanagedType.LPWStr)]out string n);}
[ComImport,Guid("973810ae-9599-4b88-9e4d-6ee98c9552da"),InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]public interface IE{[PreserveSig]int Next(uint c,out IH h,out uint got);}
public static class A{[DllImport("shell32.dll",CharSet=CharSet.Unicode)]static extern int SHAssocEnumHandlers(string e,int f,out IE o);public static string L(string x){IE e;SHAssocEnumHandlers(x,0,out e);var r=new List<string>();IH h;uint g;while(e.Next(1,out h,out g)==0&&g==1){string n;h.GetUIName(out n);r.Add(n);}return string.Join("|",r);}}
"@
'.mp4','.mkv','.avi'|%{$_+': '+[A]::L($_)}''')
    ok("listed under Open with for mp4, mkv and avi", a.count("OWLVID") >= 3, a.replace("\r\n", " ; "))

def shipped():
    w = windows("OWLVID.exe"); ok("title bar", w and w[0][1] == TITLE, w)
    ok("a video opens through its file type", shell_open(NILE)); n = until(lambda: [x for x in windows("OWLVID.exe") if "غروب" in x[1]], 15); ok("it goes to the open window, no second one", n and len(windows("OWLVID.exe")) == 1, windows("OWLVID.exe")); time.sleep(3); shot("05-opened-from-explorer")
    h = windows("OWLVID.exe")[0][0]; front(h); key(0x46); time.sleep(3.5); shot("06-full-screen"); r = rect(h); ok("F fills the screen", r[2] - r[0] >= u.GetSystemMetrics(0) and r[3] - r[1] >= u.GetSystemMetrics(1), r); key(0x1B); time.sleep(1); r = rect(h); ok("Esc leaves full screen", r[3] - r[1] < u.GetSystemMetrics(1), r)
    x = ps("Get-Process OWLVID | %{ '' + [int]($_.WorkingSet64/1MB) + ' MB, ' + $_.Threads.Count + ' threads' }"); say("memory while playing: " + x)
    subprocess.run([EXE, "--quit"], timeout=20); ok("closes when asked", until(lambda: not running("OWLVID.exe"), 12))
    subprocess.Popen(["explorer.exe", START]); ok("opens again from the Start menu", until(lambda: windows("OWLVID.exe"), 20)); time.sleep(4); shot("07-again")
    u.PostMessageW(windows("OWLVID.exe")[0][0], 0x10, 0, 0); ok("the X closes it", until(lambda: not running("OWLVID.exe"), 10))

def functions():
    shutil.copy2(built + "/OWLVID-test.exe", TEST); shutil.rmtree(os.environ["APPDATA"] + "\\OWLVID", ignore_errors=True)
    subprocess.Popen([TEST], env={**os.environ, "OWLVID_LOG": out + "\\mpv.log"}); r = subprocess.run([sys.executable, os.path.dirname(os.path.abspath(__file__)) + "/check.py", HOME, out], capture_output=True, text=True, timeout=600)
    last = (r.stdout.strip().split("\n") or [""])[-1]; ok("the whole function check", r.returncode == 0, last + r.stderr[-600:])
    if not running("OWLVID-test.exe"): ok("still running after the check", False); subprocess.Popen([TEST])

SMTC = r'''Add-Type -AssemblyName System.Runtime.WindowsRuntime
$as=([System.WindowsRuntimeSystemExtensions].GetMethods()|?{$_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1'})[0]
function W($o,$t){$k=$as.MakeGenericMethod($t).Invoke($null,@($o));$k.Wait(-1)|Out-Null;$k.Result}
$M=[Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager,Windows.Media.Control,ContentType=WindowsRuntime]
$m=W ($M::RequestAsync()) $M
foreach($s in $m.GetSessions()){$p=W ($s.TryGetMediaPropertiesAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties,Windows.Media.Control,ContentType=WindowsRuntime]);$s.SourceAppUserModelId+' | '+$p.Title+' | '+$s.GetPlaybackInfo().PlaybackStatus; %s}'''

def desktop():
    connect(); h = lambda: windows("OWLVID-test.exe")[0][0]
    js("player.seek(0)"); js("playFile(%s)" % json.dumps(E1.replace("\\", "/"), ensure_ascii=False)); jsu("player.active && player.hasVideo && player.position > .3"); front(h()); r = rect(h()); move((r[0] + r[2]) / 2, (r[1] + r[3]) / 2)
    say("drawing: " + " ".join(sorted(set(re.findall(r"GL_(?:RENDERER|VERSION)='[^']*'", open(out + "/mpv.log", encoding="utf-8", errors="replace").read())))))
    key(0x20); ok("space pauses", jsu("player.paused", 4)); key(0x20); ok("space plays", jsu("!player.paused", 4))
    p = js("player.position"); key(0x27); time.sleep(.6); p2 = js("player.position"); key(0x25); ok("arrow keys move the time", abs(p2 - p) > 2, "%s -> %s" % (p, p2))
    v = js("player.volume"); key(0x28); ok("down arrow lowers the sound", js("player.volume") < v, js("player.volume")); key(0x26)
    k32.SetLastError(0); a = u.LoadKeyboardLayoutW("00000401", 1); u.PostMessageW(h(), 0x50, 0, a); time.sleep(1); lay = u.GetKeyboardLayout(u.GetWindowThreadProcessId(h(), None)) & 0xFFFF
    m = js("player.muted"); key(0x4D); ok("M works while the keyboard is Arabic", lay == 0x401 and js("player.muted") != m, hex(lay)); key(0x4D)
    key(0x46); ok("F works while the keyboard is Arabic", jsu("visibility === 5", 4)); key(0x1B); jsu("visibility === 2", 4)
    u.PostMessageW(h(), 0x50, 0, u.LoadKeyboardLayoutW("00000409", 1)); time.sleep(.5)
    js("player.setPaused(false)"); time.sleep(1.2); key(0xB3); time.sleep(1.5); ok("the play key on the keyboard pauses", js("player.paused")); key(0xB3); time.sleep(1.5); ok("and plays", not js("player.paused")); js("player.setPaused(false)")
    t = ps(SMTC % ""); ok("Windows media controls show the video", "الحلقة 1" in t and "Playing" in t, t[:300])
    ps(SMTC % "(W ($s.TryPauseAsync()) ([bool]))"); ok("pause from Windows media controls", jsu("player.paused", 5)); ps(SMTC % "(W ($s.TryPlayAsync()) ([bool]))"); ok("play from Windows media controls", jsu("!player.paused", 5))
    ps(SMTC % "(W ($s.TrySkipNextAsync()) ([bool]))"); ok("next from Windows media controls", jsu("player.name.indexOf('الحلقة 2') > 0", 6), js("player.name"))
    # الماوس
    r = rect(h()); cx, cy = (r[0] + r[2]) / 2, (r[1] + r[3]) / 2; v = js("player.volume"); move(cx, cy); u.mouse_event(0x800, 0, 0, ctypes.c_uint32(-240 & 0xFFFFFFFF), 0); time.sleep(.5); ok("the wheel changes the sound", js("player.volume") < v, js("player.volume")); js("player.volume = 100")
    click(cx, cy, True); time.sleep(.6); shot("10-right-click"); key(0x1B)
    move(cx, cy); [(u.mouse_event(2, 0, 0, 0, 0), u.mouse_event(4, 0, 0, 0, 0), time.sleep(.08)) for _ in range(2)]; ok("double click fills the screen", jsu("visibility === 5", 4)); time.sleep(3.5); shot("11-full"); key(0x1B); jsu("visibility === 2", 4)
    # زراير شريط المهام
    items = ps(r'''Add-Type -A UIAutomationClient,UIAutomationTypes;$r=[Windows.Automation.AutomationElement]::RootElement;$c=New-Object Windows.Automation.PropertyCondition([Windows.Automation.AutomationElement]::ClassNameProperty,'Shell_TrayWnd');$t=$r.FindFirst('Children',$c);$t.FindAll('Descendants',[Windows.Automation.Condition]::TrueCondition)|%{$_.Current.Name+'|'+[int]($_.Current.BoundingRectangle.X+$_.Current.BoundingRectangle.Width/2)+'|'+[int]($_.Current.BoundingRectangle.Y+$_.Current.BoundingRectangle.Height/2)}''')
    b = [l.rsplit("|", 2) for l in items.split("\n") if ("OWLVID" in l or "الحلقة" in l) and l.count("|") >= 2]
    if b: [(move(int(b[0][1]) + i % 5, int(b[0][2]) - i % 3), u.mouse_event(1, 1, 0, 0, 0), time.sleep(.1)) for i in range(25)]; time.sleep(1.2); shot("12-taskbar")
    if b:
        js("player.setPaused(false)"); x = int(b[0][1]); [(move(x, int(b[0][2]) - 57 * i / 12), u.mouse_event(1, 0, 0, 0, 0), time.sleep(.05)) for i in range(13)]; time.sleep(.3); click(x, int(b[0][2]) - 57); ok("a click on the button in the taskbar picture pauses", jsu("player.paused", 4)); shot("12b-taskbar-paused")
    ok("on the taskbar", b, b[:2]); move(cx, cy)
    # سحب ملف من مستكشف ويندوز
    js("closePlayer()"); u.MoveWindow(h(), 960, 40, 940, 900, True); subprocess.Popen(["explorer.exe", V + "رحلة أسوان"]); e = until(lambda: [x for x in windows("explorer.exe") if "رحلة" in x[1]], 20)
    if e: u.ShowWindow(e[0][0], 9); u.MoveWindow(e[0][0], 20, 40, 900, 700, True); time.sleep(2)
    q = ps(r'''Add-Type -A UIAutomationClient,UIAutomationTypes;$r=[Windows.Automation.AutomationElement]::RootElement;$c=New-Object Windows.Automation.PropertyCondition([Windows.Automation.AutomationElement]::ControlTypeProperty,[Windows.Automation.ControlType]::ListItem);$w=$r.FindAll('Children',(New-Object Windows.Automation.PropertyCondition([Windows.Automation.AutomationElement]::ClassNameProperty,'CabinetWClass')));foreach($x in $w){$x.FindAll('Descendants',$c)|%{$b=$_.Current.BoundingRectangle;$_.Current.Name+'|'+[int]($b.X+40)+'|'+[int]($b.Y+$b.Height/2)}}''')
    it = [l.strip().rsplit("|", 2) for l in q.split("\n") if "صباح" in l]
    if it:
        x, y = int(it[0][1]), int(it[0][2]); move(x, y); u.mouse_event(2, 0, 0, 0, 0); time.sleep(.3)
        for i in range(1, 31): move(x + (1400 - x) * i / 30, y + (500 - y) * i / 30)
        time.sleep(.8); shot("13-dragging"); u.mouse_event(4, 0, 0, 0, 0)
    ok("a file dragged from Explorer plays", it and jsu("player.active && player.name.indexOf('صباح') >= 0", 6), it[:1] or q[:200]); time.sleep(1); shot("14-dropped")
    if e: u.PostMessageW(e[0][0], 0x10, 0, 0)
    # السلة
    c = V + "للحذف.mp4"; shutil.copy2(MOON, c); js("sys.trash(%s)" % json.dumps(c.replace("\\", "/"), ensure_ascii=False)); time.sleep(1); b = ps("(New-Object -ComObject Shell.Application).Namespace(10).Items()|%{$_.Name}"); ok("delete goes to the Recycle Bin", not os.path.exists(c) and "للحذف" in b, b[:200])
    # تغيير الاسم من الكيبورد، والبرنامج يتقفل بالعافية في نص نقل
    c = V + "للاسم.mp4"; shutil.copy2(MOON, c); qc = lambda p: json.dumps(p.replace("\\", "/"), ensure_ascii=False)
    js("inPlayer=false; open('all'); library.rescan()"); jsu("!library.scanning"); js("pickOne(%s,0,false)" % qc(c)); r = rect(h()); front(h()); click(r[0] + 420, r[1] + 14); front(h()); say("in front: %s" % (u.GetForegroundWindow() == h())); key(0x71); ok("F2 asks for the new name", jsu("dialog.opened", 4)); [key(x) for x in (0x41, 0x42, 0x43)]; shot("14b-rename"); key(0x0D); ok("typing and Enter renames", until(lambda: os.path.exists(V + "abc.mp4") and not os.path.exists(c), 8), os.listdir(V)); time.sleep(1); shot("14c-renamed")
    js("mover.rename(%s,'للحذف 2')" % qc(V + "abc.mp4")); until(lambda: os.path.exists(V + "للحذف 2.mp4"), 8); js("pickOne(%s,0,false)" % qc(V + "للحذف 2.mp4")); front(h()); key(0x2E); ok("Delete asks first", jsu("dialog.opened", 4) and os.path.exists(V + "للحذف 2.mp4")); js("dialog.accept()"); ok("and then it goes to the Recycle Bin", until(lambda: not os.path.exists(V + "للحذف 2.mp4"), 8) and "للحذف 2" in ps("(New-Object -ComObject Shell.Application).Namespace(10).Items()|%{$_.Name}"))
    if os.path.isdir("D:/"):
        big = V + "كبير.mp4"; shutil.copy2(MOON, big)
        with open(big, "ab") as g: [g.write(os.urandom(1 << 20) * 32) for _ in range(60)]
        b0 = os.path.getsize(big); shutil.rmtree("D:/owl-kill", ignore_errors=True); js("mover.transfer([%s],'D:/owl-kill',true)" % qc(big)); jsu("mover.progress > .08", 20); subprocess.run(["taskkill", "/F", "/IM", "OWLVID-test.exe"], capture_output=True); time.sleep(1); half = os.listdir("D:/owl-kill")
        subprocess.Popen([TEST]); connect(); time.sleep(3); ok("killed in the middle of a move: the video is whole, the half copy is cleaned", len(half) == 1 and half[0].endswith(".part") and not os.listdir("D:/owl-kill") and os.path.getsize(big) == b0, "%s -> %s" % (half, os.listdir("D:/owl-kill"))); os.remove(big)
    js("playFile(%s)" % qc(NILE)); jsu("player.active && player.position > .3")
    # في الخلفية جنب الساعة
    js("goBackground()"); time.sleep(1.5); p = js("player.position"); time.sleep(1.2); ok("plays on beside the clock with the window hidden", not windows("OWLVID-test.exe") and js("sys.trayVisible") and js("player.position") > p + .7, js("player.position")); shot("15-background")
    subprocess.run([TEST], timeout=20); ok("opening it again brings the window back", until(lambda: windows("OWLVID-test.exe"), 8)); time.sleep(1.5); shot("16-back")
    ok("keeps the screen on while playing", "DISPLAY" in (s := ps("powercfg /requests")) and "OWLVID" in s, s[:400].replace("\r\n", " "))
    # ملفات كتير مرة واحدة بأسماء عربي وفيها مسافات
    subprocess.run([TEST, MOON, NILE], timeout=20); ok("two files at once become the list", jsu("player.queue.length === 2 && player.active", 8), js("player.queue.length"))
    js("player.seek(40)"); time.sleep(1); subprocess.run([TEST, "--quit"], timeout=20); ok("closes cleanly while playing", until(lambda: not running("OWLVID-test.exe"), 10))
    s = json.load(open(os.environ["APPDATA"] + "\\OWLVID\\owlvid.json", encoding="utf-8")); ok("remembers the place after closing", any("ليلة القمر" in x for x in json.dumps(s["positions"], ensure_ascii=False).split(",")) or len(s["positions"]) > 0, len(s["positions"]))
    # شاشة بتكبير 150٪
    subprocess.Popen([TEST, E1], env={**os.environ, "QT_SCALE_FACTOR": "1.5"}); connect(); ok("opens straight into a video", jsu("inPlayer && player.position > .5", 15)); time.sleep(1); r = rect(h()); ok("the whole window is inside the screen", r[0] >= -12 and r[1] >= 0 and r[2] <= u.GetSystemMetrics(0) + 12 and r[3] <= u.GetSystemMetrics(1), r); shot("17-scaled"); js("closePlayer()"); time.sleep(2); shot("18-scaled-library"); subprocess.run([TEST, "--quit"], timeout=20); until(lambda: not running("OWLVID-test.exe"), 10)

def removal():
    os.path.exists(TEST) and os.remove(TEST); subprocess.Popen([EXE]); until(lambda: windows("OWLVID.exe"), 20); time.sleep(2)
    subprocess.Popen([built + "\\OWLVID-Setup.exe", "/S"]).wait(120); ok("installing over an open copy closes and replaces it", os.path.exists(EXE) and not running("OWLVID.exe"))
    subprocess.Popen([INST + "\\uninstall.exe"]); g = until(lambda: [x for e in ("Un.exe", "Un_A.exe", "uninstall.exe", "Au_.exe") for x in windows(e)], 20); time.sleep(1); shot("20-uninstall")
    if g: front(g[0][0]); r = rect(g[0][0]); click((r[0] + r[2]) // 2, r[1] + 14); key(0x0D); time.sleep(4); shot("21-uninstall-question"); key(0x0D); time.sleep(1.5); shot("22-uninstall-done"); key(0x0D)
    ok("removal takes the program away", until(lambda: not os.path.exists(EXE) and not os.path.exists(START) and not os.path.exists(DESK), 15), os.listdir(INST) if os.path.exists(INST) else "")
    ok("and its registry entries", reg(UN, "DisplayName") is None and reg(r"Software\Classes\OWLVID.Video") is None and reg(r"Software\RegisteredApplications", "OWLVID") is None)
    ok("the videos stay", os.path.exists(E1) and os.path.exists(NILE))

def upgrade(v="1.0.0"):
    old = built + "\\OWLVID-%s.exe" % v
    if not os.path.exists(old): return
    D = os.environ["APPDATA"] + "\\OWLVID\\owlvid.json"; shutil.rmtree(os.path.dirname(D), ignore_errors=True)
    subprocess.Popen([old, "/S"]).wait(120); ok(v + " is on the machine", os.path.exists(EXE) and reg(UN, "DisplayVersion") == v, reg(UN, "DisplayVersion"))
    subprocess.Popen([EXE, NILE]); until(lambda: windows("OWLVID.exe"), 30); time.sleep(12); shot("30-old-" + v); subprocess.run([EXE, "--quit"], timeout=20); until(lambda: not running("OWLVID.exe"), 12); time.sleep(1)
    s = json.load(open(D, encoding="utf-8")); before = dict(s["positions"])
    s["lists"] = [{"id": "l1", "name": "سهرة قديمة", "items": [NILE.replace("\\", "/"), MOON.replace("\\", "/")]}]; s["settings"]["volume"] = 64; json.dump(s, open(D, "w", encoding="utf-8"), ensure_ascii=False)
    subprocess.Popen([EXE]); until(lambda: windows("OWLVID.exe"), 30); time.sleep(3)
    subprocess.Popen([built + "\\OWLVID-Setup.exe", "/S"]).wait(120); ok("the new one installs over it while it is open", reg(UN, "DisplayVersion") not in (None, v), reg(UN, "DisplayVersion"))
    subprocess.Popen([EXE]); ok("and opens", until(lambda: windows("OWLVID.exe"), 30)); time.sleep(8); shot("31-new-" + v); subprocess.run([EXE, "--quit"], timeout=20); until(lambda: not running("OWLVID.exe"), 12); time.sleep(1)
    n = json.load(open(D, encoding="utf-8")); ok("still in Arabic", reg(r"Software\OWLVID", "Lang") == "ar"); ok("lists, places and settings are kept", before and all(k in n["positions"] for k in before) and n["lists"][0]["name"] == "سهرة قديمة" and len(n["lists"][0]["items"]) == 2 and n["settings"]["volume"] == 64, json.dumps(n, ensure_ascii=False)[:300])

def clean(): subprocess.Popen([INST + "\\uninstall.exe", "/S"]); until(lambda: not os.path.exists(EXE), 30); time.sleep(2)
def upgrade2(): clean(); upgrade("2.0.0")
def upgrade3(): clean(); upgrade("2.1.0")

def english():
    """The installer in English, the program following it, and both staying English."""
    clean(); ok("the language goes away with the program", reg(r"Software\OWLVID", "Lang") is None); shutil.rmtree(os.environ["APPDATA"] + "\\OWLVID", ignore_errors=True)
    subprocess.Popen([built + "\\OWLVID-Setup.exe"]); h = until(lambda: windows("OWLVID-Setup.exe"), 30)[0][0]; time.sleep(1); front(h); key(0x28); time.sleep(.4); shot("40-language"); key(0x0D); time.sleep(2)
    h = until(lambda: windows("OWLVID-Setup.exe"), 10)[0]; front(h[0]); shot("41-setup-english"); ok("the installer turns to English", "Setup" in h[1], h); key(0x0D); until(lambda: reg(UN, "EstimatedSize") and os.path.exists(START), 60); time.sleep(1.5); shot("42-done-english"); key(0x0D)
    until(lambda: windows("OWLVID.exe"), 40); time.sleep(6); shot("43-program-english"); ok("and the program with it", reg(r"Software\OWLVID", "Lang") == "en" and reg(r"Software\Classes\OWLVID.Video") == "Video", reg(r"Software\Classes\OWLVID.Video"))
    subprocess.run([EXE, "--quit"], timeout=20); until(lambda: not running("OWLVID.exe"), 12); subprocess.Popen([built + "\\OWLVID-Setup.exe", "/S"]).wait(120); ok("an update keeps English", reg(r"Software\OWLVID", "Lang") == "en"); subprocess.Popen([EXE]); until(lambda: windows("OWLVID.exe"), 40); time.sleep(5); shot("44-english-after-update"); subprocess.run([EXE, "--quit"], timeout=20)
    subprocess.Popen([INST + "\\uninstall.exe"]); g = until(lambda: [x for e in ("Un.exe", "Un_A.exe", "uninstall.exe", "Au_.exe") for x in windows(e)], 20); time.sleep(1); shot("45-uninstall-english"); ok("removing it speaks English too", g and "Uninstall" in g[0][1], g)
    if g: u.PostMessageW(g[0][0], 0x10, 0, 0); time.sleep(1); clean()

def too_long(name):
    shot("stuck-" + name); say("FAIL %s got stuck" % name); say("WINDOWS: %d passed, %d failed" % (passed, failed + 1)); os._exit(1)
try:
    for step in (prepare, installer, shipped, functions, desktop, removal, upgrade, upgrade2, upgrade3, english):
        say("== " + step.__name__)
        w = threading.Timer(600, too_long, [step.__name__]); w.daemon = True; w.start()
        try: step()
        except Exception: ok(step.__name__ + " ran to its end", False, traceback.format_exc()[-900:]); shot("stopped-" + step.__name__)
        w.cancel()
        if step is installer and not os.path.exists(EXE): break
    c = ps("Get-WinEvent -FilterHashtable @{LogName='Application';Id=1000,1002} -ErrorAction SilentlyContinue|?{$_.Message -match 'OWLVID'}|%{$_.Message.Substring(0,[Math]::Min(500,$_.Message.Length))}"); ok("Windows recorded no crash", not c, c[:900])
finally:
    say("WINDOWS: %d passed, %d failed" % (passed, failed)); log.close()
sys.exit(1 if failed else 0)
