#!/usr/bin/env python3
"""Builds OWLVID's APK without the Android SDK (javac + dx + own resource compiler + apksig).

Normal route: open the project in Android Studio. This script is the fallback that
was used to build the delivered APK where the SDK couldn't be downloaded.
Needs: tools dir with android-35.jar, dx.jar, apksig.jar (see README).
Usage: python3 tools/build_apk.py <tools_dir> <out.apk>
Signing: set OWLVID_KEYSTORE (path to a PKCS12 file kept outside the repository),
OWLVID_KEYSTORE_PASSWORD and, if needed, OWLVID_KEY_ALIAS. Without them the APK is left unsigned.
"""
import os, re, shutil, struct, subprocess, sys, zipfile
import xml.etree.ElementTree as ET

PKG = "com.owlvid.player"
VERSION_CODE, VERSION_NAME = 5, "1.2.2"
MIN_SDK, TARGET_SDK = 24, 34
ANDROID_NS = "http://schemas.android.com/apk/res/android"

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
MAIN = os.path.join(ROOT, "app", "src", "main")
RES = os.path.join(MAIN, "res")

FLAGS = {
    "configChanges": {"mcc": 1, "mnc": 2, "locale": 4, "touchscreen": 8, "keyboard": 0x10,
                      "keyboardHidden": 0x20, "navigation": 0x40, "orientation": 0x80,
                      "screenLayout": 0x100, "uiMode": 0x200, "screenSize": 0x400,
                      "smallestScreenSize": 0x800, "density": 0x1000, "layoutDirection": 0x2000,
                      "fontScale": 0x40000000},
    "launchMode": {"standard": 0, "singleTop": 1, "singleTask": 2, "singleInstance": 3},
    "foregroundServiceType": {"dataSync": 1, "mediaPlayback": 2, "phoneCall": 4, "location": 8},
}

DENSITY = {"ldpi": 120, "mdpi": 160, "tvdpi": 213, "hdpi": 240, "xhdpi": 320, "xxhdpi": 480,
           "xxxhdpi": 640, "anydpi": 0xFFFE, "nodpi": 0xFFFF}


def javap_consts(jar, cls):
    out = subprocess.run(["javap", "-cp", jar, "-constants", cls], capture_output=True, text=True).stdout
    return {m.group(1): int(m.group(2)) for m in re.finditer(r"static final int (\w+) = (-?\d+);", out)}


# ---------------- string pools ----------------

def pool_utf16(strings):
    offs, data = [], b""
    for s in strings:
        offs.append(len(data))
        u = s.encode("utf-16-le")
        n = len(u) // 2
        data += (struct.pack("<HH", 0x8000 | (n >> 16), n & 0xFFFF) if n > 0x7FFF else struct.pack("<H", n)) + u + b"\0\0"
    return _pool(strings, offs, data, 0)


def _u8len(n):
    return struct.pack("<BB", 0x80 | (n >> 8), n & 0xFF) if n > 0x7F else struct.pack("<B", n)


def pool_utf8(strings):
    offs, data = [], b""
    for s in strings:
        offs.append(len(data))
        b = s.encode("utf-8")
        data += _u8len(len(s)) + _u8len(len(b)) + b + b"\0"
    return _pool(strings, offs, data, 0x100)


def _pool(strings, offs, data, flags):
    while len(data) % 4:
        data += b"\0"
    hdr = 28
    start = hdr + 4 * len(strings)
    body = b"".join(struct.pack("<I", o) for o in offs) + data
    return struct.pack("<HHIIIIII", 0x0001, hdr, hdr + len(body), len(strings), 0, flags, start, 0) + body


# ---------------- binary XML ----------------

class Resolver:
    def __init__(self, jar, table):
        self.jar, self.table, self.cache = jar, table, {}

    def android(self, typ, name):
        k = "android/R$" + typ
        if k not in self.cache:
            self.cache[k] = javap_consts(self.jar, k)
        return self.cache[k][name.replace(".", "_")]

    def ref(self, v):
        m = re.match(r"@(android:)?(\w+)/([\w.]+)$", v)
        if not m:
            raise ValueError("bad ref " + v)
        if m.group(1):
            return self.android(m.group(2), m.group(3))
        return self.table.ids[(m.group(2), m.group(3))]


def compile_xml(path, res, manifest=False):
    tree = ET.parse(path)
    root = tree.getroot()
    if manifest:
        root.set("package", PKG)
        root.set("{%s}versionCode" % ANDROID_NS, str(VERSION_CODE))
        root.set("{%s}versionName" % ANDROID_NS, VERSION_NAME)
        sdk = ET.Element("uses-sdk")
        sdk.set("{%s}minSdkVersion" % ANDROID_NS, str(MIN_SDK))
        sdk.set("{%s}targetSdkVersion" % ANDROID_NS, str(TARGET_SDK))
        root.insert(0, sdk)
        for el in root.iter():
            n = el.get("{%s}name" % ANDROID_NS)
            if el.tag in ("activity", "service", "receiver", "provider") and n and n.startswith("."):
                el.set("{%s}name" % ANDROID_NS, PKG + n)

    # collect attributes
    attr_ids = {}
    for el in root.iter():
        for k in el.attrib:
            if k.startswith("{%s}" % ANDROID_NS):
                n = k.split("}")[1]
                attr_ids[n] = res.android("attr", n)
    res_names = sorted(attr_ids, key=lambda n: attr_ids[n])
    strings = list(res_names)
    idx = {s: i for i, s in enumerate(strings)}

    def S(s):
        if s not in idx:
            idx[s] = len(strings)
            strings.append(s)
        return idx[s]

    S("android"); S(ANDROID_NS)
    chunks = []
    chunks.append(struct.pack("<HHIIIII", 0x0100, 16, 24, 1, 0xFFFFFFFF, S("android"), S(ANDROID_NS)))

    def typed(name, v):
        if v.startswith("@"):
            return 0xFFFFFFFF, 0x01, res.ref(v)
        if name in FLAGS:
            val = 0
            for part in v.split("|"):
                val |= FLAGS[name][part]
            return 0xFFFFFFFF, 0x11 if name == "configChanges" else 0x10, val
        if v in ("true", "false"):
            return 0xFFFFFFFF, 0x12, 0xFFFFFFFF if v == "true" else 0
        if re.fullmatch(r"-?\d+", v) and name not in ("versionName", "name"):
            return 0xFFFFFFFF, 0x10, int(v) & 0xFFFFFFFF
        i = S(v)
        return i, 0x03, i

    def walk(el, line=[2]):
        attrs = []
        for k, v in el.attrib.items():
            if k.startswith("{%s}" % ANDROID_NS):
                n = k.split("}")[1]
                ns, nidx, rid = S(ANDROID_NS), S(n), attr_ids[n]
            else:
                n = k
                ns, nidx, rid = 0xFFFFFFFF, S(n), 0
            raw, t, data = typed(n, v)
            attrs.append((rid, ns, nidx, raw, t, data))
        attrs.sort(key=lambda a: a[0])
        body = b"".join(struct.pack("<IIIHBBI", a[1], a[2], a[3], 8, 0, a[4], a[5]) for a in attrs)
        tag = S(el.tag)
        ext = struct.pack("<IIHHHHHH", 0xFFFFFFFF, tag, 20, 20, len(attrs), 0, 0, 0)
        chunks.append(struct.pack("<HHIII", 0x0102, 16, 16 + len(ext) + len(body), line[0], 0xFFFFFFFF) + ext + body)
        line[0] += 1
        for c in el:
            walk(c)
        chunks.append(struct.pack("<HHIIIII", 0x0103, 16, 24, line[0], 0xFFFFFFFF, 0xFFFFFFFF, tag))
        line[0] += 1

    walk(root)
    chunks.append(struct.pack("<HHIIIII", 0x0101, 16, 24, 1, 0xFFFFFFFF, S("android"), S(ANDROID_NS)))
    sp = pool_utf16(strings)
    rmap = struct.pack("<HHI", 0x0180, 8, 8 + 4 * len(res_names)) + b"".join(struct.pack("<I", attr_ids[n]) for n in res_names)
    body = sp + rmap + b"".join(chunks)
    return struct.pack("<HHI", 0x0003, 8, 8 + len(body)) + body


# ---------------- resources.arsc ----------------

class Table:
    def __init__(self):
        self.entries = {}  # (type, name) -> list of (config, kind, value)
        self.ids = {}

    def add(self, typ, name, cfg, kind, value):
        self.entries.setdefault((typ, name), []).append((cfg, kind, value))

    def assign(self):
        self.types = sorted({t for t, _ in self.entries})
        self.names = {t: sorted(n for tt, n in self.entries if tt == t) for t in self.types}
        for ti, t in enumerate(self.types):
            for ei, n in enumerate(self.names[t]):
                self.ids[(t, n)] = 0x7F000000 | ((ti + 1) << 16) | ei

    def build(self):
        gstrings, gidx = [], {}

        def G(s):
            if s not in gidx:
                gidx[s] = len(gstrings)
                gstrings.append(s)
            return gidx[s]

        keys = []
        for t in self.types:
            for n in self.names[t]:
                if n not in keys:
                    keys.append(n)
        kidx = {k: i for i, k in enumerate(keys)}
        pkg_body = b""
        for ti, t in enumerate(self.types):
            names = self.names[t]
            configs = sorted({cfg for n in names for cfg, _, _ in self.entries[(t, n)]})
            spec_flags = []
            for n in names:
                f = 0
                for cfg, _, _ in self.entries[(t, n)]:
                    if cfg[0]: f |= 0x0100
                    if cfg[1]: f |= 0x0400
                spec_flags.append(f)
            spec = struct.pack("<HHIBBHI", 0x0202, 16, 16 + 4 * len(names), ti + 1, 0, 0, len(names)) + b"".join(struct.pack("<I", f) for f in spec_flags)
            pkg_body += spec
            for cfg in configs:
                offsets, data = [], b""
                for n in names:
                    vals = [x for x in self.entries[(t, n)] if x[0] == cfg]
                    if not vals:
                        offsets.append(0xFFFFFFFF)
                        continue
                    _, kind, value = vals[0]
                    offsets.append(len(data))
                    if kind == "color":
                        vt, vd = 0x1C, value
                    else:
                        vt, vd = 0x03, G(value)
                    data += struct.pack("<HHI", 8, 0, kidx[n]) + struct.pack("<HBBI", 8, 0, vt, vd)
                density, sdk = cfg
                config = struct.pack("<IIIBBHIIHH", 64, 0, 0, 0, 0, density, 0, 0, sdk, 0) + b"\0" * 36
                hdr = 20 + 64
                start = hdr + 4 * len(names)
                chunk = struct.pack("<HHIBBHII", 0x0201, hdr, start + len(data), ti + 1, 0, 0, len(names), start) + config
                chunk += b"".join(struct.pack("<I", o) for o in offsets) + data
                pkg_body += chunk
        tpool = pool_utf8(self.types)
        kpool = pool_utf8(keys)
        name16 = PKG.encode("utf-16-le").ljust(256, b"\0")
        phdr = 288
        pkg = struct.pack("<HHII", 0x0200, phdr, phdr + len(tpool) + len(kpool) + len(pkg_body), 0x7F) + name16
        pkg += struct.pack("<IIIII", phdr, len(self.types), phdr + len(tpool), len(keys), 0)
        pkg += tpool + kpool + pkg_body
        gpool = pool_utf8(gstrings)
        return struct.pack("<HHII", 0x0002, 12, 12 + len(gpool) + len(pkg), 1) + gpool + pkg


def parse_qualifiers(parts):
    density, sdk = 0, 0
    for q in parts:
        if q in DENSITY:
            density = DENSITY[q]
        elif re.fullmatch(r"v\d+", q):
            sdk = int(q[1:])
        else:
            raise ValueError("unsupported qualifier " + q)
    if density and density not in (0xFFFE,) and not sdk:
        sdk = 4
    return (density, sdk)


def main():
    tools, out_apk = sys.argv[1], os.path.abspath(sys.argv[2])
    jar = os.path.join(tools, "android-35.jar")
    build = os.path.join(ROOT, "build-owl")
    shutil.rmtree(build, ignore_errors=True)
    os.makedirs(os.path.join(build, "classes"))

    table, files, xml_files = Table(), [], []
    for d in sorted(os.listdir(RES)):
        parts = d.split("-")
        typ = parts[0]
        full = os.path.join(RES, d)
        if typ == "values":
            for f in sorted(os.listdir(full)):
                for el in ET.parse(os.path.join(full, f)).getroot():
                    if el.tag == "string":
                        table.add("string", el.get("name"), (0, 0), "string", el.text or "")
                    elif el.tag == "color":
                        table.add("color", el.get("name"), (0, 0), "color", int(el.text.strip()[1:], 16) | (0xFF000000 if len(el.text.strip()) == 7 else 0))
            continue
        cfg = parse_qualifiers(parts[1:])
        for f in sorted(os.listdir(full)):
            name = os.path.splitext(f)[0]
            apk_path = "res/%s/%s" % (d, f)
            table.add(typ, name, cfg, "file", apk_path)
            (xml_files if f.endswith(".xml") else files).append((os.path.join(full, f), apk_path))
    table.assign()
    res = Resolver(jar, table)

    srcs = [os.path.join(dp, f) for dp, _, fs in os.walk(os.path.join(MAIN, "java")) for f in fs if f.endswith(".java")]
    libs_dir = os.path.join(ROOT, "app", "libs")
    libs = sorted(os.path.join(libs_dir, f) for f in os.listdir(libs_dir) if f.endswith(".jar")) if os.path.isdir(libs_dir) else []
    cp = [] if not libs else ["-cp", os.pathsep.join(libs)]
    subprocess.run(["javac", "-source", "8", "-target", "8", "-encoding", "UTF-8", "-Xlint:-options", "-nowarn",
                    "-bootclasspath", jar] + cp + ["-d", os.path.join(build, "classes")] + srcs, check=True)
    # مكتبات app/libs بتدخل جوه الـ dex (من غير برنامج سطر الأوامر بتاعها)
    for lib in libs:
        with zipfile.ZipFile(lib) as lz:
            for n in lz.namelist():
                if not n.endswith(".class") or n.startswith("META-INF/") or n.startswith("de/sciss/jump3r/Main"):
                    continue
                dst = os.path.join(build, "classes", n)
                os.makedirs(os.path.dirname(dst), exist_ok=True)
                with open(dst, "wb") as f:
                    f.write(lz.read(n))
    # --core-library: عشان AudioFormat الصغيرة اللي في javax.sound.sampled (أندرويد معندوش النسخة الأصلية)
    subprocess.run(["java", "-cp", os.path.join(tools, "dx.jar"), "com.android.dx.command.Main", "--dex",
                    "--core-library", "--min-sdk-version=%d" % MIN_SDK,
                    "--output=" + os.path.join(build, "classes.dex"),
                    os.path.join(build, "classes")], check=True)

    unsigned = os.path.join(build, "unsigned.apk")
    with zipfile.ZipFile(unsigned, "w") as z:
        def stored_aligned(name, data):
            zi = zipfile.ZipInfo(name, date_time=(2026, 12, 14, 0, 0, 0))
            zi.compress_type = zipfile.ZIP_STORED
            off = z.fp.tell() + 30 + len(name.encode()) + 6
            pad = (4 - off % 4) % 4
            zi.extra = struct.pack("<HHH", 0xD935, 2 + pad, 4) + b"\0" * pad
            z.writestr(zi, data)

        def deflated(name, data):
            zi = zipfile.ZipInfo(name, date_time=(2026, 12, 14, 0, 0, 0))
            zi.compress_type = zipfile.ZIP_DEFLATED
            z.writestr(zi, data)

        deflated("AndroidManifest.xml", compile_xml(os.path.join(MAIN, "AndroidManifest.xml"), res, manifest=True))
        stored_aligned("resources.arsc", table.build())
        deflated("classes.dex", open(os.path.join(build, "classes.dex"), "rb").read())
        for src, path in xml_files:
            deflated(path, compile_xml(src, res))
        for src, path in files:
            stored_aligned(path, open(src, "rb").read())

    signer_src = os.path.join(build, "Sign.java")
    with open(signer_src, "w") as f:
        f.write(SIGNER)
    # Signing key: never kept in the repository. Pass it through the environment.
    ks = os.environ.get("OWLVID_KEYSTORE", "")
    alias = os.environ.get("OWLVID_KEY_ALIAS", "owlvid")
    if not os.path.isfile(ks) or not os.environ.get("OWLVID_KEYSTORE_PASSWORD"):
        shutil.copyfile(unsigned, out_apk)
        print("Unsigned APK (set OWLVID_KEYSTORE and OWLVID_KEYSTORE_PASSWORD to sign):", out_apk)
        return
    cp = os.path.join(tools, "apksig.jar")
    subprocess.run(["javac", "-cp", cp, "-d", build, signer_src], check=True)
    subprocess.run(["java", "--add-exports", "java.base/sun.security.x509=ALL-UNNAMED", "--add-exports", "java.base/sun.security.pkcs=ALL-UNNAMED", "--add-exports", "java.base/sun.security.util=ALL-UNNAMED", "--add-opens", "java.base/sun.security.x509=ALL-UNNAMED", "--add-opens", "java.base/sun.security.pkcs=ALL-UNNAMED", "--add-opens", "java.base/sun.security.util=ALL-UNNAMED", "-cp", cp + os.pathsep + build, "Sign", ks, alias, unsigned, out_apk, str(MIN_SDK)], check=True)
    print("APK:", out_apk, os.path.getsize(out_apk), "bytes")


SIGNER = r"""
import com.android.apksig.ApkSigner;
import java.io.*;
import java.security.*;
import java.security.cert.X509Certificate;
import java.util.Collections;
public class Sign {
  public static void main(String[] a) throws Exception {
    KeyStore ks = KeyStore.getInstance("PKCS12");
    char[] pass = System.getenv("OWLVID_KEYSTORE_PASSWORD").toCharArray();
    try (InputStream in = new FileInputStream(a[0])) { ks.load(in, pass); }
    PrivateKey key = (PrivateKey) ks.getKey(a[1], pass);
    X509Certificate cert = (X509Certificate) ks.getCertificate(a[1]);
    ApkSigner.SignerConfig sc = new ApkSigner.SignerConfig.Builder("OWLVID", key, Collections.singletonList(cert)).build();
    new ApkSigner.Builder(Collections.singletonList(sc)).setInputApk(new File(a[2])).setOutputApk(new File(a[3]))
        .setMinSdkVersion(Integer.parseInt(a[4])).setV1SigningEnabled(false).setV2SigningEnabled(true).build().sign();
  }
}
"""

if __name__ == "__main__":
    main()
