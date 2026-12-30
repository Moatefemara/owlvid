#!/bin/bash
# Builds the playback engine OWLVID for Android uses (mpv and FFmpeg, LGPL parts only) with the Android NDK.
# deps/build.sh <empty work folder> <abi>        abi: arm64-v8a, armeabi-v7a or x86_64
# The result is <work folder>/out/<abi>: the shared libraries and their headers.
set -eo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
mkdir -p "$1"; ROOT="$(cd "$1" && pwd)"; ABI="$2"; API=24
NDK="${ANDROID_NDK_LATEST_HOME:-$ANDROID_NDK_HOME}"; TC="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
case $ABI in
  arm64-v8a)   T=aarch64-linux-android;   CPU=aarch64; FAM=aarch64; FF="--arch=aarch64" ;;
  armeabi-v7a) T=armv7a-linux-androideabi; CPU=armv7a; FAM=arm; FF="--arch=arm --cpu=armv7-a --enable-neon --enable-thumb" ;;
  x86_64)      T=x86_64-linux-android;    CPU=x86_64; FAM=x86_64; FF="--arch=x86_64" ;;
esac
H=${T/armv7a/arm}
S=$ROOT/src; B=$ROOT/build/$ABI; P=$ROOT/prefix/$ABI; O=$ROOT/out/$ABI
mkdir -p $S $B $P/lib/pkgconfig $P/include $O
export CC=$TC/$T$API-clang CXX=$TC/$T$API-clang++ AR=$TC/llvm-ar RANLIB=$TC/llvm-ranlib STRIP=$TC/llvm-strip NM=$TC/llvm-nm
export PKG_CONFIG_LIBDIR=$P/lib/pkgconfig PKG_CONFIG_PATH= CFLAGS="-O2 -fPIC" CXXFLAGS="-O2 -fPIC"
PAGE="-Wl,-z,max-page-size=16384"; export LDFLAGS="$PAGE"
J=$(nproc)

get() { [ -d $S/$1 ] || git clone -q --depth 1 -c advice.detachedHead=false ${4:-} -b $3 https://github.com/$2 $S/$1; }
get freetype freetype/freetype VER-2-13-3
get fribidi fribidi/fribidi v1.0.16
get harfbuzz harfbuzz/harfbuzz 10.4.0
get libass libass/libass 0.17.3
get dav1d videolan/dav1d 1.5.1
get ffmpeg FFmpeg/FFmpeg n7.1.1
python3 "$HERE/ffmpeg_stuck_decoder.py" $S/ffmpeg/libavcodec/mediacodecdec.c
get placebo haasn/libplacebo v7.349.0 --recurse-submodules
get mpv mpv-player/mpv v0.40.0
[ -d $S/lame ] || { curl -fsSL http://archive.ubuntu.com/ubuntu/pool/main/l/lame/lame_3.100.orig.tar.gz | tar xz -C $S; mv $S/lame-3.100 $S/lame; cp /usr/share/misc/config.{sub,guess} $S/lame/; }

cat > $B/cross.ini <<E
[binaries]
c = '$CC'
cpp = '$CXX'
ar = '$AR'
strip = '$STRIP'
nm = '$NM'
pkg-config = 'pkg-config'
[host_machine]
system = 'android'
cpu_family = '$FAM'
cpu = '$CPU'
endian = 'little'
[built-in options]
c_args = ['-I$P/include']
cpp_args = ['-I$P/include']
c_link_args = ['-L$P/lib', '$PAGE']
cpp_link_args = ['-L$P/lib', '$PAGE']
E
M="--cross-file $B/cross.ini --prefix $P --libdir lib --buildtype release -Ddefault_library=static"
step() { echo "=== $ABI $1"; }

step text
cmake -S $S/freetype -B $B/freetype -GNinja -DCMAKE_TOOLCHAIN_FILE=$NDK/build/cmake/android.toolchain.cmake -DANDROID_ABI=$ABI -DANDROID_PLATFORM=android-$API \
  -DCMAKE_INSTALL_PREFIX=$P -DCMAKE_INSTALL_LIBDIR=lib -DCMAKE_BUILD_TYPE=Release -DBUILD_SHARED_LIBS=OFF -DFT_DISABLE_HARFBUZZ=ON -DFT_DISABLE_BROTLI=ON -DFT_DISABLE_BZIP2=ON -DFT_DISABLE_PNG=ON -DFT_DISABLE_ZLIB=ON >$B/ft.log
ninja -C $B/freetype install >>$B/ft.log
meson setup $B/fribidi $S/fribidi $M -Ddocs=false -Dtests=false -Dbin=false >$B/fb.log; ninja -C $B/fribidi install >>$B/fb.log
meson setup $B/harfbuzz $S/harfbuzz $M -Dtests=disabled -Ddocs=disabled -Dutilities=disabled -Dglib=disabled -Dgobject=disabled -Dcairo=disabled -Dicu=disabled -Dfreetype=disabled >$B/hb.log
ninja -C $B/harfbuzz install >>$B/hb.log; sed -i '/^Libs:/s/$/ -lc++_static -lc++abi -lm/' $P/lib/pkgconfig/harfbuzz.pc
meson setup $B/libass $S/libass $M -Dfontconfig=disabled -Drequire-system-font-provider=false -Dlibunibreak=disabled $([ $ABI = x86_64 ] && echo -Dasm=disabled) >$B/ass.log || { tail -40 $B/ass.log; exit 1; }
ninja -C $B/libass install >>$B/ass.log

step dav1d
meson setup $B/dav1d $S/dav1d $M -Denable_tools=false -Denable_tests=false >$B/dav.log; ninja -C $B/dav1d install >>$B/dav.log

step lame
mkdir -p $B/lame; (cd $B/lame; $S/lame/configure --host=$H --prefix=$P --disable-shared --enable-static --disable-frontend --disable-decoder --disable-gtktest >log 2>&1; make -j$J install >>log 2>&1) || { tail -40 $B/lame/log; exit 1; }

step ffmpeg
mkdir -p $B/ffmpeg; cd $B/ffmpeg
[ $ABI = x86_64 ] && FF="$FF $(command -v nasm >/dev/null || echo --disable-x86asm)"
$S/ffmpeg/configure --prefix=$P --enable-cross-compile --target-os=android $FF --cc=$CC --cxx=$CXX --ar=$AR --ranlib=$RANLIB --strip=$STRIP --nm=$NM --pkg-config=pkg-config \
  --enable-shared --disable-static --disable-programs --disable-doc --disable-debug --disable-avdevice --disable-postproc --disable-network --disable-vulkan --disable-v4l2-m2m \
  --disable-encoders --enable-encoder=libmp3lame,mjpeg,png,aac --disable-muxers --enable-muxer=mp4,matroska,mp3,image2 \
  --enable-jni --enable-mediacodec --enable-libdav1d --enable-libmp3lame --enable-zlib \
  --extra-cflags="-I$P/include" --extra-ldflags="-L$P/lib $PAGE" >log 2>&1 || { tail -40 log ffbuild/config.log; exit 1; }
grep -E "^License" log
make -j$J >make.log 2>&1 || { tail -60 make.log; exit 1; }; make install >/dev/null 2>&1; cd $ROOT

step mpv
meson setup $B/placebo $S/placebo $M -Dvulkan=disabled -Dopengl=disabled -Dd3d11=disabled -Dglslang=disabled -Dshaderc=disabled -Dlcms=disabled -Ddovi=disabled -Dlibdovi=disabled -Dunwind=disabled -Dxxhash=disabled -Ddemos=false -Dtests=false >$B/pl.log || { tail -40 $B/pl.log; exit 1; }
ninja -C $B/placebo install >>$B/pl.log || { tail -40 $B/pl.log; exit 1; }; sed -i '/^Libs:/s/$/ -lc++_static -lc++abi -lm/' $P/lib/pkgconfig/libplacebo.pc
meson setup $B/mpv $S/mpv ${M/=static/=shared} --prefer-static -Dgpl=false -Dlibmpv=true -Dcplayer=false -Dlua=disabled -Djavascript=disabled -Diconv=disabled -Dvulkan=disabled -Dlcms2=disabled -Dlibarchive=disabled -Dlibbluray=disabled \
  -Drubberband=disabled -Duchardet=disabled -Dzimg=disabled -Djpeg=disabled -Dcplugins=disabled -Dmanpage-build=disabled -Dbuild-date=false -Degl-android=enabled -Dandroid-media-ndk=enabled -Dopensles=enabled >$B/mpv.log || { tail -60 $B/mpv.log; exit 1; }
ninja -C $B/mpv install >>$B/mpv.log || { tail -60 $B/mpv.log; exit 1; }

step pack
rm -rf $O; mkdir -p $O/lib $O/include
for l in avutil swresample swscale avcodec avformat avfilter mpv; do cp -L $P/lib/lib$l.so $O/lib/; $STRIP --strip-unneeded $O/lib/lib$l.so; done
cp -r $P/include/{libav*,libsw*,mpv} $O/include/
ls -l $O/lib; for f in $O/lib/*.so; do $TC/llvm-readelf -dl $f | grep -E "NEEDED|LOAD" ; done
