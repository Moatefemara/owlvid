<div dir="rtl">

# OWLVID للكمبيوتر

<a href="../../../raw/windows-download/OWLVID-Setup.exe"><img src="docs/download.png" width="300" alt="حمّل نسخة الكمبيوتر"></a>

الإصدار 2.2

نسخة ويندوز من OWLVID، لويندوز 10 و11 بنظام 64 بت. مكتوبة بلغة C++ على Qt، والتشغيل بمحرّك mpv ومكتبات FFmpeg.

الصور من البرنامج نفسه وهو شغّال على ويندوز.

</div>

<div align="center">

<img src="docs/library.jpg" width="820" alt="المكتبة">

<img src="docs/player.jpg" width="820" alt="المشغّل والترجمة العربي">

<img src="docs/clip.jpg" width="406" alt="قص مقطع"> <img src="docs/series.jpg" width="406" alt="المسلسلات">

<img src="docs/sound-picture.jpg" width="406" alt="إعدادات الصوت والصورة"> <img src="docs/menu.jpg" width="406" alt="قايمة كليك يمين">

<img src="docs/pick.jpg" width="820" alt="اختيار أكتر من فيديو">

<img src="docs/settings.jpg" width="406" alt="الإعدادات واختيار اللغة"> <img src="docs/english.jpg" width="406" alt="المكتبة بالإنجليزي">

</div>

<div dir="rtl">

## المميزات

- واجهة بالعربي أو بالإنجليزي. المثبّت بيسألك عن اللغة أول مرة، وتغيّرها في أي وقت من «الإعدادات».
- مكتبة بتلمّ الفيديوهات لوحدها، بمجلدات وبحث وقوايم تشغيل و«كمّل المشاهدة» بصورة من المكان اللي وقفت عنده.
- تغيير اسم الفيديو ونقله ونسخه ومسحه، لواحد أو كذا فيديو مرة واحدة، ومعاه مكان المشاهدة والعلامات والقوايم وملف الترجمة.
- المسح لسلة محذوفات ويندوز، والنقل لقرص تاني بيراجع النسخة الجديدة قبل ما يشيل الأصلي.
- المسلسلات بتتجمّع لوحدها بترتيب الحلقات، وكارت «اللي بعده» قبل ما الحلقة الجديدة تبدأ.
- بيشغّل أغلب الصيغ من غير أي إضافات، ومنها MKV وHEVC وAV1 وWebM وAVI.
- ترجمة عربي وإنجليزي من ملف لوحده أو من جوّه الفيديو، وترجمتين مع بعض.
- علامات على أي لحظة في الفيديو، وقص مقطع وحفظه فيديو أو صوت.
- «صوت الليل»، ومؤقت النوم، وظبط توقيت الصوت مع الصورة.
- معادل صوت، وألوان الصورة، وسرعة، وتكرار مقطع، وصورة من الفيديو، واستخراج الصوت MP3.
- اختصارات كيبورد شغّالة على العربي والإنجليزي، وسحب وإفلات، وشباك صغير، وصوت في الخلفية.
- بيظهر في «فتح باستخدام»، وله أزرار في شريط المهام ولوحة الميديا.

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
