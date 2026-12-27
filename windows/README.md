<div dir="rtl">

# OWLVID للكمبيوتر

نسخة ويندوز من مشغّل البومة، لويندوز 10 و11 بنظام 64 بت. مكتوبة بلغة C++ على Qt، والتشغيل بمحرّك mpv ومكتبات FFmpeg.

## الفولدرات

- `src` و`qml` و`res`: البرنامج نفسه وشاشاته.
- `installer`: ملف التثبيت.
- `deps`: بناء المكتبات من مصدرها.
- `tests`: التجارب. `check.py` بيجرّب الوظايف، و`win.py` بيجرّب التثبيت والبرنامج على ويندوز نفسه.
- `licenses`: رخص المكتبات، والتفاصيل في `licenses/README.txt`.

## البناء على Ubuntu 24.04

</div>

```bash
windows/deps/build.sh ~/owl
cmake -S windows -B ~/owl/build/app -GNinja -DCMAKE_BUILD_TYPE=Release \
  -DCMAKE_TOOLCHAIN_FILE=$HOME/owl/mingw.cmake -DCMAKE_PREFIX_PATH=$HOME/owl/win \
  -DQT_HOST_PATH=/usr -DQT_HOST_PATH_CMAKE_DIR=/usr/lib/x86_64-linux-gnu/cmake \
  -DPKG_CONFIG_EXECUTABLE=$HOME/owl/pc
ninja -C ~/owl/build/app
M=/usr/x86_64-w64-mingw32
python3 windows/tools/package.py ~/owl/build/app/OWLVID.exe ~/owl/win \
  /usr/lib/gcc/x86_64-w64-mingw32/13-posix,$M/lib,$M/bin opengl32sw.dll ~/owl/OWLVID
cd windows/installer && makensis -DDIR=$HOME/owl/OWLVID -DOUT=$HOME/owl/OWLVID-Setup.exe owlvid.nsi
```

<div dir="rtl">

ملف `opengl32sw.dll` بييجي مع Qt لويندوز، وبيرسم بالمعالج على الأجهزة اللي مفيهاش تعريف كارت شاشة.

© 2026 OWLEMAR، Mohamed Atef Emara. جميع الحقوق محفوظة.

</div>
