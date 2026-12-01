package local.aicodeck.pro8;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.PixelFormat;
import android.os.IBinder;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.TextView;

public final class MicoReturnService extends Service {
    private static final String CHANNEL = "mico-return";
    private static final int NOTIFICATION_ID = 26;

    private WindowManager windows;
    private TextView exit;

    private final BroadcastReceiver screen = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) removeButton();
            else showButton();
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        windows = getSystemService(WindowManager.class);
        IntentFilter events = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        events.addAction(Intent.ACTION_USER_PRESENT);
        events.addAction(Intent.ACTION_SCREEN_ON);
        registerReceiver(screen, events);
    }

    @Override public int onStartCommand(Intent intent, int flags, int id) {
        NotificationManager notifications = getSystemService(NotificationManager.class);
        notifications.createNotificationChannel(new NotificationChannel(
                CHANNEL, "米家返回入口", NotificationManager.IMPORTANCE_LOW));
        PendingIntent returnIntent = PendingIntent.getActivity(this, 0, launcherIntent(),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_menu_revert)
                .setContentTitle("返回 Aico Deck 桌面")
                .setContentIntent(returnIntent)
                .setOngoing(true)
                .setShowWhen(false)
                .build();
        startForeground(NOTIFICATION_ID, notification);
        showButton();
        return START_NOT_STICKY;
    }

    private Intent launcherIntent() {
        return new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    }

    private void showButton() {
        if (exit != null || !Settings.canDrawOverlays(this)
                || !getSystemService(PowerManager.class).isInteractive()) return;

        LauncherStyle style = new LauncherStyle(this);
        TextView button = style.text("返回桌面", 17, LauncherStyle.TEXT, true);
        button.setGravity(Gravity.CENTER);
        button.setBackground(style.control(0xed253b51, 14));
        button.setElevation(style.dp(4));
        button.setOnClickListener(view -> {
            startActivity(launcherIntent());
            removeButton();
            stopSelf();
        });
        WindowManager.LayoutParams placement = new WindowManager.LayoutParams(style.dp(126), style.dp(52),
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
        placement.gravity = Gravity.TOP | Gravity.END;
        placement.x = style.dp(24);
        placement.y = style.dp(132);
        try {
            windows.addView(button, placement);
            exit = button;
        } catch (WindowManager.BadTokenException | SecurityException unavailable) {
            // The system notification still provides a return action.
        }
    }

    private void removeButton() {
        if (exit == null) return;
        windows.removeViewImmediate(exit);
        exit = null;
    }

    @Override public void onDestroy() {
        unregisterReceiver(screen);
        removeButton();
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) {
        return null;
    }
}
