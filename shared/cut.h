// قص مقطع من الفيديو من غير ما الجودة تقل: الملف بيتنسخ زي ما هو، من غير إعادة ضغط.
// Shared by the Android app and the Windows version.
#ifndef OWL_CUT_H
#define OWL_CUT_H
#ifdef __cplusplus
extern "C" {
#endif
#include <libavformat/avformat.h>

enum { OWL_CUT_OK = 0, OWL_CUT_CANCELLED = 1, OWL_CUT_READ = -1, OWL_CUT_WRITE = -2, OWL_CUT_EMPTY = -3 };

// The container that can hold this file's picture and sound: "mp4" where every phone will open it, "mkv" otherwise.
const char *owl_cut_kind(AVFormatContext *in);

// Copies [from, to] seconds of an opened input. Give either pb or path for the output.
int owl_cut(AVFormatContext *in, AVIOContext *pb, const char *path, const char *kind, double from, double to,
            const volatile int *cancel, void (*progress)(void *, double), void *user);
#ifdef __cplusplus
}
#endif
#endif
