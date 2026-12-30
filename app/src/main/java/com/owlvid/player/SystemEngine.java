package com.owlvid.player;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.media.audiofx.BassBoost;
import android.media.audiofx.Equalizer;
import android.media.audiofx.LoudnessEnhancer;
import android.net.Uri;
import android.os.Build;
import android.view.Surface;

/** محرّك الموبايل نفسه: احتياطي للأجهزة أو الملفات اللي المحرّك الأساسي مقدرش عليها. */
final class SystemEngine extends Engine {
    private final Context ctx;
    private MediaPlayer mp;
    private boolean prepared, wantPlay;
    private long at;
    private float speed = 1f;
    private Surface surface;
    private Equalizer eq;
    private LoudnessEnhancer loud;
    private BassBoost bass;

    SystemEngine(Context c) { ctx = c; }

    @Override
    void open(Uri uri, long at, boolean play) {
        close();
        this.at = at;
        wantPlay = play;
        mp = new MediaPlayer();
        mp.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build());
        mp.setSurface(surface);
        mp.setOnPreparedListener(p -> {
            prepared = true;
            if (this.at > 0) seek(this.at, true);
            if (listener != null) listener.onReady();
            if (wantPlay) play();
        });
        mp.setOnVideoSizeChangedListener((p, w, h) -> { if (w > 0 && h > 0 && listener != null) listener.onSize(w, h); });
        mp.setOnCompletionListener(p -> { if (listener != null) listener.onEnded(); });
        mp.setOnErrorListener((p, what, extra) -> { prepared = false; if (listener != null) listener.onError(); return true; });
        mp.setOnInfoListener((p, what, extra) -> {
            if (listener == null) return false;
            if (what == MediaPlayer.MEDIA_INFO_BUFFERING_START) listener.onBuffering(true);
            else if (what == MediaPlayer.MEDIA_INFO_BUFFERING_END || what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) listener.onBuffering(false);
            return false;
        });
        try {
            mp.setDataSource(ctx, uri);
            mp.prepareAsync();
        } catch (Exception e) {
            if (listener != null) listener.onError();
        }
    }

    @Override
    void close() {
        try { if (eq != null) eq.release(); } catch (Throwable ignored) {}
        try { if (loud != null) loud.release(); } catch (Throwable ignored) {}
        try { if (bass != null) bass.release(); } catch (Throwable ignored) {}
        eq = null;
        loud = null;
        bass = null;
        if (mp != null) try { mp.release(); } catch (Exception ignored) {}
        mp = null;
        prepared = false;
    }

    @Override
    void surface(Surface s, int w, int h) {
        surface = s;
        if (mp != null) try { mp.setSurface(s); } catch (Exception ignored) {}
    }

    @Override
    void play() {
        wantPlay = true;
        if (!ready()) return;
        try {
            mp.start();
            speed(speed);
        } catch (IllegalStateException ignored) {}
        if (listener != null) listener.onState();
    }

    @Override
    void pause() {
        wantPlay = false;
        if (ready()) try { mp.pause(); } catch (IllegalStateException ignored) {}
        if (listener != null) listener.onState();
    }

    @Override boolean ready() { return mp != null && prepared; }

    @Override
    boolean playing() {
        try { return ready() && mp.isPlaying(); } catch (IllegalStateException e) { return false; }
    }

    @Override
    long position() {
        try { if (ready()) return mp.getCurrentPosition(); } catch (IllegalStateException ignored) {}
        return Math.max(0, at);
    }

    @Override
    long duration() {
        try { if (ready()) return Math.max(0, mp.getDuration()); } catch (IllegalStateException ignored) {}
        return 0;
    }

    @Override
    void seek(long ms, boolean exact) {
        if (!ready()) { at = ms; return; }
        try {
            if (Build.VERSION.SDK_INT >= 26) mp.seekTo(ms, exact ? MediaPlayer.SEEK_CLOSEST : MediaPlayer.SEEK_CLOSEST_SYNC);
            else mp.seekTo((int) ms);
        } catch (IllegalStateException ignored) {}
    }

    @Override
    void speed(float s) {
        speed = s;
        try {
            if (playing()) {
                PlaybackParams p = mp.getPlaybackParams();
                p.setSpeed(s);
                mp.setPlaybackParams(p);
            }
        } catch (Exception ignored) {}
    }

    @Override
    void audio(Media.AV av, float gain) {
        if (mp == null) return;
        float l = av.balance > 0 ? 1f - av.balance / 100f : 1f, r = av.balance < 0 ? 1f + av.balance / 100f : 1f;
        try { mp.setVolume(gain * l, gain * r); } catch (Exception ignored) {}
        int session;
        try { session = mp.getAudioSessionId(); } catch (Exception e) { return; }
        try {
            if (av.eqPreset > 0) {
                if (eq == null) eq = new Equalizer(0, session);
                float[] b = Media.EQ[av.eqPreset];
                short lo = eq.getBandLevelRange()[0], hi = eq.getBandLevelRange()[1];
                for (short i = 0; i < eq.getNumberOfBands(); i++) {
                    double octave = Math.log(eq.getCenterFreq(i) / 1000.0 / 31.0) / Math.log(2);
                    int k = (int) Math.max(0, Math.min(9, Math.round(octave)));
                    eq.setBandLevel(i, (short) Math.max(lo, Math.min(hi, b[k] * 100)));
                }
                eq.setEnabled(true);
            } else if (eq != null) eq.setEnabled(false);
        } catch (Throwable t) { eq = null; }
        try {
            int gainUp = av.boost * 12 + (av.night ? 500 : 0);
            if (gainUp > 0) {
                if (loud == null) loud = new LoudnessEnhancer(session);
                loud.setTargetGain(gainUp);
                loud.setEnabled(true);
            } else if (loud != null) loud.setEnabled(false);
        } catch (Throwable t) { loud = null; }
        try {
            if (av.bass > 0) {
                if (bass == null) bass = new BassBoost(0, session);
                if (bass.getStrengthSupported()) bass.setStrength((short) (av.bass * 10));
                bass.setEnabled(true);
            } else if (bass != null) bass.setEnabled(false);
        } catch (Throwable t) { bass = null; }
    }

    @Override void picture(Media.AV av) {}
    @Override boolean view(View v) { return false; }
}
