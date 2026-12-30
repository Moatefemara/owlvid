package com.owlvid.player;

import android.app.Activity;
import android.app.PendingIntent;
import android.app.PictureInPictureParams;
import android.app.RemoteAction;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.SurfaceTexture;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.media.AudioManager;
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
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** المشغّل: إيماءات اللمس، القفل، السرعة، الترجمة، المقاطع والعلامات، والصورة داخل الصورة. */
public class PlayerActivity extends Activity implements PlaybackService.Controller, Engine.Listener, FileActions.Host {
    static final String EXTRA_NAME = "name";
    private static final int REQ_SUBTITLE = 11;
    private static final String ACTION_PIP = "com.owlvid.player.PIP";
    private static final int PIP_REWIND = 1, PIP_TOGGLE = 2, PIP_FORWARD = 3;

    static final int FIT = 0, FILL = 1, STRETCH = 2, R16_9 = 3, R4_3 = 4, ORIGINAL = 5;
    private static final String[] ASPECT_NAMES = {"ملائمة", "ملء الشاشة", "مط", "16:9", "4:3", "الحجم الأصلي"};
    private static final float[] SPEEDS = {0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f, 4f};

    private final Handler h = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();

    // التشغيل
    private Engine engine;
    private boolean fallback; // المحرّك الأساسي مقدرش على الملف ده، فبنجرّب محرّك الموبايل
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
    private boolean ducked;
    private float sleepGain = 1f;
    private long audioDelay;

    // التشغيل في الخلفية
    private boolean bgAudio;      // الإعداد: كمّل الصوت لما أخرج أو أقفل الشاشة
    private boolean audioOnly;    // المستخدم اختار "صوت بس" دلوقتي
    private boolean resumed;
    private int videoW, videoH;
    private float speed = 1f, boost = 2f;
    private boolean boosting;
    private boolean inPip;
    private boolean orientationChosen;

    // العرض
    private final Engine.View shape = new Engine.View();
    private float panPxX, panPxY;

    // الترجمة
    private Subtitles subs;       // لمحرّك الموبايل بس، المحرّك الأساسي بيرسم الترجمة بنفسه
    private long subOffset;
    private boolean subsVisible = true;

    // العلامات والمقطع
    private List<Media.Mark> marks = new ArrayList<>();
    private boolean clipping;
    private long clipA = -1, clipB = -1;
    private boolean clipLoop;

    // مؤقت النوم
    private long sleepAt;         // وقت الوقوف، و -1 يعني مع آخر الفيديو، و 0 مقفول

    // الإيماءات
    private boolean locked;
    private static final int NONE = 0, SEEK = 1, BRIGHT = 2, VOLUME = 3;
    private int dragMode = NONE;
    private long dragStartPos, dragTarget, lastLiveSeek;
    private float dragStartLevel, boostX;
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
    private EyeView loadingEye;
    private FrameLayout controls;
    private LinearLayout topBar, bottomBar, centerBar, tools, clipBar;
    private TextView titleView, clockView, posView, durView, speedChip, sleepChip, clipText, loopChip;
    private TimeBar timeBar;
    private TimeBar.Frames frames;
    private LinearLayout bubble;
    private ImageView bubbleImage;
    private TextView bubbleText;
    private PlayIcon playIcon;
    private ImageView playBtn, prevBtn, nextBtn, aspectBtn, markBtn;
    private ImageView unlockBtn;
    private LinearLayout hud;
    private ImageView hudIcon;
    private TextView hudText;
    private Bar hudBar;
    private Ripple flashLeft, flashRight;
    private TextView boostPill, resumeChip;
    private LinearLayout nextCard;
    private TextView nextName;
    private Bar nextBar;
    private LinearLayout errorPanel;
    private EyeView errorEye;
    private TextView errorText;
    private boolean controlsShown = true;

    private AudioManager audio;
    private boolean resumeOnFocus;
    private GestureDetector gestures;
    private ScaleGestureDetector scaler;
    private BroadcastReceiver pipReceiver;

    private final FileActions files = new FileActions(this, this);
    private static PlayerActivity live;

    /** الفيديو اللي شغّال (أو اللي في قايمته) اتغيّر اسمه أو مكانه. */
    static void moved(FileJobs.Moved m) { if (live != null && !live.isDestroyed()) live.onMoved(m); }

    /** فيديو اتمسح. */
    static void gone(Uri u) { if (live != null && !live.isDestroyed()) live.onGone(u); }

    private void onMoved(FileJobs.Moved m) {
        for (Media.Video v : playlist) if (m.from.equals(v.uri)) { v.uri = m.to; v.name = m.name; }
        if (!m.from.equals(uri)) return;
        name = m.name;
        titleView.setText(Ui.title(name));
        if (!m.from.equals(m.to)) {
            uri = m.to;
            setIntent(new Intent(getIntent()).setData(uri));
            frames.open(uri);
            if (engine != null) { // الملف القديم مبقاش موجود، فبنكمّل من الجديد من نفس المكان
                pendingSeek = currentPosition();
                playWhenReady = isPlaying();
                openCurrent();
            }
        }
        PlaybackService.refresh();
    }

    private void onGone(Uri u) {
        int at = -1;
        for (int k = 0; k < playlist.size(); k++) if (u.equals(playlist.get(k).uri)) at = k;
        if (!u.equals(uri)) {
            if (at < 0) return;
            playlist.remove(at);
            if (at < index) index--;
            updateNavButtons();
            return;
        }
        boolean was = isPlaying();
        releasePlayer(); // قبل أي حفظ، عشان الممسوح ميرجعش في «كمّل المشاهدة»
        if (at >= 0) playlist.remove(at);
        if (playlist.isEmpty()) {
            finish();
            return;
        }
        int next = Math.min(index, playlist.size() - 1);
        index = -1;
        playIndex(next);
        if (!was) {
            playWhenReady = false;
            if (engine != null) engine.pause();
        }
    }

    @Override public void filesChanged() {}

    @Override
    public void undo(String what, Runnable back) { showHud(GlyphDrawable.CHECK, what, -1); }

    // ---------- دورة الحياة ----------

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        live = this;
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
        frames = new TimeBar.Frames(this, this::onFrame);
        setContentView(build());
        hideSystemUi();
        registerReceiver(noisy, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
        if (Build.VERSION.SDK_INT >= 26 && pipSupported()) registerPipReceiver();
        if (state != null) {
            pendingSeek = state.getLong("pos", -1);
            playWhenReady = state.getBoolean("play", true);
            speed = state.getFloat("speed", 1f);
            shape.aspect = state.getInt("aspect", FIT);
            orientationChosen = state.getBoolean("orient", false);
        }
        takeIntent(getIntent());
        h.postDelayed(keeper, 4000);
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
        fresh();
    }

    /** كل حاجة بتخص الفيديو اللي فات ترجع لأصلها. */
    private void fresh() {
        titleView.setText(Ui.title(name));
        fallback = false;
        subs = null;
        subOffset = audioDelay = 0;
        subsVisible = true;
        subtitleView.setText("");
        shape.zoom = 1;
        shape.panX = shape.panY = panPxX = panPxY = 0;
        shape.rotate = 0;
        videoW = videoH = 0;
        endClip(false);
        hideNext();
        marks = Media.marks(this, uri);
        timeBar.setMarks(marks, new ArrayList<>());
        timeBar.setTimes(0, 0);
        frames.open(uri);
        updateNavButtons();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putLong("pos", currentPosition());
        out.putBoolean("play", isPlaying() || (engine == null && playWhenReady));
        out.putFloat("speed", speed);
        out.putInt("aspect", shape.aspect);
        out.putBoolean("orient", orientationChosen);
    }

    @Override
    protected void onStart() {
        super.onStart();
        h.removeCallbacks(ticker);
        h.post(ticker);
        if (engine == null && surfaceTexture != null) openCurrent();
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
        if (!wasPip && !isFinishing() && keepAlive() && prepared()) {
            // الصوت يكمّل في الخلفية، والخدمة ماسكة الإشعار وشاشة القفل
            savePosition();
            h.removeCallbacks(ticker);
            PlaybackService.refresh();
            return;
        }
        if (engine != null) {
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
        if (live == this) live = null;
        if (PlaybackService.controller == this) {
            PlaybackService.controller = null;
            PlaybackService.stop(this);
        }
        releasePlayer();
        frames.close();
        io.shutdown();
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
        if (clipping) {
            endClip(true);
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
            case KeyEvent.KEYCODE_MEDIA_PLAY:
                play();
                return true;
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
                pauseNow();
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

    private boolean prepared() { return engine != null && engine.ready(); }

    private void openCurrent() {
        if (uri == null || (surfaceTexture == null && !(keepAlive() && !resumed))) return;
        releasePlayer();
        completed = false;
        hideNext();
        errorPanel.setVisibility(View.GONE);
        loading(true);
        boolean system = fallback || Media.systemEngine(this) || Media.brokeOn(this, uri);
        engine = system ? null : MpvEngine.make(this);
        if (engine == null) engine = new SystemEngine(this);
        else Media.opening(this, uri);
        engine.listener = this;
        if (surface != null) engine.surface(surface, texture.getWidth(), texture.getHeight());
        // المكان اللي وقفنا عنده المرة اللي فاتت
        long saved = Media.position(this, uri), at = pendingSeek > 0 ? pendingSeek : saved > 5000 ? saved : 0;
        if (pendingSeek <= 0 && at > 0) showResumeChip(at);
        pendingSeek = -1;
        applyPicture();
        applyShape();
        applySubStyle();
        engine.open(uri, at, playWhenReady);
        updatePlayButton();
        if (subs == null) findSubtitles();
    }

    private void loading(boolean on) {
        loadingEye.animate().cancel();
        if (on) {
            loadingEye.setAlpha(1f);
            loadingEye.setVisibility(View.VISIBLE);
            loadingEye.setAlive(true);
        } else if (loadingEye.getVisibility() == View.VISIBLE) {
            loadingEye.setOpen(0, true);
            loadingEye.animate().alpha(0).setDuration(240).withEndAction(() -> {
                loadingEye.setAlive(false);
                loadingEye.setVisibility(View.GONE);
                loadingEye.setOpen(1, false);
            }).start();
        }
        if (centerBar != null) centerBar.setVisibility(on ? View.INVISIBLE : View.VISIBLE);
    }

    // ---------- اللي بيقوله المحرّك ----------

    @Override
    public void onReady() {
        if (engine instanceof SystemEngine) loading(false);
        applyAudio();
        engine.speed(speed);
        engine.audioDelay(audioDelay);
        speedChip.setText(speedLabel(speed));
        applyShape();
        if (playWhenReady) started();
        updatePlayButton();
        showControls();
        updatePip();
    }

    @Override
    public void onSize(int w, int hh) {
        if (videoW == w && videoH == hh) return;
        videoW = w;
        videoH = hh;
        applyShape();
        chooseOrientation();
        updatePip();
    }

    @Override
    public void onBuffering(boolean on) {
        loading(on);
        if (!on && engine instanceof MpvEngine) Media.opening(this, null);
    }

    @Override
    public void onTracks() {
        if (engine != null) timeBar.setMarks(marks, engine.chapters());
    }

    @Override
    public void onState() {
        updatePlayButton();
        updatePip();
    }

    @Override
    public void onError() {
        Media.opening(this, null);
        if (engine instanceof MpvEngine && !fallback) {
            // يمكن محرّك الموبايل يقدر عليه
            fallback = true;
            openCurrent();
            return;
        }
        releasePlayer();
        loading(false);
        errorPanel.setVisibility(View.VISIBLE);
        errorEye.setOpen(1, false);
        errorEye.setOpen(.28f, true);
        errorText.setText("مش قادر أشغّل الفيديو ده\nممكن يكون الملف بايظ أو مش فيديو");
        showControls();
        h.removeCallbacks(hideControls);
    }

    private void releasePlayer() {
        if (engine != null) {
            engine.listener = null;
            engine.close();
            if (engine instanceof MpvEngine) {
                engine.surface(null, 0, 0);
                Media.opening(this, null);
            }
            engine = null;
        }
        boosting = false;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private boolean isPlaying() { return engine != null && engine.playing(); }

    private long currentPosition() {
        if (engine != null) return engine.position();
        return pendingSeek > 0 ? pendingSeek : 0;
    }

    private long duration() { return engine == null ? 0 : engine.duration(); }

    private void play() {
        if (!prepared()) {
            playWhenReady = true;
            if (engine != null) engine.play();
            return;
        }
        hideNext();
        if (completed) {
            completed = false;
            seekTo(0, true);
        }
        playWhenReady = true;
        engine.play();
        started();
    }

    /** بدأ يشتغل فعلًا: ناخد الصوت لينا، والشاشة تفضل منوّرة. */
    private void started() {
        requestFocus();
        engine.speed(boosting ? boost : speed);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (keepAlive()) ensureService();
        updatePlayButton();
        scheduleHide();
        updatePip();
    }

    private void pause() {
        if (engine != null) engine.pause();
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

    private void seekTo(long ms, boolean exact) {
        if (!prepared()) {
            pendingSeek = ms;
            return;
        }
        long d = duration();
        if (d > 0) ms = Math.max(0, Math.min(ms, d - 200));
        completed = false;
        hideNext();
        engine.seek(ms, exact);
        updateProgress(ms);
    }

    private void seekBy(long delta) {
        seekTo(currentPosition() + delta, true);
    }

    @Override
    public void onEnded() {
        if (completed) return;
        completed = true;
        long d = duration();
        Media.savePosition(this, uri, name, d, d);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (sleepAt == -1) {
            sleepDone();
            return;
        }
        boolean single = playlist.size() <= 1;
        if (repeat == Media.REPEAT_ONE || (repeat == Media.REPEAT_ALL && single)) {
            completed = false;
            seekTo(0, true);
            play();
            return;
        }
        boolean last = index + 1 >= playlist.size();
        if (repeat == Media.REPEAT_ALL && last) {
            showHud(GlyphDrawable.REPEAT, "من الأول", -1);
            playIndex(0);
            return;
        }
        if (!last && Media.nextCard(this) && (!inPip || repeat == Media.REPEAT_ALL)) {
            if (resumed && !inPip) {
                showNext();
                return;
            }
            playIndex(index + 1);
            return;
        }
        updatePlayButton();
        showControls();
        h.removeCallbacks(hideControls);
        updatePip();
    }

    private void playIndex(int i) {
        if (i < 0 || i >= playlist.size() || i == index) return;
        savePosition();
        index = i;
        Media.Video v = playlist.get(i);
        uri = v.uri;
        name = v.name;
        pendingSeek = -1;
        playWhenReady = true;
        fresh();
        openCurrent();
    }

    /** كل كام ثانية، عشان المكان ميضيعش لو الموبايل قفل التطبيق فجأة. */
    private final Runnable keeper = new Runnable() {
        @Override
        public void run() {
            if (isPlaying()) savePosition();
            h.postDelayed(this, 4000);
        }
    };

    private void savePosition() {
        if (uri == null || !prepared() || completed) return;
        long d = duration();
        if (d > 0) Media.savePosition(this, uri, name, currentPosition(), d);
    }

    // ---------- اللي جاي ----------

    private static final int NEXT_WAIT = 5000;
    private long nextFrom;

    private final Runnable nextTick = new Runnable() {
        @Override
        public void run() {
            long gone = SystemClock.uptimeMillis() - nextFrom;
            nextBar.set(gone / (float) NEXT_WAIT);
            if (gone >= NEXT_WAIT) playIndex(index + 1);
            else h.postDelayed(this, 40);
        }
    };

    private void showNext() {
        Media.Video v = playlist.get(index + 1);
        nextName.setText(Series.parse(v.name) != null ? Series.label(v) : Ui.title(v.name));
        setControlsVisible(false);
        nextCard.setVisibility(View.VISIBLE);
        nextCard.setAlpha(0);
        nextCard.setTranslationY(dp(40));
        nextCard.animate().alpha(1).translationY(0).setDuration(320).setInterpolator(new android.view.animation.OvershootInterpolator(1.4f)).start();
        nextFrom = SystemClock.uptimeMillis();
        h.post(nextTick);
        updatePlayButton();
    }

    private void hideNext() {
        h.removeCallbacks(nextTick);
        if (nextCard != null) nextCard.setVisibility(View.GONE);
    }

    // ---------- الصوت ----------

    private final AudioManager.OnAudioFocusChangeListener focus = new AudioManager.OnAudioFocusChangeListener() {
        @Override
        public void onAudioFocusChange(int change) {
            if (engine == null) return;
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
                    applyAudio();
                    break;
                case AudioManager.AUDIOFOCUS_GAIN:
                    ducked = false;
                    applyAudio();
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
                if (engine != null) {
                    engine.surface(surface, w, hh); // راجع من الخلفية: نرجّع الصورة على نفس المشغّل
                    applyShape();
                } else {
                    openCurrent();
                }
            }
            @Override
            public void onSurfaceTextureSizeChanged(SurfaceTexture st, int w, int hh) {
                if (engine instanceof MpvEngine) engine.surface(surface, w, hh);
                applyShape();
            }
            @Override
            public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
                if (prepared() && keepAlive() && !isFinishing()) {
                    engine.surface(null, 0, 0); // الصورة راحت بس الصوت يكمّل
                } else {
                    if (engine != null) pendingSeek = currentPosition();
                    releasePlayer();
                }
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
        subtitleView.setPadding(dp(8), dp(2), dp(8), dp(3));
        subtitleView.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        subtitleView.setVisibility(View.GONE);
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        slp.setMargins(dp(24), 0, dp(24), dp(28));
        root.addView(subtitleView, slp);

        View gestureLayer = new View(this);
        setupGestures(gestureLayer);
        root.addView(gestureLayer, match());

        flashLeft = new Ripple(this, -1);
        flashRight = new Ripple(this, 1);
        root.addView(flashLeft, match());
        root.addView(flashRight, match());

        controls = new FrameLayout(this);
        buildControls();
        root.addView(controls, match());

        loadingEye = new EyeView(this);
        loadingEye.setVisibility(View.GONE);
        root.addView(loadingEye, new FrameLayout.LayoutParams(dp(104), dp(100), Gravity.CENTER));

        hud = new LinearLayout(this);
        hud.setOrientation(LinearLayout.VERTICAL);
        hud.setGravity(Gravity.CENTER);
        hud.setPadding(dp(20), dp(14), dp(20), dp(14));
        hud.setBackground(Ui.round(0xE00E0F10, dp(20)));
        hudIcon = new ImageView(this);
        hud.addView(hudIcon, new LinearLayout.LayoutParams(dp(30), dp(30)));
        hudText = Ui.text(this, "", 15, Ui.TEXT, Ui.MEDIUM);
        hudText.setGravity(Gravity.CENTER);
        hudText.setLineSpacing(0, 1.2f);
        hudText.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        LinearLayout.LayoutParams htp = new LinearLayout.LayoutParams(-2, -2);
        htp.topMargin = dp(6);
        hud.addView(hudText, htp);
        hudBar = new Bar(this);
        LinearLayout.LayoutParams hbp = new LinearLayout.LayoutParams(dp(150), dp(4));
        hbp.topMargin = dp(10);
        hud.addView(hudBar, hbp);
        hud.setVisibility(View.GONE);
        root.addView(hud, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));

        boostPill = Ui.text(this, "", 14, Ui.BG, Ui.BOLD);
        boostPill.setBackground(Ui.round(Ui.SILVER, dp(18)));
        boostPill.setPadding(dp(16), dp(8), dp(16), dp(8));
        boostPill.setVisibility(View.GONE);
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        bp.topMargin = dp(60);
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
        unlockBtn.setOnClickListener(v -> {
            locked = false;
            Ui.tick(v, true);
            unlockBtn.setVisibility(View.GONE);
            showHud(GlyphDrawable.UNLOCK, "اتفتح القفل", -1);
            showControls();
        });
        FrameLayout.LayoutParams ulp = new FrameLayout.LayoutParams(dp(54), dp(54), Gravity.CENTER_VERTICAL | Gravity.LEFT);
        ulp.leftMargin = dp(28);
        root.addView(unlockBtn, ulp);

        resumeChip = Ui.text(this, "", 13, Ui.TEXT, Ui.MEDIUM);
        resumeChip.setBackground(Ui.ripple(Ui.stroke(0xE00E0F10, Ui.LEAD_LIGHT, dp(1), dp(18)), dp(18)));
        resumeChip.setPadding(dp(14), dp(9), dp(14), dp(9));
        resumeChip.setTextDirection(View.TEXT_DIRECTION_RTL);
        resumeChip.setVisibility(View.GONE);
        resumeChip.setOnClickListener(v -> {
            seekTo(0, true);
            resumeChip.setVisibility(View.GONE);
            showHud(GlyphDrawable.REPLAY, "من الأول", -1);
        });
        FrameLayout.LayoutParams rlp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.LEFT);
        rlp.setMargins(dp(20), 0, 0, dp(128));
        root.addView(resumeChip, rlp);

        buildBubble();
        buildNext();
        buildError();

        root.setOnApplyWindowInsetsListener((v, insets) -> {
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
        });
        return root;
    }

    private void buildBubble() {
        bubble = new LinearLayout(this);
        bubble.setOrientation(LinearLayout.VERTICAL);
        bubble.setGravity(Gravity.CENTER_HORIZONTAL);
        bubble.setPadding(dp(3), dp(3), dp(3), dp(6));
        bubble.setBackground(Ui.stroke(0xF00E0F10, Ui.LEAD_LIGHT, dp(1), dp(14)));
        bubbleImage = new ImageView(this);
        bubbleImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Ui.clipRound(bubbleImage, dp(11));
        bubbleImage.setBackgroundColor(Ui.SURFACE_2);
        bubble.addView(bubbleImage, new LinearLayout.LayoutParams(dp(150), dp(84)));
        bubbleText = Ui.text(this, "", 13.5f, Color.WHITE, Ui.BOLD);
        bubbleText.setGravity(Gravity.CENTER);
        bubbleText.setPadding(dp(8), dp(5), dp(8), 0);
        bubbleText.setMaxWidth(dp(190));
        bubble.addView(bubbleText);
        bubble.setVisibility(View.GONE);
        root.addView(bubble, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.LEFT));
    }

    private void onFrame(long at, Bitmap b) {
        if (bubble.getVisibility() != View.VISIBLE) return;
        bubbleImage.setImageBitmap(b);
    }

    private void moveBubble(long ms) {
        String t = Ui.time(ms);
        for (Media.Mark m : marks) if (m.at == ms && !m.name.isEmpty()) t += "\n" + m.name;
        if (engine != null) for (Engine.Chapter c : engine.chapters()) if (c.at == ms && ms > 0) t += "\n" + c.title;
        bubbleText.setText(t);
        if (bubble.getVisibility() != View.VISIBLE) {
            boolean can = Native.OK && (videoW > 0);
            bubbleImage.setVisibility(can ? View.VISIBLE : View.GONE);
            if (can) {
                float k = videoW / (float) videoH;
                ViewGroup.LayoutParams lp = bubbleImage.getLayoutParams();
                lp.height = dp(k < 1 ? 128 : 92);
                lp.width = Math.max(dp(66), Math.min(dp(200), Math.round(lp.height * k)));
                bubbleImage.setLayoutParams(lp);
                bubbleImage.setImageDrawable(null);
            }
            bubble.setVisibility(View.VISIBLE);
            bubble.setAlpha(0);
            bubble.setScaleX(.8f);
            bubble.setScaleY(.8f);
            bubble.animate().alpha(1).scaleX(1).scaleY(1).setDuration(140).start();
        }
        bubble.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        int w = bubble.getMeasuredWidth(), hh = bubble.getMeasuredHeight();
        int[] a = new int[2], b = new int[2];
        timeBar.getLocationInWindow(a);
        root.getLocationInWindow(b);
        float x = a[0] - b[0] + timeBar.xOf(ms) - w / 2f;
        bubble.setTranslationX(Math.max(dp(8), Math.min(root.getWidth() - w - dp(8), x)));
        bubble.setTranslationY(a[1] - b[1] - hh - dp(6));
        frames.ask(ms);
    }

    private void hideBubble() {
        frames.idle();
        bubble.animate().alpha(0).setDuration(140).withEndAction(() -> bubble.setVisibility(View.GONE)).start();
    }

    private void buildNext() {
        nextCard = new LinearLayout(this);
        nextCard.setOrientation(LinearLayout.VERTICAL);
        nextCard.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        nextCard.setPadding(dp(18), dp(16), dp(18), dp(16));
        nextCard.setBackground(Ui.stroke(0xF217191B, Ui.LEAD_LIGHT, dp(1), dp(22)));
        nextCard.setClickable(true);
        nextCard.addView(Ui.text(this, "اللي بعده", 12.5f, Ui.TEXT_2, Ui.MEDIUM));
        nextName = Ui.text(this, "", 17, Ui.TEXT, Ui.BOLD);
        nextName.setMaxLines(2);
        nextName.setEllipsize(TextUtils.TruncateAt.END);
        nextName.setPadding(0, dp(4), 0, dp(12));
        nextCard.addView(nextName);
        nextBar = new Bar(this);
        nextCard.addView(nextBar, new LinearLayout.LayoutParams(-1, dp(4)));
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, dp(14), 0, 0);
        TextView go = Ui.text(this, "شغّله دلوقتي", 14, Ui.BG, Ui.MEDIUM);
        go.setGravity(Gravity.CENTER);
        go.setPadding(dp(16), dp(11), dp(16), dp(11));
        go.setBackground(Ui.ripple(Ui.round(Ui.SILVER, dp(14)), dp(14)));
        go.setOnClickListener(v -> playIndex(index + 1));
        row.addView(go, new LinearLayout.LayoutParams(0, -2, 1));
        TextView no = Ui.text(this, "خليني هنا", 14, Ui.TEXT, Ui.MEDIUM);
        no.setGravity(Gravity.CENTER);
        no.setPadding(dp(16), dp(11), dp(16), dp(11));
        no.setBackground(Ui.ripple(Ui.stroke(Ui.SURFACE_2, Ui.LEAD, dp(1), dp(14)), dp(14)));
        no.setOnClickListener(v -> {
            hideNext();
            showControls();
            h.removeCallbacks(hideControls);
        });
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, -2, 1);
        np.setMarginStart(dp(10));
        row.addView(no, np);
        nextCard.addView(row);
        nextCard.setVisibility(View.GONE);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(dp(320), -2, Gravity.BOTTOM | Gravity.RIGHT);
        p.setMargins(dp(20), dp(20), dp(24), dp(28));
        root.addView(nextCard, p);
    }

    private void buildError() {
        errorPanel = new LinearLayout(this);
        errorPanel.setOrientation(LinearLayout.VERTICAL);
        errorPanel.setGravity(Gravity.CENTER);
        errorPanel.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        errorEye = new EyeView(this);
        errorPanel.addView(errorEye, new LinearLayout.LayoutParams(dp(120), dp(116)));
        errorText = Ui.text(this, "", 15, Ui.TEXT_2, Ui.REGULAR);
        errorText.setGravity(Gravity.CENTER);
        errorText.setLineSpacing(0, 1.35f);
        LinearLayout.LayoutParams etp = new LinearLayout.LayoutParams(-2, -2);
        etp.topMargin = dp(14);
        errorPanel.addView(errorText, etp);
        TextView back = Ui.text(this, "رجوع", 15, Ui.BG, Ui.MEDIUM);
        back.setPadding(dp(26), dp(11), dp(26), dp(11));
        back.setBackground(Ui.ripple(Ui.round(Ui.SILVER, dp(22)), dp(22)));
        back.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams ebp = new LinearLayout.LayoutParams(-2, -2);
        ebp.topMargin = dp(18);
        errorPanel.addView(back, ebp);
        errorPanel.setBackgroundColor(Color.BLACK);
        errorPanel.setVisibility(View.GONE);
        root.addView(errorPanel, match());
    }

    private void buildControls() {
        // الشريط العلوي
        topBar = new LinearLayout(this);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(6), dp(8), dp(6), dp(24));
        topBar.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xC0000000, 0x00000000}));
        topBar.addView(topButton(GlyphDrawable.BACK, "رجوع", v -> finish()));
        titleView = Ui.text(this, "", 15.5f, Color.WHITE, Ui.MEDIUM);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        titleView.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        titleView.setPadding(dp(6), 0, dp(6), 0);
        topBar.addView(titleView, new LinearLayout.LayoutParams(0, -2, 1));
        sleepChip = Ui.text(this, "", 12.5f, Ui.BG, Ui.BOLD);
        sleepChip.setBackground(Ui.ripple(Ui.round(Ui.SILVER, dp(12)), dp(12)));
        sleepChip.setPadding(dp(9), dp(4), dp(9), dp(4));
        sleepChip.setVisibility(View.GONE);
        sleepChip.setOnClickListener(v -> sleepSheet());
        LinearLayout.LayoutParams scp = new LinearLayout.LayoutParams(-2, -2);
        scp.rightMargin = dp(8);
        topBar.addView(sleepChip, scp);
        clockView = Ui.text(this, "", 13, Ui.TEXT_2, Ui.MEDIUM);
        clockView.setPadding(dp(4), 0, dp(8), 0);
        topBar.addView(clockView);
        topBar.addView(topButton(GlyphDrawable.SUBTITLES, "الترجمة", v -> subtitleSheet()));
        topBar.addView(topButton(GlyphDrawable.ROTATE, "تدوير الشاشة", v -> rotate()));
        if (pipSupported()) topBar.addView(topButton(GlyphDrawable.PIP, "صورة داخل صورة", v -> enterPip()));
        topBar.addView(topButton(GlyphDrawable.MORE, "المزيد", v -> moreSheet()));
        controls.addView(topBar, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        // أزرار النص
        LinearLayout center = centerBar = new LinearLayout(this);
        center.setGravity(Gravity.CENTER);
        prevBtn = big(GlyphDrawable.PREV, 13, "السابق", v -> {
            if (currentPosition() > 5000) seekTo(0, true);
            else playIndex(index - 1);
        });
        ImageView rew = big(GlyphDrawable.REWIND, 11, "رجوع 10 ثواني", v -> { seekBy(-10000); scheduleHide(); });
        playBtn = new ImageView(this);
        playIcon = new PlayIcon(Color.WHITE);
        playBtn.setImageDrawable(playIcon);
        GradientDrawable pc = new GradientDrawable();
        pc.setShape(GradientDrawable.OVAL);
        pc.setColor(0x660E0F10);
        pc.setStroke(dp(1.5f), 0x80D3D7DB);
        playBtn.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), pc, null));
        playBtn.setPadding(dp(23), dp(23), dp(23), dp(23));
        playBtn.setContentDescription("تشغيل/إيقاف");
        Ui.springy(playBtn);
        playBtn.setOnClickListener(v -> { Ui.tick(v, false); togglePlay(); });
        ImageView fwd = big(GlyphDrawable.FORWARD, 11, "قدّام 10 ثواني", v -> { seekBy(10000); scheduleHide(); });
        nextBtn = big(GlyphDrawable.NEXT, 13, "التالي", v -> playIndex(index + 1));
        center.addView(prevBtn, sq(52, 10));
        center.addView(rew, sq(52, 10));
        center.addView(playBtn, sq(78, 14));
        center.addView(fwd, sq(52, 10));
        center.addView(nextBtn, sq(52, 10));
        controls.addView(center, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));

        // الشريط السفلي
        bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.VERTICAL);
        bottomBar.setPadding(dp(10), dp(28), dp(10), dp(10));
        bottomBar.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xD0000000, 0x00000000}));
        LinearLayout seekRow = new LinearLayout(this);
        seekRow.setGravity(Gravity.CENTER_VERTICAL);
        posView = Ui.text(this, "00:00", 13, Color.WHITE, Ui.MEDIUM);
        durView = Ui.text(this, "00:00", 13, Ui.TEXT_2, Ui.MEDIUM);
        posView.setPadding(dp(4), 0, 0, 0);
        durView.setPadding(0, 0, dp(4), 0);
        timeBar = new TimeBar(this);
        timeBar.listener = new TimeBar.Listener() {
            @Override
            public void onScrubStart() { h.removeCallbacks(hideControls); }
            @Override
            public void onScrub(long ms) {
                posView.setText(Ui.time(ms));
                moveBubble(ms);
            }
            @Override
            public void onScrubEnd(long ms) {
                hideBubble();
                seekTo(ms, true);
                scheduleHide();
            }
            @Override
            public void onRange(long a, long b, boolean done) {
                clipA = a;
                clipB = b;
                clipLabel();
                if (done && clipLoop) engine.loop(clipA, clipB);
            }
        };
        seekRow.addView(posView);
        seekRow.addView(timeBar, new LinearLayout.LayoutParams(0, dp(44), 1));
        seekRow.addView(durView);
        bottomBar.addView(seekRow);

        tools = new LinearLayout(this);
        tools.setGravity(Gravity.CENTER_VERTICAL);
        tool(GlyphDrawable.UNLOCK, "قفل الشاشة", v -> lockScreen());
        repeatBtn = tool(GlyphDrawable.REPEAT_OFF, "التكرار", v -> cycleRepeat());
        markBtn = tool(GlyphDrawable.MARK, "حط علامة", v -> toggleMark());
        markBtn.setOnLongClickListener(v -> { marksSheet(); return true; });
        tool(GlyphDrawable.CUT, "قص مقطع", v -> startClip());
        updateRepeatButton();
        tools.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        speedChip = chip("1×", GlyphDrawable.SPEED);
        speedChip.setContentDescription("سرعة التشغيل");
        speedChip.setOnClickListener(v -> speedSheet());
        tools.addView(speedChip);
        aspectBtn = tool(GlyphDrawable.ASPECT, "أبعاد الصورة", v -> cycleAspect());
        bottomBar.addView(tools, new LinearLayout.LayoutParams(-1, dp(46)));

        clipBar = new LinearLayout(this);
        clipBar.setOrientation(LinearLayout.VERTICAL);
        clipBar.setVisibility(View.GONE);
        LinearLayout c1 = new LinearLayout(this);
        c1.setGravity(Gravity.CENTER_VERTICAL);
        c1.addView(topButton(GlyphDrawable.CLOSE, "اقفل القص", v -> endClip(true)));
        c1.addView(topButton(GlyphDrawable.STEP_BACK, "صورة لورا", v -> step(-1)));
        c1.addView(topButton(GlyphDrawable.STEP_NEXT, "صورة لقدّام", v -> step(1)));
        clipText = Ui.text(this, "", 13.5f, Color.WHITE, Ui.MEDIUM);
        clipText.setGravity(Gravity.CENTER);
        clipText.setTextDirection(View.TEXT_DIRECTION_LTR);
        c1.addView(clipText, new LinearLayout.LayoutParams(0, -2, 1));
        c1.addView(topButton(GlyphDrawable.EDGE_A, "ابدأ من هنا", v -> edge(true)));
        c1.addView(topButton(GlyphDrawable.EDGE_B, "اقف هنا", v -> edge(false)));
        clipBar.addView(c1);
        LinearLayout c2 = new LinearLayout(this);
        c2.setGravity(Gravity.CENTER);
        c2.setPadding(0, dp(2), 0, dp(4));
        loopChip = chip("كرّره", GlyphDrawable.REPEAT);
        loopChip.setOnClickListener(v -> loopClip());
        TextView s1 = chip("احفظه فيديو", GlyphDrawable.SAVE), s2 = chip("صوت بس", GlyphDrawable.HEADPHONES);
        s1.setOnClickListener(v -> saveClip(false));
        s2.setOnClickListener(v -> saveClip(true));
        for (TextView t : new TextView[]{loopChip, s2, s1}) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
            p.setMargins(dp(5), 0, dp(5), 0);
            c2.addView(t, p);
        }
        clipBar.addView(c2);
        bottomBar.addView(clipBar);

        controls.addView(bottomBar, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        updatePlayButton();
    }

    private ImageView tool(int glyph, String desc, View.OnClickListener l) {
        ImageView b = Ui.iconButton(this, glyph, 44, 11, Color.WHITE);
        b.setContentDescription(desc);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(44), dp(44));
        p.rightMargin = dp(2);
        tools.addView(b, p);
        return b;
    }

    private ImageView big(int glyph, int pad, String desc, View.OnClickListener l) {
        ImageView b = Ui.iconButton(this, glyph, 52, pad, Color.WHITE);
        b.setContentDescription(desc);
        b.setOnClickListener(l);
        Ui.springy(b);
        return b;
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

    private void updatePlayButton() {
        if (playBtn == null) return;
        if (completed) playBtn.setImageDrawable(new GlyphDrawable(GlyphDrawable.REPLAY, Color.WHITE));
        else {
            if (playBtn.getDrawable() != playIcon) playBtn.setImageDrawable(playIcon);
            playIcon.setPlaying(isPlaying(), controlsShown);
        }
        PlaybackService.refresh();
    }

    private void updateNavButtons() {
        if (prevBtn == null) return;
        nextBtn.setAlpha(index + 1 < playlist.size() ? 1f : 0.35f);
        nextBtn.setEnabled(index + 1 < playlist.size());
    }

    private final Runnable hideControls = () -> { if (isPlaying() && !timeBar.scrubbing() && !clipping) setControlsVisible(false); };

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
        boolean was = controlsShown;
        controlsShown = show;
        for (View v : new View[]{topBar, bottomBar, centerBar}) v.animate().cancel();
        if (show) {
            controls.setVisibility(View.VISIBLE);
            if (!was) { topBar.setTranslationY(-dp(26)); bottomBar.setTranslationY(dp(26)); centerBar.setScaleX(.9f); centerBar.setScaleY(.9f); }
            topBar.animate().alpha(1).translationY(0).setDuration(200).start();
            bottomBar.animate().alpha(1).translationY(0).setDuration(200).start();
            centerBar.animate().alpha(1).scaleX(1).scaleY(1).setDuration(200).start();
        } else {
            topBar.animate().alpha(0).translationY(-dp(26)).setDuration(200).start();
            centerBar.animate().alpha(0).scaleX(.92f).scaleY(.92f).setDuration(200).start();
            bottomBar.animate().alpha(0).translationY(dp(26)).setDuration(200)
                    .withEndAction(() -> { if (!controlsShown) controls.setVisibility(View.GONE); }).start();
            resumeChip.setVisibility(View.GONE);
        }
        // الترجمة تطلع لفوق لما الشريط السفلي ظاهر
        subtitleView.animate().translationY(show ? -dp(96) : 0).setDuration(200).start();
        if (was != show) applySubStyle();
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

    private final Runnable hideUnlock = () -> unlockBtn.setVisibility(View.GONE);

    private void showResumeChip(long pos) {
        resumeChip.setText("كمّلنا من " + Ui.time(pos) + "، ابدأ من الأول؟");
        resumeChip.setVisibility(View.VISIBLE);
        h.postDelayed(() -> resumeChip.setVisibility(View.GONE), 6000);
    }

    // ---------- العداد ----------

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (!timeBar.scrubbing() && dragMode != SEEK) updateProgress(currentPosition());
            updateSubtitle();
            if (sleepAt > 0) sleepChip.setText(Ui.time(Math.max(0, sleepAt - SystemClock.elapsedRealtime())));
            String clock = android.text.format.DateFormat.getTimeFormat(PlayerActivity.this).format(new Date());
            if (!clock.contentEquals(clockView.getText())) clockView.setText(clock);
            h.postDelayed(this, 200);
        }
    };

    private void updateProgress(long pos) {
        if (!prepared()) return;
        long d = duration();
        timeBar.setTimes(pos, d);
        String t = Ui.time(pos), dt = Ui.time(d);
        if (!t.contentEquals(posView.getText())) posView.setText(t);
        if (!dt.contentEquals(durView.getText())) durView.setText(dt);
    }

    private void updateSubtitle() {
        CharSequence t = subs == null || !subsVisible || !prepared() || engine.drawsSubs() ? null : subs.at(currentPosition() - subOffset);
        if (t == null) {
            if (subtitleView.getVisibility() != View.GONE) subtitleView.setVisibility(View.GONE);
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
                boost = 2f;
                boostX = e.getX();
                engine.speed(boost);
                Ui.tick(root, true);
                showBoost();
            }

            @Override
            public boolean onScroll(MotionEvent e1, MotionEvent e2, float dx, float dy) {
                if (locked || scaling || e1 == null || e2.getPointerCount() > 1 || !prepared()) return false;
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
                        int now = Math.round(lvl * max);
                        if (now != audio.getStreamVolume(AudioManager.STREAM_MUSIC)) {
                            audio.setStreamVolume(AudioManager.STREAM_MUSIC, now, 0);
                            if (now == 0 || now == max) Ui.tick(root, false);
                        }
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
                if (locked || !prepared()) return false;
                scaling = true;
                dragMode = NONE;
                lastFx = d.getFocusX();
                lastFy = d.getFocusY();
                return true;
            }

            @Override
            public boolean onScale(ScaleGestureDetector d) {
                shape.zoom = Math.max(0.5f, Math.min(5f, shape.zoom * d.getScaleFactor()));
                panPxX += d.getFocusX() - lastFx;
                panPxY += d.getFocusY() - lastFy;
                lastFx = d.getFocusX();
                lastFy = d.getFocusY();
                applyShape();
                showHud(GlyphDrawable.ZOOM, "تكبير " + Math.round(shape.zoom * 100) + "%", -1);
                return true;
            }

            @Override
            public void onScaleEnd(ScaleGestureDetector d) {
                if (Math.abs(shape.zoom - 1f) < 0.06f) {
                    shape.zoom = 1f;
                    panPxX = panPxY = 0;
                    applyShape();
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
                if (a == MotionEvent.ACTION_MOVE && boosting) slideBoost(e.getX());
                if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) endDrag();
                return true;
            }
        });
    }

    private void showBoost() {
        boostPill.setText(speedLabel(boost));
        boostPill.setVisibility(View.VISIBLE);
    }

    /** وإنت ضاغط: اسحب يمين تسرّع أكتر، وشمال تبطّأ. */
    private void slideBoost(float x) {
        float want = Math.round((2f + (x - boostX) / Math.max(1, root.getWidth()) * 7f) * 4) / 4f;
        want = Math.max(.25f, Math.min(4f, want));
        if (want == boost) return;
        boost = want;
        Ui.tick(root, false);
        engine.speed(boost);
        showBoost();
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
            if (engine != null) engine.speed(speed);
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
        Ui.tick(root, false);
        (side < 0 ? flashLeft : flashRight).go(streakTotal);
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

    /** موجة الضغطتين: نص دايرة منوّر، وسهمين العلامة بيجروا ناحية الحركة. */
    private static final class Ripple extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path path = new android.graphics.Path();
        private final int side;
        private long start = -10000, total;

        Ripple(Context c, int side) {
            super(c);
            this.side = side;
            p.setTypeface(Ui.BOLD);
            p.setTextAlign(Paint.Align.CENTER);
            setVisibility(GONE);
        }

        void go(long secs) {
            total = secs;
            start = SystemClock.uptimeMillis();
            setVisibility(VISIBLE);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float t = (SystemClock.uptimeMillis() - start) / 750f, d = getResources().getDisplayMetrics().density;
            if (t >= 1) { setVisibility(GONE); return; }
            float w = getWidth(), hh = getHeight(), in = Math.min(1, t / .22f), out = t > .6f ? 1 - (t - .6f) / .4f : 1;
            in = 1 - (1 - in) * (1 - in);
            float r = hh * .85f, cx = side < 0 ? -r + w * .33f * in : w + r - w * .33f * in;
            p.setColor(Color.argb(Math.round(52 * out), 255, 255, 255));
            c.drawCircle(cx, hh / 2, r, p);
            float mx = side < 0 ? w * .15f : w * .85f, my = hh / 2;
            for (int i = 0; i < 3; i++) {
                float k = t * 3.2f - i * .28f;
                float a = k <= 0 || k >= 1.6f ? .18f : 1;
                p.setColor(Color.argb(Math.round(255 * a * out), 255, 255, 255));
                float x = mx + side * (i - 1) * 17 * d, s = 7 * d;
                path.rewind();
                path.moveTo(x + side * s, my - 12 * d);
                path.lineTo(x - side * s * .8f, my - 12 * d - s);
                path.lineTo(x - side * s * .8f, my - 12 * d + s);
                path.close();
                c.drawPath(path, p);
            }
            p.setColor(Color.argb(Math.round(255 * out), 255, 255, 255));
            p.setTextSize(16 * d);
            c.drawText(total + " ثانية", mx, my + 18 * d, p);
            postInvalidateOnAnimation();
        }
    }

    // ---------- الأبعاد والدوران ----------

    private void applyShape() {
        float vw = texture.getWidth(), vh = texture.getHeight();
        if (engine == null || vw <= 0 || vh <= 0) return;
        float dw = vw, dh = vh;
        if (videoW > 0 && videoH > 0) {
            boolean turned = shape.rotate % 180 != 0;
            float nw = turned ? videoH : videoW, nh = turned ? videoW : videoH, va = nw / nh;
            if (shape.aspect == R16_9) va = 16f / 9f;
            if (shape.aspect == R4_3) va = 4f / 3f;
            switch (shape.aspect) {
                case FILL:
                    if (vw / vh > va) { dw = vw; dh = vw / va; } else { dh = vh; dw = vh * va; }
                    break;
                case STRETCH:
                    break;
                case ORIGINAL:
                    dw = nw; dh = nh;
                    break;
                default:
                    if (vw / vh > va) { dh = vh; dw = vh * va; } else { dw = vw; dh = vw / va; }
            }
        }
        dw *= shape.zoom;
        dh *= shape.zoom;
        float maxX = Math.max(0, (dw - vw) / 2f), maxY = Math.max(0, (dh - vh) / 2f);
        panPxX = Math.max(-maxX, Math.min(maxX, panPxX));
        panPxY = Math.max(-maxY, Math.min(maxY, panPxY));
        shape.panX = panPxX / dw;
        shape.panY = panPxY / dh;
        Matrix m = new Matrix();
        if (!engine.view(shape)) {
            m.setScale((av.mirror ? -1 : 1) * dw / vw, dh / vh, vw / 2f, vh / 2f);
            m.postTranslate(panPxX, panPxY);
        }
        texture.setTransform(m);
        texture.invalidate();
    }

    private void cycleAspect() {
        shape.aspect = (shape.aspect + 1) % ASPECT_NAMES.length;
        shape.zoom = 1f;
        panPxX = panPxY = 0;
        applyShape();
        showHud(GlyphDrawable.ASPECT, ASPECT_NAMES[shape.aspect], -1);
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
        texture.post(this::applyShape);
    }

    // ---------- القايمة الإضافية ----------

    private Sheet sheet(String title) {
        h.removeCallbacks(hideControls);
        return new Sheet(this, title).onClose(() -> { hideSystemUi(); scheduleHide(); });
    }

    private void moreSheet() {
        Sheet s = sheet(null);
        s.tile(GlyphDrawable.VOICE, "صوت الليل", av.night, () -> setNight(!av.night));
        s.tile(GlyphDrawable.TIMER, "مؤقت النوم", sleepAt != 0, this::sleepSheet);
        s.tile(GlyphDrawable.MARK, "العلامات", false, this::marksSheet);
        s.tile(GlyphDrawable.CUT, "قص مقطع", clipping, this::startClip);
        s.tile(GlyphDrawable.TUNE, "الصوت والصورة", false, this::avSheet);
        s.tile(GlyphDrawable.VOLUME, "لغة الصوت", false, this::audioSheet);
        s.tile(GlyphDrawable.SUBTITLES, "الترجمة", false, this::subtitleSheet);
        s.tile(GlyphDrawable.CAMERA, "صورة من الفيديو", false, this::snapshot);
        s.tile(GlyphDrawable.HEADPHONES, "صوت بس في الخلفية", false, this::goAudioOnly);
        s.tile(GlyphDrawable.SAVE, "استخرج الصوت", false, () -> Clips.mp3(this, uri, name));
        s.tile(GlyphDrawable.FLIP, "اعكس الصورة", av.mirror, () -> {
            av.mirror = !av.mirror;
            Media.saveAv(this, av);
            applyPicture();
            applyShape();
        });
        s.tile(GlyphDrawable.ROTATE, "لف الفيديو", shape.rotate != 0, () -> {
            if (engine == null || !engine.drawsSubs()) { showHud(GlyphDrawable.ROTATE, "مش متاحة مع محرّك الموبايل", -1); return; }
            shape.rotate = (shape.rotate + 90) % 360;
            applyShape();
        });
        s.section("");
        s.go(GlyphDrawable.ENGINE, "طريقة التشغيل", engineName(), this::engineSheet);
        if (FileJobs.ours(uri)) s.go(GlyphDrawable.RENAME, "الاسم والمكان", "غيّر اسمه أو انقله أو انسخه أو امسحه", this::fileSheet);
        s.go(GlyphDrawable.INFO, "معلومات الفيديو", null, this::infoSheet);
        s.show();
    }

    private void fileSheet() {
        final Media.Video v = new Media.Video();
        v.uri = uri;
        v.name = name;
        final List<Media.Video> one = java.util.Collections.singletonList(v);
        Sheet s = sheet(Ui.title(name));
        s.tile(GlyphDrawable.RENAME, "غيّر الاسم", false, () -> files.rename(v));
        s.tile(GlyphDrawable.MOVE, "انقله", false, () -> files.transfer(one, true));
        s.tile(GlyphDrawable.COPY, "انسخه", false, () -> files.transfer(one, false));
        s.tile(GlyphDrawable.DELETE, "امسحه", false, () -> files.delete(one));
        s.show();
    }

    private String engineName() {
        return Media.systemEngine(this) ? "محرّك الموبايل" : Media.hardware(this) ? "تلقائي" : "بالمعالج";
    }

    private void engineSheet() {
        Sheet s = sheet("طريقة التشغيل");
        int now = Media.systemEngine(this) ? 2 : Media.hardware(this) ? 0 : 1;
        String[] t = {"تلقائي", "بالمعالج", "محرّك الموبايل"};
        String[] n = {"الأنسب لأغلب الفيديوهات، وأوفر للبطارية", "جرّبها لو الصورة بتقطّع أو ألوانها غلط", "بيشغّل الصيغ اللي الموبايل بيدعمها بس"};
        for (int i = 0; i < 3; i++) {
            final int k = i;
            s.choice(t[i], n[i], i == now, () -> {
                s.close();
                if (k == now) return;
                pendingSeek = currentPosition();
                playWhenReady = isPlaying();
                savePosition();
                releasePlayer();
                Media.setSystemEngine(this, k == 2);
                if (k < 2) {
                    Media.setHardware(this, k == 0);
                    MpvEngine.hardware(k == 0);
                }
                fallback = false;
                openCurrent();
            });
        }
        s.show();
    }

    private void infoSheet() {
        Sheet s = sheet("معلومات الفيديو");
        info(s, "الاسم", Ui.title(name));
        String kind = name == null ? "" : name.substring(Ui.title(name).length()).replace(".", "").toUpperCase(java.util.Locale.ROOT);
        if (!kind.isEmpty()) info(s, "النوع", kind);
        if (videoW > 0) info(s, "المقاس", "\u200e" + videoW + " × " + videoH);
        info(s, "المدة", Ui.time(duration()));
        long size = 0;
        try (android.os.ParcelFileDescriptor f = Native.open(this, uri)) { size = f.getStatSize(); } catch (Exception ignored) {}
        if (size > 0) info(s, "الحجم", Ui.size(size));
        if (engine instanceof MpvEngine) {
            String hw = engine.decoder();
            info(s, "فك الصورة", hw.isEmpty() || "no".equals(hw) ? "بالمعالج" : "بكارت الموبايل");
        } else info(s, "فك الصورة", "محرّك الموبايل");
        s.show();
    }

    private void info(Sheet s, String k, String v) {
        s.section(k);
        TextView t = s.note(v);
        t.setTextColor(Ui.TEXT);
        t.setTextIsSelectable(true);
        t.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
    }

    private void snapshot() {
        if (!prepared()) return;
        final long at = currentPosition();
        final Engine e = engine;
        final Bitmap shown = e instanceof MpvEngine ? null : texture.getBitmap();
        View white = new View(this);
        white.setBackgroundColor(Color.WHITE);
        white.setAlpha(.65f);
        root.addView(white, match());
        white.animate().alpha(0).setDuration(320).withEndAction(() -> root.removeView(white)).start();
        final String n = name;
        io.execute(() -> {
            File f = new File(getCacheDir(), "shot.png");
            f.delete();
            boolean ok = e.snapshot(f);
            if (shown != null) try (java.io.FileOutputStream o = new java.io.FileOutputStream(f)) {
                ok = shown.compress(Bitmap.CompressFormat.PNG, 100, o);
            } catch (Exception ignored) {}
            final Uri u = ok ? Clips.picture(this, f, n, at) : null;
            f.delete();
            h.post(() -> showHud(GlyphDrawable.CAMERA, u != null ? "الصورة اتحفظت مع صورك" : "الصورة متحفظتش", -1));
        });
    }

    // ---------- صوت الليل ومؤقت النوم ----------

    private void setNight(boolean on) {
        av.night = on;
        Media.saveAv(this, av);
        applyAudio();
        showHud(GlyphDrawable.VOICE, on ? "صوت الليل شغّال\nالكلام أعلى والدوشة أهدى" : "صوت الليل اتقفل", -1);
    }

    private void sleepSheet() {
        Sheet s = sheet("مؤقت النوم");
        s.note("الفيديو يقف لوحده، والصوت بيوطى واحدة واحدة قبلها.");
        int[] m = {10, 20, 30, 45, 60, 90};
        s.section("بعد كام دقيقة");
        LinearLayout row = null;
        for (int i = 0; i < m.length; i++) {
            if (i % 3 == 0) {
                row = new LinearLayout(this);
                s.body.addView(row, new LinearLayout.LayoutParams(-1, -2));
            }
            TextView c = Ui.chip(this, m[i] + " دقيقة");
            c.setPadding(0, dp(13), 0, dp(13));
            final int k = m[i];
            c.setOnClickListener(v -> { s.close(); sleepIn(k * 60000L); });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
            p.setMargins(dp(4), dp(4), dp(4), dp(4));
            row.addView(c, p);
        }
        s.button("مع آخر الفيديو ده", sleepAt == -1, () -> { s.close(); sleepIn(-1); });
        if (sleepAt != 0) s.button("الغي المؤقت", false, () -> { s.close(); sleepIn(0); });
        s.show();
    }

    private void sleepIn(long ms) {
        h.removeCallbacks(sleepTick);
        sleepGain = 1f;
        sleepAt = ms > 0 ? SystemClock.elapsedRealtime() + ms : ms;
        sleepChip.setVisibility(ms != 0 ? View.VISIBLE : View.GONE);
        if (ms == -1) sleepChip.setText("آخر الفيديو");
        if (ms > 0) h.post(sleepTick);
        applyAudio();
        showHud(GlyphDrawable.TIMER, ms > 0 ? "هيقف بعد " + ms / 60000 + " دقيقة" : ms == -1 ? "هيقف مع آخر الفيديو" : "المؤقت اتلغى", -1);
    }

    private final Runnable sleepTick = new Runnable() {
        @Override
        public void run() {
            if (sleepAt <= 0) return;
            long left = sleepAt - SystemClock.elapsedRealtime();
            if (left <= 0) {
                sleepDone();
                return;
            }
            if (left < 20000) {
                sleepGain = Math.max(.05f, left / 20000f);
                applyAudio();
            }
            h.postDelayed(this, left < 21000 ? 400 : Math.min(5000, left - 20000));
        }
    };

    private void sleepDone() {
        h.removeCallbacks(sleepTick);
        sleepAt = 0;
        playWhenReady = false;
        pause();
        sleepGain = 1f;
        applyAudio();
        sleepChip.setVisibility(View.GONE);
        showControls();
        h.removeCallbacks(hideControls);
    }

    // ---------- العلامات ----------

    private void toggleMark() {
        if (!prepared()) return;
        long at = currentPosition();
        Media.Mark near = null;
        for (Media.Mark m : marks) if (Math.abs(m.at - at) < 1500) near = m;
        Ui.tick(markBtn, true);
        markBtn.animate().rotationBy(360).setDuration(420).start();
        if (near != null) {
            marks.remove(near);
            showHud(GlyphDrawable.MARK, "العلامة اتشالت", -1);
        } else {
            Media.Mark m = new Media.Mark();
            m.at = at;
            m.name = "";
            marks.add(m);
            showHud(GlyphDrawable.MARK, "علامة عند " + Ui.time(at), -1);
        }
        saveMarks();
        scheduleHide();
    }

    private void saveMarks() {
        Media.saveMarks(this, uri, marks);
        timeBar.setMarks(marks, engine == null ? new ArrayList<>() : engine.chapters());
        timeBar.invalidate();
    }

    private void marksSheet() {
        Sheet s = sheet("العلامات والفصول");
        List<Engine.Chapter> ch = engine == null ? new ArrayList<>() : engine.chapters();
        if (marks.isEmpty() && ch.isEmpty()) {
            s.note("مفيش علامات في الفيديو ده لسه. دوس على زرار العلامة وإنت بتتفرج، وهتلاقي المكان هنا وعلى شريط الوقت.");
            s.button("حط علامة هنا", true, () -> { s.close(); toggleMark(); });
        }
        if (!marks.isEmpty()) s.section("علاماتك");
        for (final Media.Mark m : marks) {
            View r = s.go(GlyphDrawable.MARK, m.name.isEmpty() ? "علامة" : m.name, Ui.time(m.at), () -> seekTo(m.at, true));
            r.setOnLongClickListener(v -> { s.close(); markEdit(m); return true; });
        }
        if (!marks.isEmpty()) {
            TextView t = s.note("ضغطة طويلة على العلامة تسمّيها أو تمسحها.");
            t.setTextSize(12);
            t.setPadding(dp(8), dp(8), dp(8), 0);
        }
        if (!ch.isEmpty()) s.section("فصول الفيديو");
        for (final Engine.Chapter c : ch) s.go(GlyphDrawable.PLAY, c.title, Ui.time(c.at), () -> seekTo(c.at, true));
        s.show();
    }

    private void markEdit(final Media.Mark m) {
        Sheet s = sheet("علامة عند " + Ui.time(m.at));
        EditText e = new EditText(this);
        e.setText(m.name);
        e.setHint("اسم العلامة");
        e.setTypeface(Ui.REGULAR);
        e.setSingleLine(true);
        e.setTextColor(Ui.TEXT);
        e.setHintTextColor(Ui.TEXT_3);
        e.setBackground(Ui.stroke(Ui.SURFACE_2, Ui.LEAD, dp(1), dp(14)));
        e.setPadding(dp(14), dp(13), dp(14), dp(13));
        s.body.addView(e, new LinearLayout.LayoutParams(-1, -2));
        s.button("احفظ الاسم", true, () -> { m.name = e.getText().toString().trim(); saveMarks(); s.close(); });
        s.button("امسح العلامة", false, () -> { marks.remove(m); saveMarks(); s.close(); });
        s.show();
    }

    // ---------- المقطع ----------

    private void startClip() {
        if (!prepared() || duration() < 1500) return;
        clipping = true;
        long at = currentPosition(), d = duration();
        clipA = Math.max(0, Math.min(at, d - 1000));
        clipB = Math.min(d, clipA + Math.max(5000, Math.min(30000, d / 10)));
        clipLoop = false;
        styleLoop();
        tools.setVisibility(View.GONE);
        clipBar.setVisibility(View.VISIBLE);
        timeBar.setRange(true, clipA, clipB);
        clipLabel();
        setControlsVisible(true);
        applySubStyle();
        h.removeCallbacks(hideControls);
        showHud(GlyphDrawable.CUT, "اسحب الطرفين على الشريط", -1);
    }

    private void endClip(boolean tell) {
        if (!clipping) return;
        clipping = clipLoop = false;
        if (engine != null) engine.loop(-1, -1);
        timeBar.setRange(false, -1, -1);
        clipBar.setVisibility(View.GONE);
        tools.setVisibility(View.VISIBLE);
        applySubStyle();
        if (tell) scheduleHide();
    }

    private void clipLabel() {
        clipText.setText(Ui.time(clipA) + "  –  " + Ui.time(clipB) + "   (" + Ui.time(clipB - clipA) + ")");
    }

    private void edge(boolean start) {
        long at = currentPosition();
        if (start) {
            clipA = at;
            if (clipB < clipA + 500) clipB = Math.min(duration(), clipA + 10000);
        } else {
            clipB = Math.max(at, 500);
            if (clipA > clipB - 500) clipA = Math.max(0, clipB - 10000);
        }
        Ui.tick(root, true);
        timeBar.setRange(true, clipA, clipB);
        clipLabel();
        if (clipLoop) engine.loop(clipA, clipB);
    }

    private void styleLoop() {
        loopChip.setBackground(Ui.ripple(clipLoop ? Ui.round(Ui.SILVER, dp(16)) : Ui.stroke(0x40000000, 0x60FFFFFF, dp(1), dp(16)), dp(16)));
        loopChip.setTextColor(clipLoop ? Ui.BG : Color.WHITE);
        GlyphDrawable g = new GlyphDrawable(GlyphDrawable.REPEAT, clipLoop ? Ui.BG : Color.WHITE);
        g.setBounds(0, 0, dp(16), dp(16));
        loopChip.setCompoundDrawables(g, null, null, null);
    }

    private void loopClip() {
        if (engine == null) return;
        if (!engine.drawsSubs()) { showHud(GlyphDrawable.REPEAT, "مش متاحة مع محرّك الموبايل", -1); return; }
        clipLoop = !clipLoop;
        styleLoop();
        engine.loop(clipLoop ? clipA : -1, clipLoop ? clipB : -1);
        if (clipLoop) {
            seekTo(clipA, true);
            play();
            h.removeCallbacks(hideControls);
        }
    }

    private void saveClip(boolean sound) {
        long a = clipA, b = clipB;
        playWhenReady = false;
        pause();
        if (sound) Clips.mp3(this, uri, name, a, b);
        else Clips.cut(this, uri, name, a, b);
    }

    private void step(int dir) {
        if (!prepared()) return;
        playWhenReady = false;
        if (engine.drawsSubs()) engine.step(dir);
        else { pause(); seekBy(dir * 40L); }
        h.removeCallbacks(hideControls);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        Clips.onPermission(this, code, results);
        files.permission(code, results);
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
        if (!prepared()) {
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
    @Override public String titleNow() { return name == null ? "OWLVID" : Ui.title(name); }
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
        if (!resumed && engine != null) {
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

    // ---------- الصوت والصورة ----------

    private void applyAudio() {
        if (engine != null) engine.audio(av, (ducked ? 0.3f : 1f) * sleepGain);
    }

    private void applyPicture() {
        if (engine == null) return;
        engine.picture(av);
        if (engine.drawsSubs() || av.pictureDefault()) {
            texture.setLayerPaint(null);
            return;
        }
        // محرّك الموبايل: الألوان بتتظبط على السطح نفسه
        ColorMatrix cm = new ColorMatrix();
        cm.setSaturation(1f + av.saturation / 100f);
        float c = 1f + av.contrast / 100f, t = 128f * (1f - c) + av.brightness * 1.2f;
        cm.postConcat(new ColorMatrix(new float[]{c, 0, 0, 0, t, 0, c, 0, 0, t, 0, 0, c, 0, t, 0, 0, 0, 1, 0}));
        Paint p = new Paint();
        p.setColorFilter(new ColorMatrixColorFilter(cm));
        texture.setLayerPaint(p);
    }

    private void avSheet() {
        Sheet s = sheet("الصوت والصورة");
        s.section("المعادل");
        final LinearLayout chips = new LinearLayout(this);
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(chips);
        final List<TextView> all = new ArrayList<>();
        final Runnable style = () -> {
            for (int i = 0; i < all.size(); i++) {
                boolean on = eqAt(i) == Math.max(0, av.eqPreset);
                all.get(i).setBackground(Ui.ripple(on ? Ui.round(Ui.SILVER, dp(18)) : Ui.stroke(Ui.SURFACE_2, Ui.LEAD, dp(1), dp(18)), dp(18)));
                all.get(i).setTextColor(on ? Ui.BG : Ui.TEXT);
            }
        };
        for (int i = 0; i < Media.EQ_NAMES.length - 1; i++) {
            final int k = eqAt(i);
            TextView c = Ui.chip(this, Media.EQ_NAMES[k]);
            c.setOnClickListener(v -> { av.eqPreset = k == 0 ? -1 : k; applyAudio(); style.run(); });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
            p.setMarginEnd(dp(8));
            chips.addView(c, p);
            all.add(c);
        }
        style.run();
        s.body.addView(hs, new LinearLayout.LayoutParams(-1, -2));
        s.toggle("صوت الليل", "يعلّي الكلام ويهدّي الدوشة", av.night, on -> { av.night = on; applyAudio(); });
        s.slider("تعلية الصوت", 0, 100, av.boost, "%", v -> { av.boost = v; soonAudio(); });
        s.slider("تقوية البيس", 0, 100, av.bass, "%", v -> { av.bass = v; soonAudio(); });
        s.slider("توازن السماعات", -100, 100, av.balance, "bal", v -> { av.balance = v; soonAudio(); });

        s.section("الصورة");
        s.slider("السطوع", -100, 100, av.brightness, "±", v -> { av.brightness = v; soonPicture(); });
        s.slider("التباين", -100, 100, av.contrast, "±", v -> { av.contrast = v; soonPicture(); });
        s.slider("تشبّع الألوان", -100, 100, av.saturation, "±", v -> { av.saturation = v; soonPicture(); });
        s.toggle("اعكس الصورة زي المراية", null, av.mirror, on -> { av.mirror = on; applyPicture(); applyShape(); });

        s.section("التشغيل");
        s.toggle("كمّل الصوت في الخلفية", "ولما تقفل الشاشة كمان", bgAudio, this::setBgAudio);
        s.toggle("شغّل اللي بعده لوحده", "بعد عدّ خمس ثواني", Media.nextCard(this), on -> Media.setNextCard(this, on));
        s.button("رجّع الصوت والصورة لأصلهم", false, () -> {
            av = new Media.AV();
            Media.saveAv(this, av);
            applyAudio();
            applyPicture();
            applyShape();
            s.close();
        });
        s.onClose(() -> { Media.saveAv(this, av); hideSystemUi(); scheduleHide(); });
        s.show();
    }

    /** «مسطّح» زي «عادي» بالظبط، فمش بيتعرض. */
    private static int eqAt(int i) { return i < 3 ? i : i + 1; }

    // السحب بيبعت قيم كتير ورا بعض: بناخد آخر واحدة كل شوية
    private final Runnable audioSoon = this::applyAudio, pictureSoon = this::applyPicture;
    private void soonAudio() { h.removeCallbacks(audioSoon); h.postDelayed(audioSoon, 70); }
    private void soonPicture() { h.removeCallbacks(pictureSoon); h.postDelayed(pictureSoon, 40); }

    private void audioSheet() {
        Sheet s = sheet("لغة الصوت");
        List<Engine.Track> t = engine == null ? new ArrayList<>() : engine.audios();
        if (t.size() < 2) s.note(t.isEmpty() ? "مفيش صوت تاني نعرضه هنا." : "الفيديو ده فيه صوت واحد بس.");
        else for (final Engine.Track x : t) s.choice(x.label, x.extra, x.selected, () -> { engine.pickAudio(x.id); s.close(); });
        if (engine != null && engine.drawsSubs()) {
            s.section("لو الصوت سابق الصورة أو متأخر عنها");
            s.stepper("بالثانية", new long[]{audioDelay}, v -> { audioDelay = v; engine.audioDelay(v); });
        }
        s.show();
    }

    // ---------- السرعة ----------

    private void speedSheet() {
        Sheet s = sheet("سرعة التشغيل");
        LinearLayout row = null;
        for (int i = 0; i < SPEEDS.length; i++) {
            if (i % 4 == 0) {
                row = new LinearLayout(this);
                row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
                row.setWeightSum(4);
                s.body.addView(row, new LinearLayout.LayoutParams(-1, -2));
            }
            final float v = SPEEDS[i];
            boolean on = Math.abs(v - speed) < .01f;
            TextView c = Ui.chip(this, speedLabel(v));
            c.setPadding(0, dp(13), 0, dp(13));
            if (on) { c.setBackground(Ui.ripple(Ui.round(Ui.SILVER, dp(18)), dp(18))); c.setTextColor(Ui.BG); }
            c.setOnClickListener(x -> {
                speed = v;
                if (engine != null) engine.speed(v);
                speedChip.setText(speedLabel(v));
                s.close();
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
            p.setMargins(dp(4), dp(4), dp(4), dp(4));
            row.addView(c, p);
        }
        TextView t = s.note("وإنت بتتفرج: اضغط ضغطة طويلة للسرعة المضاعفة، واسحب يمين أو شمال تغيّرها.");
        t.setPadding(dp(4), dp(14), dp(4), 0);
        s.show();
    }

    private static String speedLabel(float s) {
        if (s == (int) s) return String.format(Locale.US, "%d×", (int) s);
        return String.format(Locale.US, "%s×", Float.toString(s));
    }

    // ---------- الترجمة ----------

    private void applySubStyle() {
        if (engine == null) return;
        int pos = Media.subPos(this);
        // الترجمة بتطلع شوية لما الأزرار تظهر، عشان متبقاش تحتها
        engine.subStyle(Media.subtitleSize(this) / 20f, controlsShown && !inPip ? Math.min(pos, clipping ? 68 : 82) : pos, Media.subBox(this), subsVisible);
        // والترجمة التانية بتنزل من تحت اسم الفيديو، بمساحة سطرين
        int w = root.getWidth(), hh = root.getHeight(), under = 0;
        if (controlsShown && !inPip && hh > 0) under = Math.min(60, Math.round(100f * (topBar.getBottom() + .17f * Media.subtitleSize(this) / 20f * Math.min(hh, w * 9f / 16)) / hh));
        engine.liftSecond(under);
        subtitleView.setTextSize(Media.subtitleSize(this));
        subtitleView.setBackground(Media.subBox(this) ? Ui.round(0xB0000000, dp(6)) : null);
    }

    private void subtitleSheet() {
        Sheet s = sheet("الترجمة");
        boolean own = engine != null && engine.drawsSubs();
        final List<Engine.Track> t = own ? engine.subs() : new ArrayList<>();
        s.go(GlyphDrawable.FOLDER, "افتح ملف ترجمة", null, this::pickSubtitle);
        if (own && !t.isEmpty()) {
            boolean any = false;
            for (Engine.Track x : t) any |= x.selected;
            s.section("الترجمة اللي تحت");
            s.choice("من غير ترجمة", null, !any, () -> { engine.pickSub(0); s.close(); });
            for (final Engine.Track x : t) s.choice(x.label, x.extra, x.selected, () -> {
                subsVisible = true;
                applySubStyle();
                engine.pickSub(x.id);
                s.close();
            });
            if (t.size() > 1) {
                boolean two = false;
                for (Engine.Track x : t) two |= x.second;
                s.section("ترجمة تانية فوق");
                s.choice("من غير", null, !two, () -> { engine.pickSecondSub(0); s.close(); });
                for (final Engine.Track x : t) if (!x.selected) s.choice(x.label, x.extra, x.second, () -> { engine.pickSecondSub(x.id); s.close(); });
            }
        } else if (!own && subs != null) {
            s.toggle("اعرض الترجمة", null, subsVisible, on -> subsVisible = on);
        } else {
            s.note("مفيش ترجمة في الفيديو ده. لو عندك ملف ترجمة افتحه، وهيفتح معاه لوحده المرة الجاية.");
        }
        if (subs != null || !t.isEmpty()) {
            s.section("شكلها");
            s.stepper("التوقيت بالثانية", new long[]{subOffset}, v -> { subOffset = v; if (engine != null) engine.subDelay(v); });
            s.slider("الحجم", 50, 250, Math.round(Media.subtitleSize(this) * 5), "%", v -> { Media.setSubStyle(this, v / 5f, Media.subPos(this), Media.subBox(this)); applySubStyle(); });
            if (own) s.slider("المكان", 40, 100, Media.subPos(this), "%", v -> { Media.setSubStyle(this, Media.subtitleSize(this), v, Media.subBox(this)); engine.subStyle(Media.subtitleSize(this) / 20f, v, Media.subBox(this), subsVisible); });
            s.toggle("خلفية سودا ورا الكلام", null, Media.subBox(this), on -> { Media.setSubStyle(this, Media.subtitleSize(this), Media.subPos(this), on); applySubStyle(); });
        }
        s.show();
    }

    private void pickSubtitle() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        i.setType("*/*");
        try {
            startActivityForResult(i, REQ_SUBTITLE);
        } catch (Exception e) {
            showHud(GlyphDrawable.SUBTITLES, "مفيش برنامج لاختيار الملفات", -1);
        }
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (files.result(code, result)) return;
        if (code != REQ_SUBTITLE || result != RESULT_OK || data == null || data.getData() == null) return;
        Uri u = data.getData();
        try { getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (Exception ignored) {}
        loadSubtitles(u, true);
    }

    private void loadSubtitles(final Uri u, final boolean announce) {
        final Uri video = uri;
        io.execute(() -> {
            Subtitles s = null;
            File f = null;
            try {
                f = Subtitles.utf8(this, u);
                s = Subtitles.load(this, u);
            } catch (Throwable ignored) {}
            final Subtitles parsed = s;
            final File file = f;
            h.post(() -> {
                if (!video.equals(uri) || isDestroyed()) return;
                addSubtitles(parsed, file, u, announce, 0);
            });
        });
    }

    private void addSubtitles(Subtitles s, File f, Uri from, boolean announce, int tries) {
        if (engine != null && !engine.ready() && tries < 50) {
            h.postDelayed(() -> addSubtitles(s, f, from, announce, tries + 1), 200); // استنى الفيديو يفتح الأول
            return;
        }
        final Uri video = uri;
        final Engine e = engine;
        if (e != null && e.drawsSubs()) {
            if (f == null) {
                if (announce) showHud(GlyphDrawable.SUBTITLES, "مش قادر أفتح الملف ده", -1);
                return;
            }
            io.execute(() -> {
                boolean ok = e.addSub(f.getAbsolutePath());
                h.post(() -> {
                    if (!video.equals(uri)) return;
                    if (ok) {
                        Media.setSubFile(this, video, from);
                        subsVisible = true;
                        applySubStyle();
                    }
                    if (announce) showHud(GlyphDrawable.SUBTITLES, ok ? "الترجمة اشتغلت" : "الملف ده مش ترجمة", -1);
                });
            });
            return;
        }
        if (s == null || s.cues.isEmpty()) {
            if (announce) showHud(GlyphDrawable.SUBTITLES, "الملف ده مش ترجمة", -1);
            return;
        }
        subs = s;
        subOffset = 0;
        subsVisible = true;
        Media.setSubFile(this, video, from);
        if (announce) showHud(GlyphDrawable.SUBTITLES, "الترجمة اشتغلت", -1);
    }

    /** الترجمة اللي اتفتحت مع الفيديو ده قبل كده، أو ملف بنفس اسمه جنبه لو مسموح نقراه. */
    @SuppressWarnings("deprecation")
    private void findSubtitles() {
        Uri before = Media.subFile(this, uri);
        if (before != null) {
            loadSubtitles(before, false);
            return;
        }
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
        for (String ext : new String[]{".srt", ".ar.srt", ".ara.srt", ".ass", ".ar.ass", ".ssa", ".vtt"}) {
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
        texture.post(this::applyShape);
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
