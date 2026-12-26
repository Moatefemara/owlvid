package com.owlvid.player;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.DialogInterface;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.MediaStore;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import de.sciss.jump3r.lowlevel.LameEncoder;

/**
 * استخراج صوت الفيديو وحفظه MP3 في Music/OWLVID.
 * فك الصوت بـ MediaCodec، والتحويل لـ MP3 بمكتبة jump3r (نسخة جافا من LAME).
 */
final class AudioExtractor {
    private AudioExtractor() {}

    static final int REQ_WRITE = 21;
    private static final int BITRATE = 192;
    private static Uri pendingUri;
    private static String pendingName;
    private static volatile boolean busy;

    /** يبدأ الاستخراج، ولو محتاج إذن تخزين (أندرويد 9 وأقدم) يطلبه الأول. */
    static void start(Activity a, Uri uri, String name) {
        if (busy) {
            Toast.makeText(a, "فيه استخراج شغّال دلوقتي، استنى لما يخلص", Toast.LENGTH_SHORT).show();
            return;
        }
        if (Build.VERSION.SDK_INT < 29
                && a.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            pendingUri = uri;
            pendingName = name;
            a.requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_WRITE);
            return;
        }
        run(a, uri, name);
    }

    /** يتنادى من onRequestPermissionsResult. */
    static void onPermission(Activity a, int code, int[] results) {
        if (code != REQ_WRITE || pendingUri == null) return;
        Uri u = pendingUri;
        String n = pendingName;
        pendingUri = null;
        pendingName = null;
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) run(a, u, n);
        else Toast.makeText(a, "من غير إذن التخزين مش هقدر أحفظ ملف الصوت", Toast.LENGTH_LONG).show();
    }

    // ---------- الواجهة ----------

    private static void run(final Activity a, final Uri uri, String name) {
        final Context app = a.getApplicationContext();
        final String fileName = cleanName(name) + ".mp3";
        final Handler main = new Handler(Looper.getMainLooper());
        final boolean[] cancel = {false};

        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        col.setPadding(Ui.dp(a, 22), Ui.dp(a, 8), Ui.dp(a, 22), Ui.dp(a, 4));
        final TextView label = Ui.text(a, "بجهّز الصوت…", 14, Ui.TEXT_2, Ui.REGULAR);
        col.addView(label);
        final ProgressBar bar = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        bar.setProgressTintList(ColorStateList.valueOf(Ui.SILVER));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(Ui.LEAD_LIGHT));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(a, 24));
        lp.topMargin = Ui.dp(a, 10);
        col.addView(bar, lp);

        final AlertDialog dialog = new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("استخراج الصوت MP3")
                .setView(col)
                .setCancelable(false)
                .setNegativeButton("وقّف", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        cancel[0] = true;
                    }
                })
                .create();
        dialog.show();

        busy = true;
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                PowerManager.WakeLock wl = null;
                try {
                    PowerManager pm = (PowerManager) app.getSystemService(Context.POWER_SERVICE);
                    wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "owlvid:extract");
                    wl.acquire(3 * 60 * 60 * 1000L);
                } catch (Throwable ignored) {
                }
                String error = null;
                String saved = null;
                try {
                    saved = extract(app, uri, fileName, cancel, new Progress() {
                        @Override
                        public void on(final float f, final String text) {
                            main.post(new Runnable() {
                                @Override
                                public void run() {
                                    bar.setProgress(Math.round(f * 1000));
                                    label.setText(text);
                                }
                            });
                        }
                    });
                } catch (NoAudio e) {
                    error = "الفيديو ده مفيهوش صوت";
                } catch (Throwable e) {
                    error = "مقدرتش أستخرج الصوت من الفيديو ده";
                } finally {
                    busy = false;
                    if (wl != null && wl.isHeld()) wl.release();
                }
                final String err = error, path = saved;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        String msg = cancel[0] ? "اتلغى الاستخراج"
                                : err != null ? err
                                : "اتحفظ في " + path;
                        if (!a.isFinishing() && !a.isDestroyed() && dialog.isShowing()) {
                            dialog.dismiss();
                            if (!cancel[0]) {
                                new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                                        .setTitle(err != null ? "حصلت مشكلة" : "الصوت جاهز")
                                        .setMessage(msg)
                                        .setPositiveButton("تمام", null)
                                        .show();
                                return;
                            }
                        }
                        Toast.makeText(app, msg, Toast.LENGTH_LONG).show();
                    }
                });
            }
        }, "owlvid-extract");
        t.setPriority(Thread.MIN_PRIORITY + 1);
        t.start();
    }

    private static String cleanName(String n) {
        if (n == null || n.isEmpty()) n = "OWLVID";
        int dot = n.lastIndexOf('.');
        if (dot > 0) n = n.substring(0, dot);
        n = n.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        return n.isEmpty() ? "OWLVID" : n;
    }

    // ---------- الشغل نفسه ----------

    interface Progress { void on(float fraction, String text); }

    static final class NoAudio extends Exception {}

    private static String extract(Context c, Uri uri, String fileName, boolean[] cancel, Progress progress) throws Exception {
        MediaExtractor ex = new MediaExtractor();
        MediaCodec dec = null;
        OutputStream out = null;
        Uri item = null;
        File file = null;
        LameEncoder lame = null;
        boolean ok = false;
        ContentResolver cr = c.getContentResolver();
        try {
            ex.setDataSource(c, uri, null);
            int track = -1;
            MediaFormat fmt = null;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat f = ex.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    track = i;
                    fmt = f;
                    break;
                }
            }
            if (track < 0) throw new NoAudio();
            ex.selectTrack(track);
            long durUs = fmt.containsKey(MediaFormat.KEY_DURATION) ? fmt.getLong(MediaFormat.KEY_DURATION) : 0;
            dec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME));
            dec.configure(fmt, null, null, 0);
            dec.start();

            // مكان الحفظ
            String shown;
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.Audio.Media.DISPLAY_NAME, fileName);
                v.put(MediaStore.Audio.Media.MIME_TYPE, "audio/mpeg");
                v.put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/OWLVID");
                v.put(MediaStore.Audio.Media.IS_PENDING, 1);
                item = cr.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), v);
                if (item == null) throw new IllegalStateException("insert");
                out = cr.openOutputStream(item);
                shown = "Music/OWLVID/" + fileName;
            } else {
                File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "OWLVID");
                if (!dir.exists() && !dir.mkdirs()) throw new IllegalStateException("mkdir");
                file = new File(dir, fileName);
                int k = 2;
                while (file.exists()) file = new File(dir, fileName.replace(".mp3", " (" + (k++) + ").mp3"));
                out = new FileOutputStream(file);
                shown = "Music/OWLVID/" + file.getName();
            }
            if (out == null) throw new IllegalStateException("stream");
            out = new java.io.BufferedOutputStream(out, 64 * 1024);

            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inDone = false, outDone = false;
            int channels = 0, rate = 0, pcmEncoding = AudioFormat.ENCODING_PCM_16BIT;
            byte[] pcm = new byte[0], mp3 = new byte[0];
            int chunk = 0;
            long lastReport = 0;

            while (!outDone) {
                if (cancel[0]) return null;
                if (!inDone) {
                    int ii = dec.dequeueInputBuffer(10000);
                    if (ii >= 0) {
                        ByteBuffer ib = dec.getInputBuffer(ii);
                        int n = ib == null ? -1 : ex.readSampleData(ib, 0);
                        if (n < 0) {
                            dec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inDone = true;
                        } else {
                            dec.queueInputBuffer(ii, 0, n, ex.getSampleTime(), 0);
                            ex.advance();
                        }
                    }
                }
                int oi = dec.dequeueOutputBuffer(info, 10000);
                if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat of = dec.getOutputFormat();
                    channels = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    rate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    if (Build.VERSION.SDK_INT >= 24 && of.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                        pcmEncoding = of.getInteger(MediaFormat.KEY_PCM_ENCODING);
                    }
                    continue;
                }
                if (oi < 0) continue;
                if (lame == null) {
                    if (channels == 0) {
                        MediaFormat of = dec.getOutputFormat();
                        channels = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                        rate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    }
                    int outCh = Math.min(2, Math.max(1, channels));
                    lame = new LameEncoder(new javax.sound.sampled.AudioFormat(rate, 16, outCh, true, false),
                            BITRATE, -1 /* تلقائي */, 7 /* سريع وجودة كويسة */, false);
                    chunk = lame.getPCMBufferSize();
                    mp3 = new byte[lame.getMP3BufferSize()];
                }
                ByteBuffer ob = dec.getOutputBuffer(oi);
                if (ob != null && info.size > 0) {
                    ob.position(info.offset);
                    ob.limit(info.offset + info.size);
                    int len = toPcm16(ob.slice().order(ByteOrder.nativeOrder()), info.size, channels, pcmEncoding, pcm);
                    if (len > pcm.length) {
                        pcm = new byte[len];
                        ob.position(info.offset);
                        len = toPcm16(ob.slice().order(ByteOrder.nativeOrder()), info.size, channels, pcmEncoding, pcm);
                    }
                    for (int off = 0; off < len; off += chunk) {
                        int n = Math.min(chunk, len - off);
                        int w = lame.encodeBuffer(pcm, off, n, mp3);
                        if (w > 0) out.write(mp3, 0, w);
                    }
                }
                if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true;
                dec.releaseOutputBuffer(oi, false);

                long now = System.currentTimeMillis();
                if (now - lastReport > 250 && durUs > 0) {
                    lastReport = now;
                    float f = Math.min(1f, info.presentationTimeUs / (float) durUs);
                    progress.on(f, "بحوّل الصوت لـ MP3…  " + Math.round(f * 100) + "%");
                }
            }
            if (lame != null) {
                int w = lame.encodeFinish(mp3);
                if (w > 0) out.write(mp3, 0, w);
            }
            out.flush();
            out.close();
            out = null;
            if (item != null) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.Audio.Media.IS_PENDING, 0);
                cr.update(item, v, null, null);
            }
            if (file != null) {
                MediaScannerConnection.scanFile(c, new String[]{file.getAbsolutePath()}, new String[]{"audio/mpeg"}, null);
            }
            ok = true;
            return shown;
        } finally {
            try { if (out != null) out.close(); } catch (Exception ignored) {}
            try { if (dec != null) { dec.stop(); dec.release(); } } catch (Exception ignored) {}
            try { ex.release(); } catch (Exception ignored) {}
            try { if (lame != null) lame.close(); } catch (Throwable ignored) {}
            if (!ok) {
                try { if (item != null) cr.delete(item, null, null); } catch (Exception ignored) {}
                try { if (file != null) file.delete(); } catch (Exception ignored) {}
            }
        }
    }

    /**
     * يحوّل خرج الـ decoder لـ PCM 16 بت little-endian، ولو فيه أكتر من قناتين ياخد أول اتنين.
     * بيرجّع عدد البايتات المطلوبة، ولو المصفوفة صغيرة مبيكتبش فيها.
     */
    private static int toPcm16(ByteBuffer src, int size, int channels, int encoding, byte[] dst) {
        int ch = Math.max(1, channels);
        int outCh = Math.min(2, ch);
        boolean isFloat = encoding == AudioFormat.ENCODING_PCM_FLOAT;
        int bytesPerSample = isFloat ? 4 : 2;
        int frames = size / (bytesPerSample * ch);
        int need = frames * outCh * 2;
        if (need > dst.length) return need;
        int o = 0;
        for (int fr = 0; fr < frames; fr++) {
            int base = fr * ch * bytesPerSample;
            for (int k = 0; k < outCh; k++) {
                int idx = base + k * bytesPerSample;
                short s;
                if (isFloat) {
                    float f = src.getFloat(idx);
                    f = Math.max(-1f, Math.min(1f, f));
                    s = (short) (f * 32767);
                } else {
                    s = src.getShort(idx);
                }
                dst[o++] = (byte) (s & 0xff);
                dst[o++] = (byte) ((s >> 8) & 0xff);
            }
        }
        return need;
    }
}
