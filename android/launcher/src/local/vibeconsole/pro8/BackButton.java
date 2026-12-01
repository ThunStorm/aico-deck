package local.vibeconsole.pro8;

import android.app.AlertDialog;
import android.app.admin.DevicePolicyManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.provider.Settings;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;

final class BackButton extends BroadcastReceiver {
    private static final long DOUBLE_MIN_MS = 60;
    private static final long DOUBLE_MAX_MS = 420;
    private static final long WAKE_GUARD_MS = 650;
    private static final long SWITCH_GUARD_MS = 350;
    private final MainActivity activity;
    private final DevicePolicyManager admin;
    private final PowerManager power;
    private final ComponentName receiver;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable switchHome = this::switchToNative;
    private long lastPress;
    private long screenChanged;
    private long lastSwitch;

    BackButton(MainActivity activity) {
        this.activity = activity;
        admin = activity.getSystemService(DevicePolicyManager.class);
        power = activity.getSystemService(PowerManager.class);
        receiver = new ComponentName(activity, ScreenLockAdmin.class);
        IntentFilter events = new IntentFilter(Intent.ACTION_SCREEN_ON);
        events.addAction(Intent.ACTION_SCREEN_OFF);
        activity.registerReceiver(this, events);
    }

    @Override public void onReceive(Context context, Intent intent) {
        screenChanged = SystemClock.elapsedRealtime();
        cancel();
    }

    void homeRequested(boolean visible) {
        long now = SystemClock.elapsedRealtime();
        if (!power.isInteractive() || now - screenChanged < WAKE_GUARD_MS) {
            cancel();
            return;
        }
        long interval = now - lastPress;
        if (lastPress != 0 && interval < DOUBLE_MIN_MS) return;
        if (lastPress != 0 && interval <= DOUBLE_MAX_MS) {
            cancel();
            if (admin.isAdminActive(receiver)) {
                try {
                    admin.lockNow();
                } catch (SecurityException revoked) {
                    activity.toast("请重新授权双击熄屏");
                }
            } else {
                activity.toast("长按「设置」可启用双击熄屏");
            }
            return;
        }
        lastPress = now;
        if (visible && now - lastSwitch >= SWITCH_GUARD_MS) {
            handler.removeCallbacks(switchHome);
            handler.postDelayed(switchHome, DOUBLE_MAX_MS + 1);
        }
    }

    void cancel() {
        lastPress = 0;
        handler.removeCallbacks(switchHome);
    }

    void close() {
        cancel();
        activity.unregisterReceiver(this);
    }

    void showSettings() {
        PackageManager packages = activity.getPackageManager();
        ComponentName entry = new ComponentName(activity, activity.getPackageName() + ".HomeEntry");
        boolean candidate = packages.getComponentEnabledSetting(entry) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
        new AlertDialog.Builder(activity).setTitle("桌面和背键").setItems(new String[]{
                candidate ? "关闭候选桌面入口" : "启用候选桌面入口", "系统默认桌面", "双击熄屏授权"
        }, (dialog, option) -> {
            if (option == 0) {
                packages.setComponentEnabledSetting(entry, candidate ? PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                        : PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP);
                activity.toast(candidate ? "候选入口已关闭" : "可在系统设置选择 Vibe 桌面");
            } else if (option == 1) {
                activity.startExternal(new Intent(Settings.ACTION_HOME_SETTINGS), "系统未提供默认桌面设置");
            } else {
                showScreenLock();
            }
        }).show();
    }

    private void showScreenLock() {
        boolean enabled = admin.isAdminActive(receiver);
        new AlertDialog.Builder(activity).setTitle("背键双击熄屏")
                .setMessage(enabled ? "系统锁屏权限已开启。" : "允许 Vibe Console 在检测到双击后关闭屏幕。")
                .setNegativeButton("返回", null)
                .setPositiveButton(enabled ? "关闭双击熄屏" : "启用双击熄屏", (dialog, option) -> {
                    if (enabled) {
                        admin.removeActiveAdmin(receiver);
                    } else {
                        activity.startExternal(new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                                .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, receiver)
                                .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "用于背键双击熄屏"),
                                "当前固件无法打开锁屏授权");
                    }
                }).show();
    }

    private void switchToNative() {
        lastPress = 0;
        if (!power.isInteractive() || !activity.hasWindowFocus()) return;
        if (activity.openNativeHome()) lastSwitch = SystemClock.elapsedRealtime();
    }
}
