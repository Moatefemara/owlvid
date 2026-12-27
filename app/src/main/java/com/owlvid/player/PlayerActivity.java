package com.owlvid.player;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.app.PictureInPictureParams;
import android.app.RemoteAction;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.SurfaceTexture;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.media.audiofx.BassBoost;
import android.media.audiofx.Equalizer;
import android.media.audiofx.LoudnessEnhancer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Rational;
import android.view.DisplayCutout;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** المشغّل: إيماءات اللمس، القفل، السرعة، الترجمة، الأبعاد، الدوران، والصورة داخل الصورة. */
public class PlayerActivity extends Activity implements PlaybackService.Controller {
    static final String EXTRA_NAME = "name";
    private static final int REQ_SUBTITLE = 11;
    private static final String ACTION_PIP = "com.owlvid.player.PIP";
    private static final int PIP_REWIND = 1, PIP_TOGGLE = 2, PIP_FORWARD = 3;

    private static final int FIT = 0, FILL = 1, STRETCH = 2, R16_9 = 3, R4_3 = 4, ORIGINAL = 5;
    private static final String[] ASPECT_NAMES = {"ملائمة", "ملء الشاشة", "مط", "16:9", "4:3", "الحجم الأصلي"};
    private static final float[] SPEEDS = {0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f};

    private final Handler h = new Handler(Looper.getMainLooper());

    // التشغيل
    private MediaPlayer mp;
    private boolean prepared;
    private SurfaceTexture surfaceTexture;
    private Surface surface;
    private Uri uri;
    private String name;
    private List<Media.Video> playlist = new ArrayList<>();
    private int index;
    private long pendingSeek = -1;
    private boolean playWhenReady = true;
    private boolean completed;

    // التكرار وإعدادات الصوت والصورة
    private int repeat;
    private ImageView repeatBtn;
    private Media.AV av;
    private Equalizer eq;
    private LoudnessEnhancer loud;
    private BassBoost bass;
    private boolean ducked;

    // التشغيل في الخلفية
    private boolean bgAudio;      // الإعداد: كمّل الصوت لما أخرج أو أقفل الشاشة
    private boolean audioOnly;    // المستخدم اختار "صوت بس" دلوقتي
    private boolean resumed;
    private int videoW, videoH;
    private float speed = 1f;
    private boolean boosting;
    private boolean inPip;
    private boolean orientationChosen;

    // العرض
    private int aspect = FIT;
    private float zoom = 1f, panX, panY;

    // الترجمة
    private Subtitles subs;
    private long subOffset;
    private boolean subsVisible = true;

    // الإيماءات
    private boolean locked;
    private static final int NONE = 0, SEEK = 1, BRIGHT = 2, VOLUME = 3;
    private int dragMode = NONE;
    private long dragStartPos, dragTarget, lastLiveSeek;
    private float dragStartLevel;
    private boolean scaling;
    private int streakSide;
    private long streakUntil, streakTotal;
    private boolean tapConsumed;
    private float brightness = -1f; // من 0.01 لـ 1، وتحت الصفر يبقى تعتيم إضافي (عين البومة)

    // الواجهة
    private FrameLayout root;
    private TextureView texture;
    private View night;
    private TextView subtitleView;
    private OwlView loadingOwl;
    private FrameLayout controls;
    private LinearLayout topBar, bottomBar, centerBar;
    private TextView titleView, clockView, posView, durView, speedChip, aspectChip;
    private SeekBar seekBar;
    private ImageView playBtn, prevBtn, nextBtn;
    private ImageView unlockBtn;
    private LinearLayout hud;
    private ImageView hudIcon;
    private TextView hudText;
    private Bar hudBar;
    private TextView flashLeft, flashRight, boostPill, resumeChip;
    private LinearLayout errorPanel;
    private TextView errorText;
    private boolean controlsShown = true;
    private boolean userSeeking;

    private AudioManager audio;
    private boolean resumeOnFocus;
    private GestureDetector gestures;
    private ScaleGestureDetector scaler;
    private BroadcastReceiver pipReceiver;

    // ---------- دورة الحياة ----------

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        av = Media.av(this);
        repeat = Media.repeatMode(this);
        bgAudio = Media.bgAudio(this);
        Window w = getWindow();
        w.setStatusBarColor(Color.BLACK);
        w.setNavigationBarColor(Color.BLACK);
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            w.setAttributes(lp);
        }
        setContentView(build());
        applyPicture();
        hideSystemUi();
        registerReceiver(noisy, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
        if (Build.VERSION.SDK_INT >= 26 && pipSupported()) registerPipReceiver();
        if (state != null) {
            pendingSeek = state.getLong("pos", -1);
            playWhenReady = state.getBoolean("play", true);
            speed = state.getFloat("speed", 1f);
            aspect = state.getInt("aspect", FIT);
            orientationChosen = state.getBoolean("orient", false);
        }
        takeIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        // الضغط على إشعار التشغيل أو كارت شاشة القفل بيرجّع للمشغّل من غير فيديو جديد: نكمّل اللي شغّال
        if (intent.getData() == null && uri != null) return;
        setIntent(intent);
        savePosition();
        pendingSeek = -1;
        playWhenReady = true;
        orientationChosen = false;
        takeIntent(intent);
        openCurrent();
    }

    private void takeIntent(Intent i) {
        uri = i.getData();
        name = i.getStringExtra(EXTRA_NAME);
        if (uri == null) {
            finish();
            return;
        }
        if (name == null) name = Media.displayName(this, uri);
        playlist = new ArrayList<>(Media.Playlist.items);
        Media.Playlist.items = new ArrayList<>();
        index = -1;
        for (int k = 0; k < playlist.size(); k++) if (playlist.get(k).uri.equals(uri)) index = k;
        if (index < 0) {
            Media.Video v = new Media.Video();
            v.uri = uri;
            v.name = name;
            playlist = new ArrayList<>();
            playlist.add(v);
            index = 0;
        }
        titleView.setText(name);
        subs = null;
        subOffset = 0;
        subtitleView.setText("");
        updateNavButtons();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putLong("pos", currentPosition());
        out.putBoolean("play", isPlaying() || (mp == null && playWhenReady));
        out.putFloat("speed", speed);
        out.putInt("aspect", aspect);
        out.putBoolean("orient", orientationChosen);
    }

    @Override
    protected void onStart() {
        super.onStart();
        h.post(ticker);
        if (mp == null && surfaceTexture != null) openCurrent();
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        if (audioOnly) {
            audioOnly = false;
            updatePip();
        }
        if (isPlaying() && keepAlive()) ensureService();
    }

    @Override
    protected void onPause() {
        super.onPause();
        resumed = false;
        if (!isInPipNow() && isPlaying() && !keepAlive()) {
            playWhenReady = false;
            pause();
        }
        savePosition();
    }

    @Override
    protected void onStop() {
        super.onStop();
        // لو الشاشة اتقفلت والصورة داخل الصورة مفتوحة، النافذة لسه موجودة والمستخدم مقفلهاش
        boolean wasPip = inPip && screenOn();
        if (!wasPip && !isFinishing() && keepAlive() && mp != null && prepared) {
            // الصوت يكمّل في الخلفية، والخدمة ماسكة الإشعار وشاشة القفل
            savePosition();
            h.removeCallbacks(ticker);
            PlaybackService.refresh();
            return;
        }
        if (mp != null) {
            pendingSeek = currentPosition();
            if (inPip) playWhenReady = false;
        }
        savePosition();
        releasePlayer();
        h.removeCallbacks(ticker);
        if (wasPip) finishAndRemoveTask(); // المستخدم قفل نافذة الصورة داخل الصورة
    }

    private boolean screenOn() {
        android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
        return pm == null || pm.isInteractive();
    }

    @Override
    protected void onDestroy() {
        if (PlaybackService.controller == this) {
            PlaybackService.controller = null;
            PlaybackService.stop(this);
        }
        releasePlayer();
        try { unregisterReceiver(noisy); } catch (Exception ignored) {}
        if (pipReceiver != null) try { unregisterReceiver(pipReceiver); } catch (Exception ignored) {}
        abandonFocus();
        h.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) hideSystemUi();
    }

    @Override
    public void onBackPressed() {
        if (locked) {
            flashUnlock();
            showHud(GlyphDrawable.LOCK, "الشاشة مقفولة، دوس على القفل الأول", -1);
            return;
        }
        super.onBackPressed();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_HEADSETHOOK:
            case KeyEvent.KEYCODE_SPACE:
                togglePlay();
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_MEDIA_REWIND:
                seekBy(-10000);
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                seekBy(10000);
                return true;
            case KeyEvent.KEYCODE_MEDIA_NEXT:
                playIndex(index + 1);
                return true;
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
                playIndex(index - 1);
                return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    // ---------- المشغّل ----------

    private void openCurrent() {
        if (uri == null || (surfaceTexture == null && !(keepAlive() && !resumed))) return;
        releasePlayer();
        prepared = false;
        completed = false;
        errorPanel.setVisibility(View.GONE);
        loadingOwl.setVisibility(View.VISIBLE);
        loadingOwl.setAlive(true);
        updatePlayButton();
        mp = new MediaPlayer();
        mp.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                .build());
        mp.setSurface(surface);
        mp.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
            @Override
            public void onPrepared(MediaPlayer p) {
                onPlayerReady();
            }
        });
        mp.setOnVideoSizeChangedListener(new MediaPlayer.OnVideoSizeChangedListener() {
            @Override
            public void onVideoSizeChanged(MediaPlayer p, int width, int height) {
                if (width <= 0 || height <= 0) return;
                videoW = width;
                videoH = height;
                applyTransform();
                chooseOrientation();
                updatePip();
            }
        });
        mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
            @Override
            public void onCompletion(MediaPlayer p) {
                onEnded();
            }
        });
        mp.setOnErrorListener(new MediaPlayer.OnErrorListener() {
            @Override
            public boolean onError(MediaPlayer p, int what, int extra) {
                showError();
                return true;
            }
        });
        mp.setOnInfoListener(new MediaPlayer.OnInfoListener() {
            @Override
            public boolean onInfo(MediaPlayer p, int what, int extra) {
                if (what == MediaPlayer.MEDIA_INFO_BUFFERING_START) {
                    loadingOwl.setVisibility(View.VISIBLE);
                    loadingOwl.setAlive(true);
                } else if (what == MediaPlayer.MEDIA_INFO_BUFFERING_END
                        || what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) {
                    loadingOwl.setAlive(false);
                    loadingOwl.setVisibility(View.GONE);
                }
                return false;
            }
        });
        try {
            mp.setDataSource(this, uri);
            mp.prepareAsync();
        } catch (Exception e) {
            showError();
        }
        if (subs == null) tryAutoSubtitles();
    }

    private void onPlayerReady() {
        prepared = true;
        loadingOwl.setAlive(false);
        loadingOwl.setVisibility(View.GONE);
        long dur = duration();
        seekBar.setMax((int) Math.max(1, dur));
        durView.setText(Ui.time(dur));
        long saved = Media.position(this, uri);
        if (pendingSeek > 0) {
            seekTo(pendingSeek, true);
        } else if (saved > 5000 && (dur <= 0 || saved < dur - 5000)) {
            seekTo(saved, true);
            showResumeChip(saved);
        }
        pendingSeek = -1;
        if (videoW == 0) {
            videoW = mp.getVideoWidth();
            videoH = mp.getVideoHeight();
        }
        applyTransform();
        chooseOrientation();
        applyAudio();
        if (playWhenReady) play();
        else updatePlayButton();
        showControls();
        updatePip();
    }

    private void releasePlayer() {
        releaseEffects();
        if (mp != null) {
            try { mp.release(); } catch (Exception ignored) {}
            mp = null;
        }
        prepared = false;
        boosting = false;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private boolean isPlaying() {
        try {
            return mp != null && prepared && mp.isPlaying();
        } catch (IllegalStateException e) {
            return false;
        }
    }

    private long currentPosition() {
        try {
            if (mp != null && prepared) return mp.getCurrentPosition();
        } catch (IllegalStateException ignored) {}
        return pendingSeek > 0 ? pendingSeek : 0;
    }

    private long duration() {
        try {
            if (mp != null && prepared) return Math.max(0, mp.getDuration());
        } catch (IllegalStateException ignored) {}
        return 0;
    }

    private void play() {
        if (mp == null || !prepared) {
            playWhenReady = true;
            return;
        }
        if (completed) {
            completed = false;
            seekTo(0, true);
        }
        requestFocus();
        try {
            mp.start();
            applySpeed(boosting ? 2f : speed);
        } catch (IllegalStateException e) {
            return;
        }
        playWhenReady = true;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (keepAlive()) ensureService();
        updatePlayButton();
        scheduleHide();
        updatePip();
    }

    private void pause() {
        if (mp != null && prepared) {
            try { mp.pause(); } catch (IllegalStateException ignored) {}
        }
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        updatePlayButton();
        savePosition();
        updatePip();
    }

    private void togglePlay() {
        if (isPlaying()) {
            playWhenReady = false;
            pause();
            showControls();
            h.removeCallbacks(hideControls);
        } else {
            play();
        }
    }

    private void applySpeed(float s) {
        if (mp == null || !prepared || Build.VERSION.SDK_INT < 23) return;
        try {
            if (mp.isPlaying()) {
                PlaybackParams p = mp.getPlaybackParams();
                p.setSpeed(s);
                mp.setPlaybackParams(p);
            }
        } catch (Exception ignored) {}
    }

    private void seekTo(long ms, boolean exact) {
        if (mp == null || !prepared) {
            pendingSeek = ms;
            return;
        }
        long d = duration();
        if (d > 0) ms = Math.max(0, Math.min(ms, d - 200));
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                mp.seekTo(ms, exact ? MediaPlayer.SEEK_CLOSEST : MediaPlayer.SEEK_CLOSEST_SYNC);
            } else {
                mp.seekTo((int) ms);
            }
        } catch (IllegalStateException ignored) {}
        completed = false;
        updateProgress(ms);
    }

    private void seekBy(long delta) {
        seekTo(currentPosition() + delta, true);
    }

    private void onEnded() {
        completed = true;
        Media.savePosition(this, uri, name, duration(), duration());
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        boolean single = playlist.size() <= 1;
        if (repeat == Media.REPEAT_ONE || (repeat == Media.REPEAT_ALL && single)) {
            completed = false;
            seekTo(0, true);
            play();
            return;
        }
        if (repeat == Media.REPEAT_ALL && index + 1 >= playlist.size()) {
            showHud(GlyphDrawable.REPEAT, "من الأول: " + playlist.get(0).name, -1);
            playIndex(0);
            return;
        }
        if (index + 1 < playlist.size() && (!inPip || repeat == Media.REPEAT_ALL)) {
            showHud(GlyphDrawable.NEXT, "التالي: " + playlist.get(index + 1).name, -1);
            playIndex(index + 1);
        } else {
            updatePlayButton();
            showControls();
            h.removeCallbacks(hideControls);
            updatePip();
        }
    }

    private void playIndex(int i) {
        if (i < 0 || i >= playlist.size() || i == index) return;
        savePosition();
        index = i;
        Media.Video v = playlist.get(i);
        uri = v.uri;
        name = v.name;
        titleView.setText(name);
        subs = null;
        subOffset = 0;
        subtitleView.setText("");
        pendingSeek = -1;
        playWhenReady = true;
        videoW = videoH = 0;
        zoom = 1;
        panX = panY = 0;
        updateNavButtons();
        openCurrent();
    }

    private void savePosition() {
        if (uri == null || mp == null || !prepared) return;
        Media.savePosition(this, uri, name, currentPosition(), duration());
    }

    private void showError() {
        releasePlayer();
        loadingOwl.setAlive(false);
        loadingOwl.setVisibility(View.GONE);
        errorPanel.setVisibility(View.VISIBLE);
        errorText.setText("مش قادر أشغّل الفيديو ده\nممكن يكون الملف بايظ أو صيغته مش مدعومة على الجهاز");
        showControls();
    }

    // ---------- الصوت ----------

    private final AudioManager.OnAudioFocusChangeListener focus = new AudioManager.OnAudioFocusChangeListener() {
        @Override
        public void onAudioFocusChange(int change) {
            if (mp == null) return;
            switch (change) {
                case AudioManager.AUDIOFOCUS_LOSS:
                    resumeOnFocus = false;
                    playWhenReady = false;
                    pause();
                    break;
                case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT:
                    resumeOnFocus = isPlaying();
                    pause();
                    break;
                case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK:
                    ducked = true;
                    applyVolume();
                    break;
                case AudioManager.AUDIOFOCUS_GAIN:
                    ducked = false;
                    applyVolume();
                    if (resumeOnFocus) play();
                    resumeOnFocus = false;
                    break;
            }
        }
    };

    @SuppressWarnings("deprecation")
    private void requestFocus() {
        audio.requestAudioFocus(focus, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
    }

    @SuppressWarnings("deprecation")
    private void abandonFocus() {
        audio.abandonAudioFocus(focus);
    }

    private final BroadcastReceiver noisy = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            if (isPlaying()) {
                playWhenReady = false;
                pause();
                showControls();
            }
        }
    };

    // ---------- الواجهة ----------

    private View build() {
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_LTR); // أزرار التشغيل والشريط دايمًا من الشمال لليمين

        texture = new TextureView(this);
        texture.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override
            public void onSurfaceTextureAvailable(SurfaceTexture st, int w, int hh) {
                surfaceTexture = st;
                surface = new Surface(st);
                if (mp != null && prepared) {
                    // راجع من الخلفية: نرجّع الصورة على نفس المشغّل
                    try { mp.setSurface(surface); } catch (Exception e) { openCurrent(); }
                    applyTransform();
                } else {
                    openCurrent();
                }
            }
            @Override
            public void onSurfaceTextureSizeChanged(SurfaceTexture st, int w, int hh) {
                applyTransform();
            }
            @Override
            public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
                if (mp != null && prepared && keepAlive() && !isFinishing()) {
                    // الصورة راحت بس الصوت يكمّل
                    try { mp.setSurface(null); } catch (Exception ignored) {}
                    if (surface != null) surface.release();
                    surface = null;
                    surfaceTexture = null;
                    return true;
                }
                if (mp != null) pendingSeek = currentPosition();
                releasePlayer();
                if (surface != null) surface.release();
                surface = null;
                surfaceTexture = null;
                return true;
            }
            @Override public void onSurfaceTextureUpdated(SurfaceTexture st) {}
        });
        root.addView(texture, match());

        night = new View(this);
        night.setBackgroundColor(Color.BLACK);
        night.setAlpha(0f);
        root.addView(night, match());

        subtitleView = Ui.text(this, "", Media.subtitleSize(this), Color.WHITE, Ui.MEDIUM);
        subtitleView.setGravity(Gravity.CENTER);
        subtitleView.setShadowLayer(6, 0, 2, Color.BLACK);
        subtitleView.setBackground(Ui.round(0x66000000, dp(6)));
        subtitleView.setPadding(dp(8), dp(2), dp(8), dp(3));
        subtitleView.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        subtitleView.setVisibility(View.GONE);
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        slp.setMargins(dp(24), 0, dp(24), dp(28));
        root.addView(subtitleView, slp);

        // طبقة الإيماءات
        View gestureLayer = new View(this);
        setupGestures(gestureLayer);
        root.addView(gestureLayer, match());

        loadingOwl = new OwlView(this);
        loadingOwl.setShowPlay(false);
        root.addView(loadingOwl, new FrameLayout.LayoutParams(dp(96), dp(96), Gravity.CENTER));

        flashLeft = flash(GlyphDrawable.REWIND);
        flashRight = flash(GlyphDrawable.FORWARD);
        FrameLayout.LayoutParams fl = new FrameLayout.LayoutParams(dp(110), dp(110), Gravity.CENTER_VERTICAL | Gravity.LEFT);
        fl.leftMargin = dp(36);
        root.addView(flashLeft, fl);
        FrameLayout.LayoutParams fr = new FrameLayout.LayoutParams(dp(110), dp(110), Gravity.CENTER_VERTICAL | Gravity.RIGHT);
        fr.rightMargin = dp(36);
        root.addView(flashRight, fr);

        controls = new FrameLayout(this);
        buildControls();
        root.addView(controls, match());

        hud = new LinearLayout(this);
        hud.setOrientation(LinearLayout.VERTICAL);
        hud.setGravity(Gravity.CENTER);
        hud.setPadding(dp(20), dp(14), dp(20), dp(14));
        hud.setBackground(Ui.round(0xD0151618, dp(18)));
        hudIcon = new ImageView(this);
        hud.addView(hudIcon, new LinearLayout.LayoutParams(dp(30), dp(30)));
        hudText = Ui.text(this, "", 15, Ui.TEXT, Ui.MEDIUM);
        hudText.setGravity(Gravity.CENTER);
        hudText.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        LinearLayout.LayoutParams htp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        htp.topMargin = dp(6);
        hud.addView(hudText, htp);
        hudBar = new Bar(this);
        LinearLayout.LayoutParams hbp = new LinearLayout.LayoutParams(dp(150), dp(4));
        hbp.topMargin = dp(10);
        hud.addView(hudBar, hbp);
        hud.setVisibility(View.GONE);
        root.addView(hud, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        boostPill = Ui.text(this, "2× ⏩  سرعة مضاعفة", 13, Ui.BG, Ui.MEDIUM);
        boostPill.setBackground(Ui.round(Ui.SILVER, dp(16)));
        boostPill.setPadding(dp(14), dp(6), dp(14), dp(6));
        boostPill.setVisibility(View.GONE);
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        bp.topMargin = dp(70);
        root.addView(boostPill, bp);

        unlockBtn = new ImageView(this);
        unlockBtn.setImageDrawable(new GlyphDrawable(GlyphDrawable.LOCK, Ui.BG));
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(Ui.SILVER);
        unlockBtn.setBackground(circle);
        unlockBtn.setPadding(dp(13), dp(13), dp(13), dp(13));
        unlockBtn.setVisibility(View.GONE);
        unlockBtn.setContentDescription("فتح القفل");
        unlockBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                locked = false;
                unlockBtn.setVisibility(View.GONE);
                showHud(GlyphDrawable.UNLOCK, "اتفتح القفل", -1);
                showControls();
            }
        });
        FrameLayout.LayoutParams ulp = new FrameLayout.LayoutParams(dp(54), dp(54), Gravity.CENTER_VERTICAL | Gravity.LEFT);
        ulp.leftMargin = dp(28);
        root.addView(unlockBtn, ulp);

        resumeChip = Ui.text(this, "", 13, Ui.TEXT, Ui.MEDIUM);
        resumeChip.setBackground(Ui.ripple(Ui.stroke(0xE0151618, Ui.LEAD_LIGHT, dp(1), dp(18)), dp(18)));
        resumeChip.setPadding(dp(14), dp(8), dp(14), dp(8));
        resumeChip.setVisibility(View.GONE);
        resumeChip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                seekTo(0, true);
                resumeChip.setVisibility(View.GONE);
                showHud(GlyphDrawable.REPLAY, "من الأول", -1);
            }
        });
        FrameLayout.LayoutParams rlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.LEFT);
        rlp.setMargins(dp(20), 0, 0, dp(120));
        root.addView(resumeChip, rlp);

        errorPanel = new LinearLayout(this);
        errorPanel.setOrientation(LinearLayout.VERTICAL);
        errorPanel.setGravity(Gravity.CENTER);
        errorPanel.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        OwlView sadOwl = new OwlView(this);
        errorPanel.addView(sadOwl, new LinearLayout.LayoutParams(dp(110), dp(110)));
        errorText = Ui.text(this, "", 15, Ui.TEXT_2, Ui.REGULAR);
        errorText.setGravity(Gravity.CENTER);
        errorText.setLineSpacing(0, 1.25f);
        LinearLayout.LayoutParams etp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        etp.topMargin = dp(14);
        errorPanel.addView(errorText, etp);
        TextView back = Ui.text(this, "رجوع", 15, Ui.BG, Ui.MEDIUM);
        back.setPadding(dp(26), dp(10), dp(26), dp(10));
        back.setBackground(Ui.ripple(Ui.round(Ui.SILVER, dp(22)), dp(22)));
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        LinearLayout.LayoutParams ebp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ebp.topMargin = dp(18);
        errorPanel.addView(back, ebp);
        errorPanel.setBackgroundColor(Color.BLACK);
        errorPanel.setVisibility(View.GONE);
        root.addView(errorPanel, match());

        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int l = 0, t = 0, r = 0, b = 0;
                if (Build.VERSION.SDK_INT >= 28) {
                    DisplayCutout cut = insets.getDisplayCutout();
                    if (cut != null) {
                        l = cut.getSafeInsetLeft();
                        t = cut.getSafeInsetTop();
                        r = cut.getSafeInsetRight();
                        b = cut.getSafeInsetBottom();
                    }
                }
                controls.setPadding(l, t, r, b);
                // مكان الكاميرا بيزق الأزرار لناحية: نرجّع أزرار النص لنص الشاشة بالظبط
                centerBar.setTranslationX((r - l) / 2f);
                centerBar.setTranslationY((b - t) / 2f);
                return insets;
            }
        });
        return root;
    }

    private void buildControls() {
        // الشريط العلوي
        topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(6), dp(8), dp(6), dp(24));
        topBar.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xB0000000, 0x00000000}));
        ImageView back = Ui.iconButton(this, GlyphDrawable.BACK, 44, 10, Color.WHITE);
        back.setContentDescription("رجوع");
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        topBar.addView(back, new LinearLayout.LayoutParams(dp(44), dp(44)));
        titleView = Ui.text(this, "", 15.5f, Color.WHITE, Ui.MEDIUM);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        titleView.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        titleView.setPadding(dp(6), 0, dp(6), 0);
        topBar.addView(titleView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        clockView = Ui.text(this, "", 13, Ui.TEXT_2, Ui.MEDIUM);
        clockView.setPadding(dp(4), 0, dp(8), 0);
        topBar.addView(clockView);
        final ImageView more = topButton(GlyphDrawable.MORE, "المزيد", null);
        more.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                moreMenu(more);
            }
        });
        topBar.addView(more);
        topBar.addView(topButton(GlyphDrawable.SUBTITLES, "الترجمة", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                subtitleMenu();
            }
        }));
        topBar.addView(topButton(GlyphDrawable.ROTATE, "تدوير الشاشة", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                rotate();
            }
        }));
        if (pipSupported()) {
            topBar.addView(topButton(GlyphDrawable.PIP, "صورة داخل صورة", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    enterPip();
                }
            }));
        }
        controls.addView(topBar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        // أزرار النص
        LinearLayout center = centerBar = new LinearLayout(this);
        center.setOrientation(LinearLayout.HORIZONTAL);
        center.setGravity(Gravity.CENTER);
        prevBtn = Ui.iconButton(this, GlyphDrawable.PREV, 52, 13, Color.WHITE);
        prevBtn.setContentDescription("السابق");
        prevBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (currentPosition() > 5000) seekTo(0, true);
                else playIndex(index - 1);
            }
        });
        ImageView rew = Ui.iconButton(this, GlyphDrawable.REWIND, 52, 11, Color.WHITE);
        rew.setContentDescription("رجوع 10 ثواني");
        rew.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                seekBy(-10000);
                scheduleHide();
            }
        });
        playBtn = new ImageView(this);
        GradientDrawable pc = new GradientDrawable();
        pc.setShape(GradientDrawable.OVAL);
        pc.setColor(0x55000000);
        pc.setStroke(dp(1), 0x55FFFFFF);
        playBtn.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), pc, null));
        playBtn.setPadding(dp(18), dp(18), dp(18), dp(18));
        playBtn.setContentDescription("تشغيل/إيقاف");
        playBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                togglePlay();
            }
        });
        ImageView fwd = Ui.iconButton(this, GlyphDrawable.FORWARD, 52, 11, Color.WHITE);
        fwd.setContentDescription("قدّام 10 ثواني");
        fwd.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                seekBy(10000);
                scheduleHide();
            }
        });
        nextBtn = Ui.iconButton(this, GlyphDrawable.NEXT, 52, 13, Color.WHITE);
        nextBtn.setContentDescription("التالي");
        nextBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                playIndex(index + 1);
            }
        });
        center.addView(prevBtn, sq(52, 10));
        center.addView(rew, sq(52, 10));
        center.addView(playBtn, sq(76, 14));
        center.addView(fwd, sq(52, 10));
        center.addView(nextBtn, sq(52, 10));
        controls.addView(center, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        // الشريط السفلي
        bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.VERTICAL);
        bottomBar.setPadding(dp(12), dp(28), dp(12), dp(10));
        bottomBar.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xC0000000, 0x00000000}));
        LinearLayout seekRow = new LinearLayout(this);
        seekRow.setGravity(Gravity.CENTER_VERTICAL);
        posView = Ui.text(this, "00:00", 13, Color.WHITE, Ui.MEDIUM);
        durView = Ui.text(this, "00:00", 13, Ui.TEXT_2, Ui.MEDIUM);
        seekBar = new SeekBar(this);
        seekBar.setProgressTintList(ColorStateList.valueOf(Ui.SILVER));
        seekBar.setProgressBackgroundTintList(ColorStateList.valueOf(Ui.LEAD_LIGHT));
        seekBar.setThumbTintList(ColorStateList.valueOf(Color.WHITE));
        seekBar.setSecondaryProgressTintList(ColorStateList.valueOf(Ui.GREY));
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                if (fromUser) {
                    posView.setText(Ui.time(p));
                    long now = SystemClock.uptimeMillis();
                    if (now - lastLiveSeek > 250) {
                        lastLiveSeek = now;
                        seekTo(p, false);
                    }
                }
            }
            @Override
            public void onStartTrackingTouch(SeekBar s) {
                userSeeking = true;
                h.removeCallbacks(hideControls);
            }
            @Override
            public void onStopTrackingTouch(SeekBar s) {
                userSeeking = false;
                seekTo(s.getProgress(), true);
                scheduleHide();
            }
        });
        seekRow.addView(posView);
        seekRow.addView(seekBar, new LinearLayout.LayoutParams(0, dp(36), 1));
        seekRow.addView(durView);
        bottomBar.addView(seekRow);

        LinearLayout tools = new LinearLayout(this);
        tools.setGravity(Gravity.CENTER_VERTICAL);
        ImageView lock = Ui.iconButton(this, GlyphDrawable.UNLOCK, 42, 10, Color.WHITE);
        lock.setContentDescription("قفل الشاشة");
        lock.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                lockScreen();
            }
        });
        tools.addView(lock, new LinearLayout.LayoutParams(dp(42), dp(42)));
        repeatBtn = Ui.iconButton(this, GlyphDrawable.REPEAT_OFF, 42, 9, Color.WHITE);
        repeatBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                cycleRepeat();
            }
        });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(dp(42), dp(42));
        rlp.leftMargin = dp(4);
        tools.addView(repeatBtn, rlp);
        updateRepeatButton();
        View spacer = new View(this);
        tools.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1));
        speedChip = chip("1×", GlyphDrawable.SPEED);
        speedChip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                speedDialog();
            }
        });
        tools.addView(speedChip);
        aspectChip = chip(ASPECT_NAMES[aspect], GlyphDrawable.ASPECT);
        aspectChip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                cycleAspect();
            }
        });
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.leftMargin = dp(8);
        tools.addView(aspectChip, alp);
        bottomBar.addView(tools);
        controls.addView(bottomBar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        updatePlayButton();
    }

    private TextView chip(String label, int glyph) {
        TextView t = Ui.text(this, label, 13, Color.WHITE, Ui.MEDIUM);
        GlyphDrawable g = new GlyphDrawable(glyph, Color.WHITE);
        g.setBounds(0, 0, dp(16), dp(16));
        t.setCompoundDrawables(g, null, null, null);
        t.setCompoundDrawablePadding(dp(6));
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(dp(12), dp(7), dp(12), dp(7));
        t.setBackground(Ui.ripple(Ui.stroke(0x40000000, 0x60FFFFFF, dp(1), dp(16)), dp(16)));
        return t;
    }

    private ImageView topButton(int glyph, String desc, View.OnClickListener l) {
        ImageView b = Ui.iconButton(this, glyph, 44, 10, Color.WHITE);
        b.setContentDescription(desc);
        b.setOnClickListener(l);
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(44)));
        return b;
    }

    private TextView flash(int glyph) {
        TextView t = Ui.text(this, "", 14, Color.WHITE, Ui.MEDIUM);
        GlyphDrawable g = new GlyphDrawable(glyph, Color.WHITE);
        g.setBounds(0, 0, dp(34), dp(34));
        t.setCompoundDrawables(null, g, null, null);
        t.setCompoundDrawablePadding(dp(4));
        t.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(0x44FFFFFF);
        t.setBackground(bg);
        t.setAlpha(0f);
        return t;
    }

    private void updatePlayButton() {
        if (playBtn == null) return;
        int g = completed ? GlyphDrawable.REPLAY : (isPlaying() ? GlyphDrawable.PAUSE : GlyphDrawable.PLAY);
        playBtn.setImageDrawable(new GlyphDrawable(g, Color.WHITE));
        PlaybackService.refresh();
    }

    private void updateNavButtons() {
        if (prevBtn == null) return;
        prevBtn.setAlpha(1f);
        nextBtn.setAlpha(index + 1 < playlist.size() ? 1f : 0.35f);
        nextBtn.setEnabled(index + 1 < playlist.size());
    }

    private final Runnable hideControls = new Runnable() {
        @Override
        public void run() {
            if (isPlaying() && !userSeeking) setControlsVisible(false);
        }
    };

    private void scheduleHide() {
        h.removeCallbacks(hideControls);
        h.postDelayed(hideControls, 3500);
    }

    private void showControls() {
        if (locked || inPip) return;
        setControlsVisible(true);
        scheduleHide();
    }

    private void setControlsVisible(boolean show) {
        controlsShown = show;
        controls.animate().cancel();
        if (show) {
            controls.setVisibility(View.VISIBLE);
            controls.animate().alpha(1f).setDuration(160).start();
        } else {
            controls.animate().alpha(0f).setDuration(220).withEndAction(new Runnable() {
                @Override
                public void run() {
                    if (!controlsShown) controls.setVisibility(View.GONE);
                }
            }).start();
            resumeChip.setVisibility(View.GONE);
        }
        // الترجمة تطلع لفوق لما الشريط السفلي ظاهر
        subtitleView.animate().translationY(show ? -dp(96) : 0).setDuration(200).start();
    }

    private void toggleControls() {
        if (controlsShown) setControlsVisible(false);
        else showControls();
    }

    private void lockScreen() {
        locked = true;
        setControlsVisible(false);
        showHud(GlyphDrawable.LOCK, "الشاشة اتقفلت\nالمس الشاشة عشان يظهر زرار الفتح", -1);
        flashUnlock();
    }

    private void flashUnlock() {
        unlockBtn.setVisibility(View.VISIBLE);
        h.removeCallbacks(hideUnlock);
        h.postDelayed(hideUnlock, 2500);
    }

    private final Runnable hideUnlock = new Runnable() {
        @Override
        public void run() {
            unlockBtn.setVisibility(View.GONE);
        }
    };

    private void showResumeChip(long pos) {
        resumeChip.setText("كمّلت من " + Ui.time(pos) + "  ·  ابدأ من الأول");
        resumeChip.setVisibility(View.VISIBLE);
        h.postDelayed(new Runnable() {
            @Override
            public void run() {
                resumeChip.setVisibility(View.GONE);
            }
        }, 6000);
    }

    // ---------- العداد ----------

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (!userSeeking && dragMode != SEEK) updateProgress(currentPosition());
            updateSubtitle();
            clockView.setText(android.text.format.DateFormat.getTimeFormat(PlayerActivity.this).format(new Date()));
            h.postDelayed(this, 200);
        }
    };

    private void updateProgress(long pos) {
        if (!prepared) return;
        seekBar.setProgress((int) pos);
        posView.setText(Ui.time(pos));
    }

    private void updateSubtitle() {
        if (subs == null || !subsVisible || mp == null || !prepared) {
            if (subtitleView.getVisibility() != View.GONE) subtitleView.setVisibility(View.GONE);
            return;
        }
        CharSequence t = subs.at(currentPosition() - subOffset);
        if (t == null) {
            subtitleView.setVisibility(View.GONE);
        } else {
            if (!TextUtils.equals(t, subtitleView.getText())) subtitleView.setText(t);
            subtitleView.setVisibility(View.VISIBLE);
        }
    }

    // ---------- الإيماءات ----------

    private void setupGestures(View layer) {
        final int edge = dp(40);
        gestures = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                tapConsumed = false;
                return true;
            }

            @Override
            public boolean onSingleTapUp(MotionEvent e) {
                if (locked) return false;
                int side = side(e.getX());
                if (streakSide != 0 && side == streakSide && SystemClock.uptimeMillis() < streakUntil) {
                    tapSeek(side);
                    tapConsumed = true;
                    return true;
                }
                return false;
            }

            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                if (tapConsumed) return true;
                if (locked) {
                    flashUnlock();
                    return true;
                }
                toggleControls();
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                if (locked) return true;
                int side = side(e.getX());
                if (side == 0) {
                    togglePlay();
                    showHud(isPlaying() ? GlyphDrawable.PLAY : GlyphDrawable.PAUSE, isPlaying() ? "تشغيل" : "إيقاف مؤقت", -1);
                } else {
                    if (streakSide != side || SystemClock.uptimeMillis() > streakUntil) streakTotal = 0;
                    tapSeek(side);
                }
                tapConsumed = true;
                return true;
            }

            @Override
            public void onLongPress(MotionEvent e) {
                if (locked || scaling || !isPlaying()) return;
                boosting = true;
                applySpeed(2f);
                boostPill.setVisibility(View.VISIBLE);
            }

            @Override
            public boolean onScroll(MotionEvent e1, MotionEvent e2, float dx, float dy) {
                if (locked || scaling || e1 == null || e2.getPointerCount() > 1 || !prepared) return false;
                if (e1.getY() < edge || e1.getY() > root.getHeight() - edge) return false;
                float tx = e2.getX() - e1.getX(), ty = e2.getY() - e1.getY();
                if (dragMode == NONE) {
                    if (Math.abs(tx) < dp(12) && Math.abs(ty) < dp(12)) return false;
                    if (Math.abs(tx) > Math.abs(ty)) {
                        dragMode = SEEK;
                        dragStartPos = currentPosition();
                    } else if (e1.getX() < root.getWidth() / 2f) {
                        dragMode = BRIGHT;
                        dragStartLevel = currentBrightnessLevel();
                    } else {
                        dragMode = VOLUME;
                        dragStartLevel = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
                                / (float) audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                    }
                    h.removeCallbacks(hideControls);
                    if (dragMode != SEEK) setControlsVisible(false);
                }
                float height = root.getHeight() * 0.6f;
                switch (dragMode) {
                    case SEEK: {
                        long d = duration();
                        long range = Math.max(60000, Math.min(d / 2, 300000));
                        long delta = (long) (tx / root.getWidth() * range);
                        dragTarget = Math.max(0, Math.min(d, dragStartPos + delta));
                        showHud(GlyphDrawable.SEEK, Ui.signedTime(dragTarget - dragStartPos)
                                + "\n" + Ui.time(dragTarget) + " / " + Ui.time(d), d > 0 ? dragTarget / (float) d : -1);
                        updateProgress(dragTarget);
                        long now = SystemClock.uptimeMillis();
                        if (now - lastLiveSeek > 250) {
                            lastLiveSeek = now;
                            seekTo(dragTarget, false);
                        }
                        break;
                    }
                    case BRIGHT:
                        setBrightnessLevel(dragStartLevel - ty / height);
                        break;
                    case VOLUME: {
                        int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                        float lvl = Math.max(0, Math.min(1, dragStartLevel - ty / height));
                        audio.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(lvl * max), 0);
                        int pct = Math.round(lvl * 100);
                        showHud(GlyphDrawable.VOLUME, pct == 0 ? "صامت" : "الصوت " + pct + "%", lvl);
                        break;
                    }
                }
                return true;
            }
        });

        scaler = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            private float lastFx, lastFy;

            @Override
            public boolean onScaleBegin(ScaleGestureDetector d) {
                if (locked || !prepared) return false;
                scaling = true;
                dragMode = NONE;
                lastFx = d.getFocusX();
                lastFy = d.getFocusY();
                return true;
            }

            @Override
            public boolean onScale(ScaleGestureDetector d) {
                zoom = Math.max(0.5f, Math.min(5f, zoom * d.getScaleFactor()));
                panX += d.getFocusX() - lastFx;
                panY += d.getFocusY() - lastFy;
                lastFx = d.getFocusX();
                lastFy = d.getFocusY();
                applyTransform();
                showHud(GlyphDrawable.ZOOM, "تكبير " + Math.round(zoom * 100) + "%", -1);
                return true;
            }

            @Override
            public void onScaleEnd(ScaleGestureDetector d) {
                if (Math.abs(zoom - 1f) < 0.06f) {
                    zoom = 1f;
                    panX = panY = 0;
                    applyTransform();
                }
                h.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        scaling = false;
                    }
                }, 150);
            }
        });

        layer.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                scaler.onTouchEvent(e);
                gestures.onTouchEvent(e);
                int a = e.getActionMasked();
                if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) endDrag();
                return true;
            }
        });
    }

    private void endDrag() {
        if (dragMode == SEEK) {
            seekTo(dragTarget, true);
            if (controlsShown) scheduleHide();
        }
        if (dragMode != NONE) hideHudSoon();
        dragMode = NONE;
        if (boosting) {
            boosting = false;
            applySpeed(speed);
            boostPill.setVisibility(View.GONE);
        }
    }

    private int side(float x) {
        float w = root.getWidth();
        if (x < w * 0.35f) return -1;
        if (x > w * 0.65f) return 1;
        return 0;
    }

    private void tapSeek(int side) {
        streakSide = side;
        streakUntil = SystemClock.uptimeMillis() + 700;
        streakTotal += 10;
        seekBy(side * 10000L);
        final TextView f = side < 0 ? flashLeft : flashRight;
        f.setText((side < 0 ? "−" : "+") + streakTotal + " ث");
        f.animate().cancel();
        f.setAlpha(1f);
        f.animate().alpha(0f).setStartDelay(550).setDuration(250).start();
    }

    // السطوع من 0.01 لـ 1، وتحت كده تعتيم إضافي لحد 60% (عين البومة)
    private float currentBrightnessLevel() {
        if (brightness >= 0f) return brightness;
        if (night.getAlpha() > 0) return -night.getAlpha();
        float attr = getWindow().getAttributes().screenBrightness;
        if (attr >= 0) return attr;
        try {
            return Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS) / 255f;
        } catch (Exception e) {
            return 0.5f;
        }
    }

    private void setBrightnessLevel(float level) {
        level = Math.max(-0.6f, Math.min(1f, level));
        brightness = level;
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        if (level >= 0.01f) {
            lp.screenBrightness = level;
            night.setAlpha(0f);
            showHud(GlyphDrawable.BRIGHTNESS, "السطوع " + Math.round(level * 100) + "%", level);
        } else {
            lp.screenBrightness = 0.01f;
            float dim = Math.min(0.6f, Math.max(0f, -level));
            night.setAlpha(dim);
            showHud(GlyphDrawable.NIGHT, "عين البومة: تعتيم " + Math.round(dim / 0.6f * 100) + "%", dim / 0.6f);
        }
        getWindow().setAttributes(lp);
    }

    // ---------- HUD ----------

    private final Runnable hideHud = new Runnable() {
        @Override
        public void run() {
            hud.animate().alpha(0f).setDuration(200).withEndAction(new Runnable() {
                @Override
                public void run() {
                    hud.setVisibility(View.GONE);
                }
            }).start();
        }
    };

    private void showHud(int glyph, String text, float fraction) {
        if (inPip) return;
        h.removeCallbacks(hideHud);
        hud.animate().cancel();
        hud.setAlpha(1f);
        hud.setVisibility(View.VISIBLE);
        hudIcon.setImageDrawable(new GlyphDrawable(glyph, Color.WHITE));
        hudText.setText(text);
        if (fraction >= 0) {
            hudBar.setVisibility(View.VISIBLE);
            hudBar.set(fraction);
        } else {
            hudBar.setVisibility(View.GONE);
        }
        if (dragMode == NONE) hideHudSoon();
    }

    private void hideHudSoon() {
        h.removeCallbacks(hideHud);
        h.postDelayed(hideHud, 1100);
    }

    /** شريط تقدم صغير للـ HUD. */
    private static final class Bar extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private float f;

        Bar(Context c) {
            super(c);
        }

        void set(float v) {
            f = Math.max(0, Math.min(1, v));
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float rad = getHeight() / 2f;
            p.setColor(Ui.LEAD_LIGHT);
            r.set(0, 0, getWidth(), getHeight());
            c.drawRoundRect(r, rad, rad, p);
            p.setColor(Ui.SILVER);
            r.set(0, 0, getWidth() * f, getHeight());
            c.drawRoundRect(r, rad, rad, p);
        }
    }

    // ---------- الأبعاد والدوران ----------

    private void applyTransform() {
        float vw = texture.getWidth(), vh = texture.getHeight();
        if (vw <= 0 || vh <= 0 || videoW <= 0 || videoH <= 0) return;
        float va = videoW / (float) videoH;
        if (aspect == R16_9) va = 16f / 9f;
        if (aspect == R4_3) va = 4f / 3f;
        float dw, dh;
        switch (aspect) {
            case FILL:
                if (vw / vh > va) { dw = vw; dh = vw / va; } else { dh = vh; dw = vh * va; }
                break;
            case STRETCH:
                dw = vw; dh = vh;
                break;
            case ORIGINAL:
                dw = videoW; dh = videoH;
                break;
            default:
                if (vw / vh > va) { dh = vh; dw = vh * va; } else { dw = vw; dh = vw / va; }
        }
        dw *= zoom;
        dh *= zoom;
        float maxX = Math.max(0, (dw - vw) / 2f), maxY = Math.max(0, (dh - vh) / 2f);
        panX = Math.max(-maxX, Math.min(maxX, panX));
        panY = Math.max(-maxY, Math.min(maxY, panY));
        Matrix m = new Matrix();
        m.setScale((av != null && av.mirror ? -1 : 1) * dw / vw, dh / vh, vw / 2f, vh / 2f);
        m.postTranslate(panX, panY);
        texture.setTransform(m);
        texture.invalidate();
    }

    private void cycleAspect() {
        aspect = (aspect + 1) % ASPECT_NAMES.length;
        zoom = 1f;
        panX = panY = 0;
        applyTransform();
        aspectChip.setText(ASPECT_NAMES[aspect]);
        showHud(GlyphDrawable.ASPECT, ASPECT_NAMES[aspect], -1);
        scheduleHide();
    }

    private void chooseOrientation() {
        if (orientationChosen || videoW <= 0 || videoH <= 0 || inPip) return;
        orientationChosen = true;
        setRequestedOrientation(videoW >= videoH
                ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                : ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT);
    }

    private void rotate() {
        boolean landscape = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        orientationChosen = true;
        setRequestedOrientation(landscape
                ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        showHud(GlyphDrawable.ROTATE, landscape ? "رأسي" : "أفقي", -1);
        scheduleHide();
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        texture.post(new Runnable() {
            @Override
            public void run() {
                applyTransform();
            }
        });
    }

    // ---------- القايمة الإضافية ----------

    private void moreMenu(View anchor) {
        h.removeCallbacks(hideControls);
        android.widget.PopupMenu m = new android.widget.PopupMenu(this, anchor);
        m.getMenu().add(0, 1, 0, "صوت بس في الخلفية");
        m.getMenu().add(0, 2, 1, "استخرج الصوت MP3");
        m.getMenu().add(0, 3, 2, "إعدادات الصوت والصورة");
        m.setOnMenuItemClickListener(new android.widget.PopupMenu.OnMenuItemClickListener() {
            @Override
            public boolean onMenuItemClick(android.view.MenuItem item) {
                switch (item.getItemId()) {
                    case 1: goAudioOnly(); break;
                    case 2: AudioExtractor.start(PlayerActivity.this, uri, name); break;
                    default: avDialog();
                }
                return true;
            }
        });
        m.setOnDismissListener(new android.widget.PopupMenu.OnDismissListener() {
            @Override
            public void onDismiss(android.widget.PopupMenu menu) {
                scheduleHide();
            }
        });
        m.show();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        AudioExtractor.onPermission(this, code, results);
    }

    // ---------- التشغيل في الخلفية ----------

    private boolean keepAlive() {
        return bgAudio || audioOnly;
    }

    private void ensureService() {
        PlaybackService.controller = this;
        if (PlaybackService.running()) PlaybackService.refresh();
        else if (resumed) PlaybackService.start(this);
    }

    /** يقفل الصورة ويخلّي الصوت شغّال، ويرجّع للشاشة الرئيسية. */
    private void goAudioOnly() {
        if (mp == null || !prepared) {
            showHud(GlyphDrawable.HEADPHONES, "استنى الفيديو يفتح الأول", -1);
            return;
        }
        audioOnly = true;
        updatePip();
        if (!isPlaying()) play();
        ensureService();
        showHud(GlyphDrawable.HEADPHONES, "الصوت شغّال في الخلفية", -1);
        moveTaskToBack(true);
    }

    private void setBgAudio(boolean on) {
        bgAudio = on;
        Media.setBgAudio(this, on);
        updatePip();
        if (on && isPlaying()) ensureService();
        if (!on && !audioOnly && PlaybackService.controller == this) PlaybackService.stop(this);
    }

    // PlaybackService.Controller
    @Override public boolean isPlayingNow() { return isPlaying(); }
    @Override public void playNow() { play(); }
    @Override public void pauseNow() { playWhenReady = false; pause(); }
    @Override public void nextNow() { playIndex(index + 1); }
    @Override public void prevNow() {
        if (currentPosition() > 5000 || index == 0) seekTo(0, true);
        else playIndex(index - 1);
    }
    @Override public void seekNow(long ms) { seekTo(ms, true); PlaybackService.refresh(); }
    @Override public String titleNow() { return name == null ? "OWLVID" : name; }
    @Override public long positionNow() { return currentPosition(); }
    @Override public long durationNow() { return duration(); }
    @Override public boolean hasNext() { return index + 1 < playlist.size(); }
    @Override public boolean hasPrev() { return index > 0; }

    @Override
    public void stopFromNotification() {
        playWhenReady = false;
        pause();
        audioOnly = false;
        if (PlaybackService.controller == this) PlaybackService.controller = null;
        PlaybackService.stop(this);
        if (!resumed && mp != null) {
            pendingSeek = currentPosition();
            savePosition();
            releasePlayer();
        }
    }

    // ---------- التكرار ----------

    private static final String[] REPEAT_NAMES = {"التكرار مقفول", "تكرار القايمة كلها", "تكرار الفيديو ده"};

    private void cycleRepeat() {
        repeat = (repeat + 1) % 3;
        Media.setRepeatMode(this, repeat);
        updateRepeatButton();
        showHud(repeat == Media.REPEAT_ONE ? GlyphDrawable.REPEAT_ONE
                : repeat == Media.REPEAT_ALL ? GlyphDrawable.REPEAT : GlyphDrawable.REPEAT_OFF,
                REPEAT_NAMES[repeat], -1);
        scheduleHide();
    }

    private void updateRepeatButton() {
        if (repeatBtn == null) return;
        int g = repeat == Media.REPEAT_ONE ? GlyphDrawable.REPEAT_ONE
                : repeat == Media.REPEAT_ALL ? GlyphDrawable.REPEAT : GlyphDrawable.REPEAT_OFF;
        repeatBtn.setImageDrawable(new GlyphDrawable(g, repeat == Media.REPEAT_OFF ? 0xB3FFFFFF : Color.WHITE));
        repeatBtn.setBackground(repeat == Media.REPEAT_OFF ? Ui.rippleOval()
                : Ui.ripple(Ui.round(0x40FFFFFF, dp(21)), dp(21)));
        repeatBtn.setContentDescription(REPEAT_NAMES[repeat]);
    }

    // ---------- الصوت ----------

    private void applyVolume() {
        if (mp == null || av == null) return;
        float base = ducked ? 0.3f : 1f;
        float l = av.balance > 0 ? 1f - av.balance / 100f : 1f;
        float r = av.balance < 0 ? 1f + av.balance / 100f : 1f;
        try { mp.setVolume(base * l, base * r); } catch (Exception ignored) {}
    }

    private void applyAudio() {
        if (mp == null || av == null) return;
        applyVolume();
        int session;
        try {
            session = mp.getAudioSessionId();
        } catch (Exception e) {
            return;
        }
        // المعادل
        try {
            if (av.eqPreset >= 0) {
                if (eq == null) eq = new Equalizer(0, session);
                if (av.eqPreset < eq.getNumberOfPresets()) {
                    eq.usePreset((short) av.eqPreset);
                    eq.setEnabled(true);
                }
            } else if (eq != null) {
                eq.setEnabled(false);
            }
        } catch (Throwable t) {
            eq = null;
        }
        // تعلية الصوت
        try {
            if (av.boost > 0) {
                if (loud == null) loud = new LoudnessEnhancer(session);
                loud.setTargetGain(av.boost * 12); // لحد 12 ديسيبل
                loud.setEnabled(true);
            } else if (loud != null) {
                loud.setEnabled(false);
            }
        } catch (Throwable t) {
            loud = null;
        }
        // البيس
        try {
            if (av.bass > 0) {
                if (bass == null) bass = new BassBoost(0, session);
                if (bass.getStrengthSupported()) bass.setStrength((short) (av.bass * 10));
                bass.setEnabled(true);
            } else if (bass != null) {
                bass.setEnabled(false);
            }
        } catch (Throwable t) {
            bass = null;
        }
    }

    private void releaseEffects() {
        try { if (eq != null) eq.release(); } catch (Throwable ignored) {}
        try { if (loud != null) loud.release(); } catch (Throwable ignored) {}
        try { if (bass != null) bass.release(); } catch (Throwable ignored) {}
        eq = null;
        loud = null;
        bass = null;
    }

    private static final String[][] EQ_NAMES = {
            {"Normal", "عادي"}, {"Classical", "كلاسيك"}, {"Dance", "رقص"}, {"Flat", "مسطّح"},
            {"Folk", "فولك"}, {"Heavy Metal", "ميتال"}, {"Hip Hop", "هيب هوب"}, {"Jazz", "جاز"},
            {"Pop", "بوب"}, {"Rock", "روك"}};

    private String[] eqPresets() {
        List<String> out = new ArrayList<>();
        out.add("من غير معادل");
        Equalizer probe = eq;
        boolean temp = false;
        try {
            if (probe == null && mp != null) {
                probe = new Equalizer(0, mp.getAudioSessionId());
                temp = true;
            }
            if (probe != null) {
                for (short i = 0; i < probe.getNumberOfPresets(); i++) {
                    String n = probe.getPresetName(i);
                    for (String[] pair : EQ_NAMES) if (pair[0].equalsIgnoreCase(n)) n = pair[1];
                    out.add(n);
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (temp && probe != null) try { probe.release(); } catch (Throwable ignored) {}
        }
        return out.toArray(new String[0]);
    }

    // ---------- الصورة ----------

    private void applyPicture() {
        if (texture == null || av == null) return;
        if (av.pictureDefault()) {
            texture.setLayerPaint(null);
        } else {
            ColorMatrix cm = new ColorMatrix();
            cm.setSaturation(1f + av.saturation / 100f);
            float c = 1f + av.contrast / 100f;
            float t = 128f * (1f - c) + av.brightness * 1.2f;
            ColorMatrix ct = new ColorMatrix(new float[]{
                    c, 0, 0, 0, t,
                    0, c, 0, 0, t,
                    0, 0, c, 0, t,
                    0, 0, 0, 1, 0});
            cm.postConcat(ct);
            Paint p = new Paint();
            p.setColorFilter(new ColorMatrixColorFilter(cm));
            texture.setLayerPaint(p);
        }
        applyTransform();
    }

    // ---------- نافذة إعدادات الصوت والصورة ----------

    private interface IntSetter { void set(int v); }

    private TextView sectionTitle(String s) {
        TextView t = Ui.text(this, s, 13, Ui.GREY, Ui.BOLD);
        t.setPadding(0, dp(14), 0, dp(4));
        return t;
    }

    private View slider(String label, final int min, int max, int value, final String unit, final IntSetter setter) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0, dp(6), 0, 0);
        LinearLayout row = new LinearLayout(this);
        row.addView(Ui.text(this, label, 14.5f, Ui.TEXT, Ui.MEDIUM), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        final TextView val = Ui.text(this, fmt(value, unit), 13.5f, Ui.TEXT_2, Ui.MEDIUM);
        row.addView(val);
        col.addView(row);
        SeekBar sb = new SeekBar(this);
        sb.setMax(max - min);
        sb.setProgress(value - min);
        sb.setProgressTintList(ColorStateList.valueOf(Ui.SILVER));
        sb.setProgressBackgroundTintList(ColorStateList.valueOf(Ui.LEAD_LIGHT));
        sb.setThumbTintList(ColorStateList.valueOf(Color.WHITE));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                int v = progress + min;
                val.setText(fmt(v, unit));
                setter.set(v);
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        col.addView(sb, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(36)));
        return col;
    }

    private static String fmt(int v, String unit) {
        if ("bal".equals(unit)) {
            if (v == 0) return "في النص";
            return v < 0 ? "شمال " + (-v) + "%" : "يمين " + v + "%";
        }
        if ("±".equals(unit)) return (v > 0 ? "+" : "") + v;
        return v + unit;
    }

    private void avDialog() {
        if (av == null) av = Media.av(this);
        h.removeCallbacks(hideControls);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        col.setPadding(dp(22), dp(4), dp(22), dp(14));

        col.addView(sectionTitle("الصوت"));
        final String[] presets = eqPresets();
        final TextView eqRow = Ui.text(this, "", 14.5f, Ui.TEXT, Ui.MEDIUM);
        eqRow.setPadding(dp(12), dp(12), dp(12), dp(12));
        eqRow.setBackground(Ui.ripple(Ui.stroke(Ui.SURFACE_2, Ui.LEAD, dp(1), dp(12)), dp(12)));
        final Runnable eqText = new Runnable() {
            @Override
            public void run() {
                int i = av.eqPreset + 1;
                eqRow.setText("المعادل:  " + (i >= 0 && i < presets.length ? presets[i] : presets[0]));
            }
        };
        eqText.run();
        eqRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (presets.length <= 1) {
                    showHud(GlyphDrawable.TUNE, "المعادل مش مدعوم على الجهاز ده", -1);
                    return;
                }
                new AlertDialog.Builder(PlayerActivity.this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setTitle("المعادل")
                        .setSingleChoiceItems(presets, av.eqPreset + 1, new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int which) {
                                av.eqPreset = which - 1;
                                Media.saveAv(PlayerActivity.this, av);
                                applyAudio();
                                eqText.run();
                                d.dismiss();
                            }
                        }).show();
            }
        });
        LinearLayout.LayoutParams eqlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        eqlp.topMargin = dp(4);
        col.addView(eqRow, eqlp);
        col.addView(slider("تعلية الصوت", 0, 100, av.boost, "%", new IntSetter() {
            @Override public void set(int v) { av.boost = v; applyAudio(); }
        }));
        col.addView(slider("تقوية البيس", 0, 100, av.bass, "%", new IntSetter() {
            @Override public void set(int v) { av.bass = v; applyAudio(); }
        }));
        col.addView(slider("توازن السماعات", -100, 100, av.balance, "bal", new IntSetter() {
            @Override public void set(int v) { av.balance = v; applyVolume(); }
        }));

        col.addView(sectionTitle("الصورة"));
        col.addView(slider("السطوع", -100, 100, av.brightness, "±", new IntSetter() {
            @Override public void set(int v) { av.brightness = v; applyPicture(); }
        }));
        col.addView(slider("التباين", -100, 100, av.contrast, "±", new IntSetter() {
            @Override public void set(int v) { av.contrast = v; applyPicture(); }
        }));
        col.addView(slider("تشبّع الألوان", -100, 100, av.saturation, "±", new IntSetter() {
            @Override public void set(int v) { av.saturation = v; applyPicture(); }
        }));
        final android.widget.Switch mirror = new android.widget.Switch(this);
        mirror.setText("اعكس الصورة (مراية)");
        mirror.setTextColor(Ui.TEXT);
        mirror.setTextSize(14.5f);
        mirror.setChecked(av.mirror);
        mirror.setThumbTintList(ColorStateList.valueOf(Ui.SILVER));
        mirror.setTrackTintList(ColorStateList.valueOf(Ui.LEAD_LIGHT));
        mirror.setPadding(0, dp(10), 0, dp(6));
        mirror.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton b, boolean on) {
                av.mirror = on;
                applyTransform();
            }
        });
        col.addView(mirror);

        col.addView(sectionTitle("التشغيل"));
        final android.widget.Switch bg = new android.widget.Switch(this);
        bg.setText("كمّل الصوت في الخلفية ولما أقفل الشاشة");
        bg.setTextColor(Ui.TEXT);
        bg.setTextSize(14.5f);
        bg.setChecked(bgAudio);
        bg.setThumbTintList(ColorStateList.valueOf(Ui.SILVER));
        bg.setTrackTintList(ColorStateList.valueOf(Ui.LEAD_LIGHT));
        bg.setPadding(0, dp(6), 0, dp(6));
        bg.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton b, boolean on) {
                setBgAudio(on);
            }
        });
        col.addView(bg);

        TextView credit = Ui.creditLine(this);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(18);
        col.addView(credit, clp);

        ScrollView sv = new ScrollView(this);
        sv.addView(col);
        final AlertDialog d = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("إعدادات الصوت والصورة")
                .setView(sv)
                .setPositiveButton("تمام", null)
                .setNeutralButton("رجّع الأصل", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface di, int w) {
                        av = new Media.AV();
                        Media.saveAv(PlayerActivity.this, av);
                        applyAudio();
                        applyPicture();
                        showHud(GlyphDrawable.TUNE, "الصوت والصورة رجعوا للأصل", -1);
                    }
                })
                .create();
        d.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface di) {
                Media.saveAv(PlayerActivity.this, av);
                hideSystemUi();
                scheduleHide();
            }
        });
        d.show();
    }

    // ---------- السرعة ----------

    private void speedDialog() {
        String[] labels = new String[SPEEDS.length];
        int checked = 3;
        for (int i = 0; i < SPEEDS.length; i++) {
            labels[i] = speedLabel(SPEEDS[i]) + (SPEEDS[i] == 1f ? "  (عادي)" : "");
            if (Math.abs(SPEEDS[i] - speed) < 0.01f) checked = i;
        }
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("سرعة التشغيل")
                .setSingleChoiceItems(labels, checked, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        speed = SPEEDS[which];
                        applySpeed(speed);
                        speedChip.setText(speedLabel(speed));
                        showHud(GlyphDrawable.SPEED, "السرعة " + speedLabel(speed), -1);
                        d.dismiss();
                    }
                })
                .show();
    }

    private static String speedLabel(float s) {
        if (s == (int) s) return String.format(Locale.US, "%d×", (int) s);
        return String.format(Locale.US, "%s×", Float.toString(s));
    }

    // ---------- الترجمة ----------

    private void subtitleMenu() {
        if (subs == null) {
            pickSubtitle();
            return;
        }
        final String[] items = {
                subsVisible ? "إخفاء الترجمة" : "إظهار الترجمة",
                "اختيار ملف ترجمة تاني",
                "تأخير الترجمة نص ثانية",
                "تقديم الترجمة نص ثانية",
                "حجم الخط: " + sizeName(Media.subtitleSize(this)),
                "شيل الترجمة",
        };
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(subs.name)
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        switch (which) {
                            case 0:
                                subsVisible = !subsVisible;
                                showHud(GlyphDrawable.SUBTITLES, subsVisible ? "الترجمة ظاهرة" : "الترجمة مخفية", -1);
                                break;
                            case 1:
                                pickSubtitle();
                                break;
                            case 2:
                            case 3:
                                subOffset += which == 2 ? 500 : -500;
                                showHud(GlyphDrawable.SUBTITLES, String.format(Locale.US, "توقيت الترجمة %+.1f ث", subOffset / 1000f), -1);
                                break;
                            case 4: {
                                float s = Media.subtitleSize(PlayerActivity.this);
                                s = s < 18 ? 20 : (s < 23 ? 26 : 16);
                                Media.setSubtitleSize(PlayerActivity.this, s);
                                subtitleView.setTextSize(s);
                                showHud(GlyphDrawable.SUBTITLES, "حجم الخط: " + sizeName(s), -1);
                                break;
                            }
                            case 5:
                                subs = null;
                                subtitleView.setVisibility(View.GONE);
                                break;
                        }
                    }
                })
                .show();
    }

    private static String sizeName(float s) {
        return s < 18 ? "صغير" : (s < 23 ? "متوسط" : "كبير");
    }

    private void pickSubtitle() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/x-subrip", "text/plain", "text/vtt",
                "text/*", "application/octet-stream"});
        try {
            startActivityForResult(i, REQ_SUBTITLE);
        } catch (Exception e) {
            showHud(GlyphDrawable.SUBTITLES, "مفيش برنامج لاختيار الملفات", -1);
        }
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code == REQ_SUBTITLE && result == RESULT_OK && data != null && data.getData() != null) {
            loadSubtitles(data.getData(), true);
        }
    }

    private void loadSubtitles(final Uri u, final boolean announce) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                Subtitles s = null;
                try {
                    s = Subtitles.load(PlayerActivity.this, u);
                } catch (Throwable ignored) {}
                final Subtitles result = s;
                h.post(new Runnable() {
                    @Override
                    public void run() {
                        if (result == null || result.cues.isEmpty()) {
                            if (announce) showHud(GlyphDrawable.SUBTITLES, "الملف ده مش ترجمة SRT أو VTT", -1);
                            return;
                        }
                        subs = result;
                        subOffset = 0;
                        subsVisible = true;
                        if (announce) showHud(GlyphDrawable.SUBTITLES, "اتحملت الترجمة (" + result.cues.size() + " جملة)", -1);
                    }
                });
            }
        }).start();
    }

    /** لو فيه ملف ترجمة بنفس اسم الفيديو جنبه ومسموح نقرأه، نحمّله لوحده. */
    @SuppressWarnings("deprecation")
    private void tryAutoSubtitles() {
        String path = null;
        try {
            if ("file".equals(uri.getScheme())) {
                path = uri.getPath();
            } else if (MediaStore.AUTHORITY.equals(uri.getAuthority())) {
                Cursor c = getContentResolver().query(uri, new String[]{MediaStore.MediaColumns.DATA}, null, null, null);
                if (c != null) {
                    if (c.moveToFirst()) path = c.getString(0);
                    c.close();
                }
            }
        } catch (Exception ignored) {}
        if (path == null) return;
        int dot = path.lastIndexOf('.');
        String base = dot > 0 ? path.substring(0, dot) : path;
        String[] exts = {".srt", ".ar.srt", ".ara.srt", ".vtt"};
        for (String ext : exts) {
            File f = new File(base + ext);
            if (f.canRead()) {
                loadSubtitles(Uri.fromFile(f), false);
                return;
            }
        }
    }

    // ---------- الصورة داخل الصورة ----------

    private boolean pipSupported() {
        return Build.VERSION.SDK_INT >= 26
                && getPackageManager().hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE);
    }

    private boolean isInPipNow() {
        return Build.VERSION.SDK_INT >= 24 && isInPictureInPictureMode();
    }

    private void enterPip() {
        if (!pipSupported() || errorPanel.getVisibility() == View.VISIBLE) return;
        try {
            Pip.enter(this);
        } catch (Exception e) {
            showHud(GlyphDrawable.PIP, "الصورة داخل الصورة مقفولة من إعدادات الجهاز", -1);
        }
    }

    private void updatePip() {
        if (pipSupported()) {
            try {
                Pip.update(this);
            } catch (Exception ignored) {}
        }
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        // من أندرويد 12 النظام بيدخل لوحده (setAutoEnterEnabled)
        if (pipSupported() && Build.VERSION.SDK_INT < 31 && isPlaying() && !locked && !bgAudio && !audioOnly) enterPip();
    }

    @Override
    public void onPictureInPictureModeChanged(boolean pip, Configuration c) {
        super.onPictureInPictureModeChanged(pip, c);
        inPip = pip;
        if (pip) {
            controls.setVisibility(View.GONE);
            hud.setVisibility(View.GONE);
            resumeChip.setVisibility(View.GONE);
            unlockBtn.setVisibility(View.GONE);
            subtitleView.setTranslationY(0);
            subtitleView.setTextSize(12);
        } else {
            subtitleView.setTextSize(Media.subtitleSize(this));
            showControls();
        }
        texture.post(new Runnable() {
            @Override
            public void run() {
                applyTransform();
            }
        });
    }

    private void registerPipReceiver() {
        pipReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                switch (i.getIntExtra("cmd", 0)) {
                    case PIP_REWIND: seekBy(-10000); break;
                    case PIP_FORWARD: seekBy(10000); break;
                    case PIP_TOGGLE: togglePlay(); break;
                }
            }
        };
        IntentFilter f = new IntentFilter(ACTION_PIP);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(pipReceiver, f, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(pipReceiver, f);
    }

    /** كود أندرويد 8+ معزول هنا عشان الأجهزة الأقدم. */
    private static final class Pip {
        static PictureInPictureParams params(PlayerActivity a) {
            PictureInPictureParams.Builder b = new PictureInPictureParams.Builder();
            if (a.videoW > 0 && a.videoH > 0) {
                float r = a.videoW / (float) a.videoH;
                r = Math.max(1 / 2.3f, Math.min(2.3f, r));
                b.setAspectRatio(new Rational(Math.round(r * 1000), 1000));
            }
            List<RemoteAction> actions = new ArrayList<>();
            actions.add(action(a, PIP_REWIND, GlyphDrawable.REWIND, "رجوع 10 ثواني"));
            actions.add(action(a, PIP_TOGGLE, a.isPlaying() ? GlyphDrawable.PAUSE : GlyphDrawable.PLAY,
                    a.isPlaying() ? "إيقاف" : "تشغيل"));
            actions.add(action(a, PIP_FORWARD, GlyphDrawable.FORWARD, "قدّام 10 ثواني"));
            b.setActions(actions);
            if (Build.VERSION.SDK_INT >= 31) {
                b.setAutoEnterEnabled(a.isPlaying() && !a.locked && !a.bgAudio && !a.audioOnly);
                b.setSeamlessResizeEnabled(true);
            }
            return b.build();
        }

        static RemoteAction action(PlayerActivity a, int cmd, int glyph, String title) {
            Intent i = new Intent(ACTION_PIP).setPackage(a.getPackageName()).putExtra("cmd", cmd);
            PendingIntent pi = PendingIntent.getBroadcast(a, cmd, i,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            Icon icon = Icon.createWithBitmap(GlyphDrawable.bitmap(glyph, Color.WHITE, 96));
            return new RemoteAction(icon, title, title, pi);
        }

        static void enter(PlayerActivity a) {
            a.enterPictureInPictureMode(params(a));
        }

        static void update(PlayerActivity a) {
            a.setPictureInPictureParams(params(a));
        }
    }

    // ---------- أدوات ----------

    @SuppressWarnings("deprecation")
    private void hideSystemUi() {
        Window w = getWindow();
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false);
            WindowInsetsController c = w.getInsetsController();
            if (c != null) {
                c.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        }
    }

    private FrameLayout.LayoutParams match() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private LinearLayout.LayoutParams sq(int sizeDp, int marginDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp));
        lp.leftMargin = dp(marginDp) / 2;
        lp.rightMargin = dp(marginDp) / 2;
        return lp;
    }

    private int dp(float v) {
        return Ui.dp(this, v);
    }
}
