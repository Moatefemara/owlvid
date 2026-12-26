# Third-party notices

OWLVID includes one third-party library:

| Library | Version | File | Used for | License |
|---|---|---|---|---|
| jump3r (a Java port of LAME) | 1.0.5 | `app/libs/jump3r-1.0.5.jar` | Encoding extracted audio to MP3 | GNU LGPL 2.1 or later ([text](licenses/LGPL-2.1.txt)) |

The library is used unmodified and remains under its own license and copyright.
It is kept as a separate file, so it can be replaced with another version and the
app rebuilt from this source.

`app/src/main/java/javax/sound/sampled/AudioFormat.java` is a small stand-in class
that jump3r needs, because Android does not ship `javax.sound.sampled`.
