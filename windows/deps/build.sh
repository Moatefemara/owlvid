#!/bin/bash
# Builds the libraries OWLVID for Windows uses, on Ubuntu 24.04, from Ubuntu's own source packages.
# deps/build.sh <empty work folder>     The result is <work folder>/win
set -e
HERE="$(cd "$(dirname "$0")" && pwd)"; mkdir -p "$1"; export ROOT="$(cd "$1" && pwd)"
mkdir -p $ROOT/src $ROOT/build $ROOT/win
for f in mingw.cmake cross.ini; do sed "s#@ROOT@#$ROOT#g" "$HERE/$f.in" > $ROOT/$f; done
sed "s#@ROOT@#$ROOT#g" "$HERE/pkg-config.in" > $ROOT/pc; chmod +x $ROOT/pc

# ---------- sources ----------
sudo apt-get install -y build-essential dpkg-dev cmake ninja-build meson nasm pkg-config python3-jinja2 g++-mingw-w64-x86-64-posix gcc-mingw-w64-x86-64-posix \
  libz-mingw-w64-dev win-iconv-mingw-w64-dev qt6-base-dev qt6-base-dev-tools qt6-declarative-dev qt6-declarative-dev-tools qt6-shadertools-dev qt6-svg-dev libvulkan-dev libfast-float-dev
cd $ROOT/src
apt-get source qt6-base qt6-declarative qt6-svg fribidi freetype harfbuzz dav1d nv-codec-headers lame libass ffmpeg libplacebo mpv
mv qt6-base-6.4.2* qtbase; mv qt6-declarative-6.4.2* qtdeclarative; mv qt6-svg-6.4.2* qtsvg; mv freetype-2.13.2* freetype
patch -d qtbase -p1 < "$HERE/qtbase-mingw.patch"

# small helpers the libraries look for
mkdir -p $ROOT/win/lib/pkgconfig $ROOT/win/include
cp /usr/x86_64-w64-mingw32/lib/libz.a $ROOT/win/lib/; cp /usr/x86_64-w64-mingw32/include/z{lib,conf}.h $ROOT/win/include/
sed "s#^libdir=.*#libdir=$ROOT/win/lib#; s#^sharedlibdir=.*#sharedlibdir=$ROOT/win/lib#; s#^includedir=.*#includedir=$ROOT/win/include#" /usr/x86_64-w64-mingw32/lib/pkgconfig/zlib.pc > $ROOT/win/lib/pkgconfig/zlib.pc
cp -r /usr/include/vulkan /usr/include/vk_video /usr/include/fast_float $ROOT/win/include/

# ---------- Qt ----------
(
cd $ROOT/build; mkdir -p qtbase; cd qtbase
cmake $ROOT/src/qtbase -GNinja -DCMAKE_BUILD_TYPE=Release -DCMAKE_TOOLCHAIN_FILE=$ROOT/mingw.cmake -DCMAKE_INSTALL_PREFIX=$ROOT/win -DBUILD_SHARED_LIBS=ON \
 -DQT_HOST_PATH=/usr -DQT_HOST_PATH_CMAKE_DIR=/usr/lib/x86_64-linux-gnu/cmake -DQT_BUILD_TESTS=OFF -DQT_BUILD_EXAMPLES=OFF -DQT_QMAKE_TARGET_MKSPEC=win32-g++ \
 -DINPUT_opengl=dynamic -DFEATURE_opengl_dynamic=ON -DFEATURE_sql=OFF -DFEATURE_testlib=OFF -DFEATURE_printsupport=OFF -DFEATURE_dbus=OFF -DFEATURE_vulkan=OFF -DFEATURE_openssl=OFF -DFEATURE_schannel=OFF -DFEATURE_xml=OFF -DFEATURE_icu=OFF -DFEATURE_glib=OFF \
 -DFEATURE_system_zlib=OFF -DFEATURE_system_png=OFF -DFEATURE_system_jpeg=OFF -DFEATURE_system_freetype=OFF -DFEATURE_system_harfbuzz=OFF -DFEATURE_system_pcre2=OFF -DFEATURE_system_doubleconversion=OFF -DFEATURE_zstd=OFF -DFEATURE_pkg_config=OFF -DQT_FEATURE_relocatable=ON
cd $ROOT
ninja -C build/qtbase -j$(nproc); cmake --install build/qtbase
for m in qtsvg qtdeclarative; do
cmake -S src/$m -B build/$m -GNinja -DCMAKE_BUILD_TYPE=Release -DCMAKE_TOOLCHAIN_FILE=$ROOT/mingw.cmake -DCMAKE_INSTALL_PREFIX=$ROOT/win -DCMAKE_PREFIX_PATH=$ROOT/win -DBUILD_SHARED_LIBS=ON -DQT_HOST_PATH=/usr -DQT_HOST_PATH_CMAKE_DIR=/usr/lib/x86_64-linux-gnu/cmake -DQT_BUILD_TESTS=OFF -DQT_BUILD_EXAMPLES=OFF "-DCMAKE_CXX_FLAGS=-include cstdint" "-DCMAKE_CXX_STANDARD_LIBRARIES=-L$ROOT/win/lib -lz"
ninja -C build/$m -j$(nproc); cmake --install build/$m; echo "=== $m ok"
done
)

# ---------- text and AV1 libraries ----------
(
S=$ROOT/src; B=$ROOT/build; P=$ROOT/win; T=x86_64-w64-mingw32
export PKG_CONFIG=$ROOT/pc
M="--cross-file $ROOT/cross.ini --prefix $P --libdir lib --buildtype release -Ddefault_library=static"
export CFLAGS="-O2" CXXFLAGS="-O2"
meson setup $B/fribidi $S/fribidi-1.0.13 $M -Ddocs=false -Dtests=false -Dbin=false >$B/fribidi.log && ninja -C $B/fribidi install >>$B/fribidi.log
echo fribidi
cmake -S $S/freetype -B $B/freetype -GNinja -DCMAKE_TOOLCHAIN_FILE=$ROOT/mingw.cmake -DCMAKE_INSTALL_PREFIX=$P -DCMAKE_BUILD_TYPE=Release -DBUILD_SHARED_LIBS=OFF -DFT_DISABLE_HARFBUZZ=ON -DFT_DISABLE_BROTLI=ON -DFT_DISABLE_BZIP2=ON -DFT_DISABLE_PNG=ON -DFT_DISABLE_ZLIB=ON >$B/ft.log && ninja -C $B/freetype install >>$B/ft.log
echo freetype
meson setup $B/harfbuzz $S/harfbuzz-8.3.0 $M -Dtests=disabled -Ddocs=disabled -Dutilities=disabled -Dglib=disabled -Dgobject=disabled -Dcairo=disabled -Dicu=disabled -Dfreetype=disabled >$B/hb.log && ninja -C $B/harfbuzz install >>$B/hb.log
echo harfbuzz
meson setup $B/dav1d $S/dav1d-1.4.1 $M -Denable_tools=false -Denable_tests=false >$B/dav1d.log && ninja -C $B/dav1d install >>$B/dav1d.log
echo dav1d
)

# ---------- MP3 and subtitles ----------
(
S=$ROOT/src; B=$ROOT/build; P=$ROOT/win; T=x86_64-w64-mingw32
export PKG_CONFIG=$ROOT/pc CC=$T-gcc-posix CXX=$T-g++-posix
make -C $S/nv-codec-headers-12.1.14.0 install PREFIX=$P >/dev/null
mkdir -p $B/lame $B/libass $B/ffmpeg
(cd $B/lame && $S/lame-3.100/configure --host=$T --prefix=$P --disable-shared --enable-static --disable-frontend --disable-decoder CFLAGS="-O2" >log 2>&1 && make -j$(nproc) install >>log 2>&1); echo lame
(cd $B/libass && $S/libass-0.17.1/configure --host=$T --prefix=$P --disable-shared --enable-static --disable-fontconfig --enable-directwrite CFLAGS="-O2" >log 2>&1 && make -j$(nproc) install >>log 2>&1); echo libass
)

# ---------- FFmpeg ----------
(
S=$ROOT/src; B=$ROOT/build; P=$ROOT/win; T=x86_64-w64-mingw32
cd $B/ffmpeg
$S/ffmpeg-6.1.1/configure --prefix=$P --enable-cross-compile --cross-prefix=$T- --cc=$T-gcc-posix --cxx=$T-g++-posix --arch=x86_64 --target-os=mingw32 --pkg-config=$ROOT/pc \
 --enable-shared --disable-static --disable-programs --disable-doc --disable-debug --disable-avdevice --disable-network --disable-postproc \
 --disable-encoders --enable-encoder=libmp3lame,png,mjpeg,aac,pcm_s16le,flac --disable-muxers --enable-muxer=mp3,image2,wav,mp4,flac,null,matroska \
 --enable-libmp3lame --enable-libdav1d --enable-zlib --enable-iconv --enable-d3d11va --enable-dxva2 --enable-ffnvcodec --enable-nvdec --enable-cuvid --disable-schannel --disable-mediafoundation --disable-w32threads --enable-pthreads \
 --extra-cflags="-I$P/include" --extra-ldflags="-L$P/lib"
make -j$(nproc) && make install
)

# ---------- mpv ----------
(
S=$ROOT/src; B=$ROOT/build; P=$ROOT/win
M="--cross-file $ROOT/cross.ini --prefix $P --libdir lib --buildtype release"
L="-Dc_link_args=-L$P/lib -Dcpp_link_args=-L$P/lib -Dc_args=-I$P/include -Dcpp_args=-I$P/include"
rm -rf $B/placebo $B/mpv
meson setup $B/placebo $S/libplacebo-6.338.2 $M $L -Ddefault_library=static -Dvulkan=disabled -Dopengl=disabled -Dd3d11=disabled -Dglslang=disabled -Dshaderc=disabled -Dlcms=disabled -Ddovi=disabled -Dlibdovi=disabled -Dunwind=disabled -Dxxhash=disabled -Ddemos=false -Dtests=false
ninja -C $B/placebo install; sed -i "/^Libs:/s/$/ -lstdc++/" $P/lib/pkgconfig/libplacebo.pc
meson setup $B/mpv $S/mpv-0.37.0 $M $L -Ddefault_library=shared -Dgpl=false -Dcplayer=false -Dlibmpv=true -Dlua=disabled -Djavascript=disabled -Dlcms2=disabled -Dlibarchive=disabled -Dlibbluray=disabled -Drubberband=disabled -Duchardet=disabled -Dzimg=disabled -Djpeg=disabled -Dvulkan=disabled -Dshaderc=disabled -Dspirv-cross=disabled -Dd3d11=disabled -Ddirect3d=disabled -Dgl=enabled -Dplain-gl=enabled -Dgl-win32=disabled -Dgl-dxinterop=disabled -Degl-angle=disabled -Dwasapi=enabled -Diconv=enabled -Dzlib=enabled -Dmanpage-build=disabled -Dbuild-date=false -Dcplugins=disabled -Dd3d-hwaccel=enabled -Dcuda-hwaccel=disabled
ninja -C $B/mpv install
)

