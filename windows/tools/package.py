#!/usr/bin/env python3
"""Collects OWLVID for Windows in one folder: the program, the libraries it needs, fonts and licences.
package.py <OWLVID.exe> <Qt and media prefix> <mingw sysroot bin dirs, comma separated> <opengl32sw.dll> <out folder>"""
import os, re, shutil, subprocess, sys
exe, prefix, extra, gl, out = sys.argv[1:6]
here = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
T = "x86_64-w64-mingw32-"
dirs = [prefix + "/bin"] + extra.split(",")
shutil.rmtree(out, ignore_errors=True); os.makedirs(out)

def needs(f):
    t = subprocess.run([T + "objdump", "-p", f], capture_output=True, text=True).stdout
    return re.findall(r"DLL Name: (\S+)", t)

def put(src, rel=""):
    d = os.path.join(out, rel); os.makedirs(d, exist_ok=True)
    t = os.path.join(d, os.path.basename(src)); shutil.copy2(src, t)
    if t.lower().endswith((".dll", ".exe")) and "opengl32sw" not in t: subprocess.run([T + "strip", t], check=True)
    todo.append(t)

todo = []; have = set()
put(exe); os.rename(os.path.join(out, os.path.basename(exe)), os.path.join(out, "OWLVID.exe")); todo = [os.path.join(out, "OWLVID.exe")]
for p in ["platforms/qwindows", "styles/qwindowsvistastyle", "imageformats/qjpeg"]: put(prefix + "/plugins/" + p + ".dll", "plugins/" + p.split("/")[0])
MODS = ["QtQml", "QtQml/Models", "QtQml/WorkerScript", "QtQuick", "QtQuick/Window", "QtQuick/Templates", "QtQuick/Controls", "QtQuick/Controls/Basic", "QtQuick/Controls/Basic/impl", "QtQuick/Controls/impl"]
for m in MODS:
    d = prefix + "/qml/" + m
    if not os.path.isdir(d): print("no module", m); continue
    for f in os.listdir(d):
        if os.path.isfile(d + "/" + f) and not f.endswith((".qmltypes", ".a", ".prl", ".debug")): put(d + "/" + f, "qml/" + m)
missing = set()
while todo:
    f = todo.pop()
    if not f.lower().endswith((".dll", ".exe")): continue
    for n in needs(f):
        if n.lower() in have: continue
        have.add(n.lower())
        for d in dirs:
            if os.path.exists(d + "/" + n): put(d + "/" + n); break
        else: missing.add(n)
print("from Windows itself:", " ".join(sorted(missing, key=str.lower)))
shutil.copy2(gl, out)
shutil.copytree(here + "/res/fonts", out + "/fonts")
shutil.copytree(here + "/licenses", out + "/licenses")
open(out + "/qt.conf", "w").write("[Paths]\nPrefix=.\nPlugins=plugins\nQmlImports=qml\n")
size = sum(os.path.getsize(os.path.join(r, f)) for r, _, fs in os.walk(out) for f in fs)
print("%.0f MB, %d files" % (size / 1048576, sum(len(fs) for _, _, fs in os.walk(out))))
