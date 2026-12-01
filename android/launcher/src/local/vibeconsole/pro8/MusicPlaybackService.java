package local.vibeconsole.pro8;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.IBinder;
import android.os.PowerManager;

/** Keeps the embedded player available while its WebView is actively producing audio. */
public final class MusicPlaybackService extends Service {
    static final String ACTION_OPEN_MUSIC = "local.vibeconsole.pro8.OPEN_MUSIC";
    private static final String CHANNEL = "vibe-music-playback";
    private static final int NOTIFICATION_ID = 27;

    // The one music pane and this service share the main thread and process.
    private static boolean playbackActive;
    private static MusicPlaybackService running;
    private PowerManager.WakeLock playbackLock;
    private boolean started;

    static void setPlaying(Context context, boolean playing) {
        if (playbackActive == playing) return;
        playbackActive = playing;
        if (playing) {
            try {
                context.startForegroundService(new Intent(context, MusicPlaybackService.class));
            } catch (IllegalStateException | SecurityException unavailable) {
                playbackActive = false;
                android.util.Log.w("VibeMusic", "Playback foreground service unavailable");
            }
        } else if (running != null && running.started) {
            running.releaseLock();
            running.stopSelf();
        }
    }

    @Override public void onCreate() {
        super.onCreate();
        running = this;
        NotificationManager notifications = getSystemService(NotificationManager.class);
        notifications.createNotificationChannel(new NotificationChannel(
                CHANNEL, "Vibe 音乐播放", NotificationManager.IMPORTANCE_LOW));
        playbackLock = getSystemService(PowerManager.class)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, getPackageName() + ":MusicPlayback");
        playbackLock.setReferenceCounted(false);
    }

    @Override public int onStartCommand(Intent intent, int flags, int id) {
        Notification.Builder notification = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle("Vibe 音乐正在播放")
                .setCategory(Notification.CATEGORY_TRANSPORT)
                .setShowWhen(false)
                .setOngoing(true);
        Intent open = getPackageManager().getLaunchIntentForPackage(getPackageName());
        if (open != null) {
            open.setAction(ACTION_OPEN_MUSIC).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
            notification.setContentIntent(PendingIntent.getActivity(this, 0, open,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        }
        // A quick pause can arrive before the service starts. First acknowledge the start.
        startForeground(NOTIFICATION_ID, notification.build());
        started = true;
        if (playbackActive) {
            if (!playbackLock.isHeld()) playbackLock.acquire();
        } else {
            stopSelf(id);
        }
        return START_NOT_STICKY;
    }

    private void releaseLock() {
        if (playbackLock != null && playbackLock.isHeld()) playbackLock.release();
    }

    @Override public void onDestroy() {
        if (running == this) running = null;
        releaseLock();
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) {
        return null;
    }
}
