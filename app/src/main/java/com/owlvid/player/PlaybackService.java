package com.owlvid.player;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Color;
import android.graphics.drawable.Icon;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.IBinder;

/**
 * خدمة التشغيل في الخلفية: بتخلّي الصوت شغّال لما تخرج من التطبيق أو تقفل الشاشة،
 * وبتحط أزرار التحكم في الإشعارات وعلى شاشة القفل.
 * المشغّل نفسه فاضل في PlayerActivity، والخدمة بتكلّمه عن طريق Controller.
 */
public class PlaybackService extends Service {

    interface Controller {
        boolean isPlayingNow();
        void playNow();
        void pauseNow();
        void nextNow();
        void prevNow();
        void seekNow(long ms);
        void stopFromNotification();
        String titleNow();
        long positionNow();
        long durationNow();
        boolean hasNext();
        boolean hasPrev();
    }

    static Controller controller;
    private static PlaybackService instance;

    private static final String CHANNEL = "playback";
    private static final int NOTIF_ID = 42;
    private static final String ACTION_CMD = "com.owlvid.player.CMD";
    private static final int CMD_TOGGLE = 1, CMD_NEXT = 2, CMD_PREV = 3, CMD_STOP = 4;

    private MediaSession session;

    // ---------- من المشغّل ----------

    /** يبدأ الخدمة. لازم يتنادى والشاشة ظاهرة (قيود أندرويد على الخدمات). */
    static void start(Context c) {
        Intent i = new Intent(c, PlaybackService.class);
        try {
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
            else c.startService(i);
        } catch (Exception ignored) {
        }
    }

    static boolean running() {
        return instance != null;
    }

    /** يحدّث الإشعار وحالة شاشة القفل. */
    static void refresh() {
        if (instance != null) instance.update();
    }

    static void stop(Context c) {
        if (instance != null) {
            instance.shutdown();
        } else {
            c.stopService(new Intent(c, PlaybackService.class));
        }
    }

    // ---------- الخدمة ----------

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "التشغيل في الخلفية", NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(ch);
        }
        session = new MediaSession(this, "OWLVID");
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { if (controller != null) controller.playNow(); }
            @Override public void onPause() { if (controller != null) controller.pauseNow(); }
            @Override public void onSkipToNext() { if (controller != null) controller.nextNow(); }
            @Override public void onSkipToPrevious() { if (controller != null) controller.prevNow(); }
            @Override public void onSeekTo(long pos) { if (controller != null) controller.seekNow(pos); }
            @Override public void onStop() { if (controller != null) controller.stopFromNotification(); }
        });
        Intent open = new Intent(this, PlayerActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        session.setSessionActivity(PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        session.setActive(true);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_CMD.equals(intent.getAction()) && controller != null) {
            switch (intent.getIntExtra("cmd", 0)) {
                case CMD_TOGGLE:
                    if (controller.isPlayingNow()) controller.pauseNow();
                    else controller.playNow();
                    break;
                case CMD_NEXT: controller.nextNow(); break;
                case CMD_PREV: controller.prevNow(); break;
                case CMD_STOP: controller.stopFromNotification(); break;
            }
        }
        if (controller == null) {
            shutdown();
            return START_NOT_STICKY;
        }
        Notification n = build();
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            } else {
                startForeground(NOTIF_ID, n);
            }
        } catch (Exception e) {
            shutdown();
        }
        return START_NOT_STICKY;
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        // المستخدم شال التطبيق من الأحدث: نوقف كل حاجة
        if (controller != null) controller.stopFromNotification();
        shutdown();
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public void onDestroy() {
        if (session != null) {
            session.setActive(false);
            session.release();
        }
        if (instance == this) instance = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void shutdown() {
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    private void update() {
        if (controller == null) return;
        try {
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(NOTIF_ID, build());
        } catch (Exception ignored) {
        }
    }

    private Notification build() {
        Controller ctl = controller;
        boolean playing = ctl != null && ctl.isPlayingNow();
        String title = ctl != null ? ctl.titleNow() : "OWLVID";
        long pos = ctl != null ? ctl.positionNow() : 0;
        long dur = ctl != null ? ctl.durationNow() : 0;

        session.setMetadata(new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "OWLVID")
                .putLong(MediaMetadata.METADATA_KEY_DURATION, dur)
                .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, Art.owl(this, 512))
                .build());
        long actions = PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE
                | PlaybackState.ACTION_SEEK_TO | PlaybackState.ACTION_STOP
                | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS;
        session.setPlaybackState(new PlaybackState.Builder()
                .setActions(actions)
                .setState(playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED, pos, playing ? 1f : 0f)
                .build());

        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
        b.setSmallIcon(Icon.createWithBitmap(GlyphDrawable.bitmap(GlyphDrawable.HEADPHONES, Color.WHITE, 72)))
                .setLargeIcon(Art.owl(this, 256))
                .setContentTitle(title)
                .setContentText("OWLVID · " + (playing ? "شغّال في الخلفية" : "واقف"))
                .setContentIntent(session.getController().getSessionActivity())
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setOngoing(playing)
                .setShowWhen(false)
                .setColor(0xFF3A3D42)
                .setDeleteIntent(cmd(CMD_STOP));
        b.addAction(action(GlyphDrawable.PREV, "السابق", CMD_PREV));
        b.addAction(action(playing ? GlyphDrawable.PAUSE : GlyphDrawable.PLAY, playing ? "إيقاف" : "تشغيل", CMD_TOGGLE));
        b.addAction(action(GlyphDrawable.NEXT, "التالي", CMD_NEXT));
        b.addAction(action(GlyphDrawable.CLOSE, "قفل", CMD_STOP));
        b.setStyle(new Notification.MediaStyle()
                .setMediaSession(session.getSessionToken())
                .setShowActionsInCompactView(0, 1, 2));
        return b.build();
    }

    private PendingIntent cmd(int c) {
        Intent i = new Intent(this, PlaybackService.class).setAction(ACTION_CMD).putExtra("cmd", c);
        return PendingIntent.getService(this, c, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private Notification.Action action(int glyph, String title, int c) {
        Icon icon = Icon.createWithBitmap(GlyphDrawable.bitmap(glyph, Color.WHITE, 96));
        return new Notification.Action.Builder(icon, title, cmd(c)).build();
    }

    /** صورة البومة للإشعار وشاشة القفل. */
    static final class Art {
        private static android.graphics.Bitmap cache;

        static android.graphics.Bitmap owl(Context ctx, int px) {
            if (cache != null && cache.getWidth() >= px) return cache;
            android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ARGB_8888);
            android.graphics.Canvas c = new android.graphics.Canvas(b);
            c.drawColor(Ui.BG);
            OwlView v = new OwlView(ctx);
            int pad = Math.round(px * 0.12f);
            v.setPadding(pad, pad, pad, pad);
            v.layout(0, 0, px, px);
            v.draw(c);
            cache = b;
            return b;
        }
    }
}
