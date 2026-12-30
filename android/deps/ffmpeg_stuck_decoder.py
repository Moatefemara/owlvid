# FFmpeg waits for ever when the phone's decoder takes no data and gives no picture.
# Three seconds are enough: after that it is an error, and mpv goes on with the next way of decoding by itself.
import sys
f = sys.argv[1]; s = open(f).read()
if "stuck_since" in s: sys.exit()
def put(a, b):
    global s
    assert s.count(a) == 1, a
    s = s.replace(a, b)
put('#include "libavutil/pixfmt.h"\n', '#include "libavutil/pixfmt.h"\n#include "libavutil/time.h"\n')
put('    int use_ndk_codec;\n} MediaCodecH264DecContext;', '    int use_ndk_codec;\n\n    int64_t stuck_since;\n} MediaCodecH264DecContext;')
put('''                    ret == AVERROR(EAGAIN))
                    continue;
                return ret;
            }
''', '''                    ret == AVERROR(EAGAIN)) {
                    int64_t now = av_gettime_relative();
                    if (!s->stuck_since)
                        s->stuck_since = now;
                    if (now - s->stuck_since < 3000000) {
                        av_usleep(1000);
                        continue;
                    }
                    av_log(avctx, AV_LOG_ERROR, "The decoder is stuck\\n");
                    return AVERROR_EXTERNAL;
                }
                s->stuck_since = 0;
                return ret;
            }
            s->stuck_since = 0;
''')
open(f, "w").write(s)
