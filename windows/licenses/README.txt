OWLVID for Windows 1.0.0
(c) 2026 OWLEMAR, Mohamed Atef Emara

The program uses these libraries. Each one stays under its own licence, printed in this folder.
Everything under the LGPL sits next to OWLVID.exe as a separate DLL, or is built into libmpv-2.dll / avcodec-60.dll,
and can be replaced with another build of the same library.

Library              Version    Where                                     Licence
-------------------  ---------  ----------------------------------------  ------------------------------------------
Qt                   6.4.2      Qt6*.dll, plugins, qml                    LGPL 3 (LGPL-3.0.txt, GPL-3.0.txt, Qt-*-notices.txt)
mpv (libmpv)         0.37.0     libmpv-2.dll                              LGPL 2.1 or later (LGPL-2.1.txt, mpv-Copyright.txt)
FFmpeg               6.1.1      avcodec, avformat, avfilter, avutil,      LGPL 2.1 or later (LGPL-2.1.txt, FFmpeg-notices.txt)
                                swresample, swscale
LAME                 3.100      in avcodec-60.dll                         LGPL 2 or later (LGPL-2.1.txt, LAME-notices.txt)
libplacebo           6.338.2    in libmpv-2.dll                           LGPL 2.1 or later (LGPL-2.1.txt, libplacebo-notices.txt)
FriBidi              1.0.13     in libmpv-2.dll                           LGPL 2.1 or later (LGPL-2.1.txt, FriBidi-notices.txt)
libass               0.17.1     in libmpv-2.dll                           ISC (libass.txt)
FreeType             2.13.2     in libmpv-2.dll                           FreeType Licence (FreeType.txt)
HarfBuzz             8.3.0      in libmpv-2.dll                           MIT (HarfBuzz.txt)
dav1d                1.4.1      in avcodec-60.dll                         BSD 2-clause (dav1d.txt)
nv-codec-headers     12.1.14.0  headers used by avcodec-60.dll            MIT (nv-codec-headers.txt)
zlib                 1.3.1      in the DLLs above                         zlib (zlib.txt)
win-iconv            0.0.8      in the DLLs above                         public domain (win-iconv.txt)
Mesa / LLVM          11.2 / 3.6 opengl32sw.dll                            MIT / NCSA (Mesa-LLVM.txt)
GCC runtime          13         libgcc_s_seh-1.dll, libstdc++-6.dll       GPL 3 with runtime exception (GCC-runtime.txt)
winpthreads          11         libwinpthread-1.dll                       MIT and BSD (mingw-w64-winpthreads.txt)
IBM Plex Sans Arabic            fonts                                     SIL Open Font Licence (IBM-Plex-OFL.txt)

Portions of this software are copyright (c) The FreeType Project (www.freetype.org). All rights reserved.

Source code
-----------
The program's own source, the script that builds the libraries (windows/deps/build.sh) and the one change made to
them (windows/deps/qtbase-mingw.patch) are in https://github.com/Moatefemara/owlvid
The libraries are built from the source packages of Ubuntu 24.04, which stay available at
https://launchpad.net/ubuntu/noble/+source/ followed by qt6-base, qt6-declarative, qt6-svg, mpv, ffmpeg, lame,
libplacebo, fribidi, libass, freetype, harfbuzz, dav1d, nv-codec-headers, libz-mingw-w64 or win-iconv.
