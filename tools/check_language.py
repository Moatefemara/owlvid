#!/usr/bin/env python3
"""كل كلمة عربي المستخدم بيشوفها لازم يكون لها ترجمة. بيقف بغلطة لو فيه كلمة ناقصة أو مش متلفّة."""
import json, re, sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
AR = re.compile('[\u0600-\u06ff«»]')
bad = []


def literals(s, quotes='"'):
    """(مكان البداية، النص) لكل نص مكتوب، من غير الملاحظات."""
    i, n = 0, len(s)
    while i < n:
        if s.startswith('//', i):
            i = s.find('\n', i) if '\n' in s[i:] else n
        elif s.startswith('/*', i):
            i = s.index('*/', i) + 2
        elif s[i] in '"\'`':
            q, j = s[i], i + 1
            while s[j] != q:
                j += 2 if s[j] == '\\' else 1
            if q in quotes:
                yield i, s[i + 1:j]
            i = j + 1
        else:
            i += 1


def android():
    src = ROOT / 'app/src/main/java/com/owlvid/player'
    en = [t for _, t in literals((src / 'English.java').read_text(encoding='utf8').split('ALL = {')[1])]
    table = dict(zip(en[::2], en[1::2]))
    if len(table) * 2 != len(en):
        bad.append('English.java: جملة متكررة')
    for k, v in table.items():
        if AR.search(v):
            bad.append(f'English.java: الترجمة فيها عربي: {v}')
        if k.count('%s') != v.count('%s') or k.count('\\n') != v.count('\\n'):
            bad.append(f'English.java: الفراغات أو السطور مختلفة: {k}')
    # الأسامي دي بتتترجم وهي بتتعرض، والباقي كلام بيتقارن بيه مش بيتعرض
    later = re.compile(r'(static final String(\[\])? [A-Z_]+ = |String\[\] s = \{"ar ara|^ {16}"[a-z ]+", |new String\[\]\{"صفوف"|p\.choice\("العربية")')
    skip = re.compile(r'Pattern\.compile|\.matches\(|replaceAll|\? "English" : "العربية"')
    for f in sorted(src.glob('*.java')):
        if f.name in ('English.java', 'L.java'):
            continue
        s = f.read_text(encoding='utf8')
        for at, t in literals(s):
            if not AR.search(t):
                continue
            line = s[s.rfind('\n', 0, at) + 1:s.find('\n', at)]
            if skip.search(line) or line.lstrip().startswith('p.choice("العربية"'):
                continue
            if not s[:at].endswith(('L.t(', 'L.f(')) and not later.search(line):
                bad.append(f'{f.name}:{s.count(chr(10), 0, at) + 1}: من غير ترجمة: {t}')
            elif t not in table:
                bad.append(f'{f.name}:{s.count(chr(10), 0, at) + 1}: مش في القايمة: {t}')


def windows():
    src = ROOT / 'windows'
    f = src / 'res/en.json'
    if not f.exists():
        return
    table = json.loads(f.read_text(encoding='utf8'))
    for k, v in table.items():
        if AR.search(v):
            bad.append(f'en.json: الترجمة فيها عربي: {v}')
        if sorted(re.findall(r'%\d', k)) != sorted(re.findall(r'%\d', v)):
            bad.append(f'en.json: الفراغات مختلفة: {k}')
    skip = re.compile(r'QRegularExpression|sub-file-paths|// عربي بس|return QStringLiteral\("\^|\(vid\|img')
    for f in sorted(src.glob('qml/*.qml')) + sorted(src.glob('src/*.cpp')) + sorted(src.glob('src/*.h')):
        s = f.read_text(encoding='utf8')
        for at, t in literals(s):
            if not AR.search(t):
                continue
            line = s[s.rfind('\n', 0, at) + 1:s.find('\n', at)]
            if skip.search(line) or f.name == 'T.qml' and re.match(r'    (function (watched|left|picked|episodes)|    (if \(mb|if \(n|return n|return Math))', line):
                continue
            if re.search(r'\{"\w+", "$', s[:at + 1]) and f.name == 'player.cpp' and t in table:
                continue
            where = f'{f.name}:{s.count(chr(10), 0, at) + 1}'
            if not re.search(r'(\btr|\bqsTr|\bAr)\($', s[:at]):
                bad.append(f'{where}: من غير ترجمة: {t}')
            elif t.replace('\\n', '\n').replace('\\"', '"') not in table:
                bad.append(f'{where}: مش في القايمة: {t}')


android()
windows()
print('\n'.join(bad) or 'كل الكلام له ترجمة')
sys.exit(bool(bad))
