# Third-party notices

OWLVID is © 2026 OWLEMAR, all rights reserved. The libraries it plays video with stay under their own licenses.

## Android app

Built from their official sources by [`android/deps/build.sh`](android/deps/build.sh) as separate shared libraries (the
`.so` files inside the app), so each can be replaced with another build of the same version. They are unmodified except
FFmpeg: since 30 December 2026 `libavcodec/mediacodecdec.c` is changed by
[`android/deps/ffmpeg_stuck_decoder.py`](android/deps/ffmpeg_stuck_decoder.py), so a decoder that hangs is reported as an error.

| Library | Version | Used for | License |
|---|---|---|---|
| mpv (libmpv) | 0.40.0 | Playback | LGPL 2.1 or later ([text](licenses/LGPL-2.1.txt)) |
| FFmpeg | 7.1.1 | Reading and decoding files | LGPL 2.1 or later |
| libplacebo | 7.349.0 | Drawing the picture | LGPL 2.1 or later |
| LAME | 3.100 | Writing MP3 | LGPL 2 or later |
| FriBidi | 1.0.16 | Arabic and other right-to-left subtitles | LGPL 2.1 or later |
| libass | 0.17.3 | Drawing subtitles | ISC |
| dav1d | 1.5.1 | AV1 video | BSD 2-Clause |
| HarfBuzz | 10.4.0 | Shaping text | MIT |
| FreeType | 2.13.3 | Drawing letters | FreeType License |
| IBM Plex Sans Arabic | | The app's typeface | SIL Open Font License 1.1 |

FFmpeg and mpv are built without any GPL or non-free part. The full texts are in
[`app/src/main/assets/licenses.txt`](app/src/main/assets/licenses.txt) and inside the app under "رخص المكتبات المستخدمة".

## Windows app

See [`windows/licenses`](windows/licenses).
