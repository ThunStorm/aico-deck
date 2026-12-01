package local.vibeconsole.pro8;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.Settings;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ExecutorService;

import static android.provider.DocumentsContract.Document.*;
import static local.vibeconsole.pro8.LauncherStyle.*;

final class FilePanel {
    private static final int CHOOSE_DIRECTORY = 10;
    private static final int ALLOW_INSTALL = 11;
    private static final String APK = "application/vnd.android.package-archive";
    private final MainActivity activity;
    private final LauncherStyle style;
    private final SharedPreferences preferences;
    private final ExecutorService worker;
    private final List<Entry> path = new ArrayList<>();
    private Uri tree;
    private Uri pendingInstall;
    private LinearLayout panel;
    private LinearLayout rows;
    private int generation;

    FilePanel(MainActivity activity, LauncherStyle style, SharedPreferences preferences, ExecutorService worker) {
        this.activity = activity;
        this.style = style;
        this.preferences = preferences;
        this.worker = worker;
        String stored = preferences.getString("fileTree", "");
        if (!stored.isEmpty()) tree = Uri.parse(stored);
    }

    void attach(LinearLayout target) {
        panel = target;
        LinearLayout actions = new LinearLayout(activity);
        addButton(actions, "选择目录", this::pickTree);
        addButton(actions, "系统文件管理", this::openSystemFiles);
        activity.margin(panel, actions, -1, activity.dp(56), 24);
        rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        activity.margin(panel, rows, -1, -2, 14);
        showDirectory();
    }

    private void addButton(LinearLayout parent, String title, Runnable action) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -1);
        params.rightMargin = activity.dp(12);
        parent.addView(activity.button(title, action), params);
    }

    boolean goUp() {
        if (path.size() <= 1) return false;
        path.remove(path.size() - 1);
        showDirectory();
        return true;
    }

    private void pickTree() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                        | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        if (tree != null) intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, tree);
        try {
            activity.startActivityForResult(intent, CHOOSE_DIRECTORY);
        } catch (android.content.ActivityNotFoundException unavailable) {
            openSystemFiles();
        }
    }

    private void openSystemFiles() {
        Intent intent = new Intent("android.provider.action.BROWSE")
                .setDataAndType(Uri.parse("content://com.android.externalstorage.documents/root/primary"),
                        "vnd.android.document/root")
                .setPackage("com.android.documentsui");
        activity.startExternal(intent, "此固件的文件管理器无法打开");
    }

    void onResult(int request, int result, Intent data) {
        if (request == ALLOW_INSTALL) {
            Uri next = pendingInstall;
            pendingInstall = null;
            if (next != null && activity.getPackageManager().canRequestPackageInstalls()) {
                openFile(next, APK);
            } else if (next != null) {
                activity.toast("安装权限未开启");
            }
            return;
        }
        if (request != CHOOSE_DIRECTORY || result != Activity.RESULT_OK || data == null || data.getData() == null) return;
        Uri selected = data.getData();
        try {
            activity.getContentResolver().takePersistableUriPermission(selected, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            tree = selected;
            path.clear();
            preferences.edit().putString("fileTree", tree.toString()).apply();
            showDirectory();
        } catch (SecurityException unavailable) {
            activity.toast("无法读取所选目录");
        }
    }

    private void showDirectory() {
        if (rows == null) return;
        rows.removeAllViews();
        int request = ++generation;
        if (tree == null) {
            showMessage("选择一个目录，或打开系统文件管理器。");
            return;
        }
        Uri source = tree;
        if (path.isEmpty()) path.add(new Entry(DocumentsContract.getTreeDocumentId(source), "已授权目录", MIME_TYPE_DIR));
        Entry current = path.get(path.size() - 1);
        if (path.size() > 1) {
            activity.margin(rows, activity.button("返回上级", this::goUp), activity.dp(132), activity.dp(48), 0);
        }
        activity.margin(rows, style.text(current.label, 20, TEXT, true), -1, activity.dp(38), 16);
        LinearLayout listing = new LinearLayout(activity);
        listing.setOrientation(LinearLayout.VERTICAL);
        rows.addView(listing);
        worker.execute(() -> {
            List<Entry> result = listEntries(source, current.id);
            activity.runOnUiThread(() -> {
                if (request != generation || activity.isDestroyed()) return;
                if (result == null || result.isEmpty()) {
                    listing.addView(style.text(result == null ? "无法读取目录，请重新选择。" : "此目录为空。", 18, SECONDARY, false));
                    return;
                }
                for (Entry entry : result) {
                    TextView item = activity.button(entry.label + (entry.isDirectory() ? "  /" : ""), () -> visit(source, entry));
                    item.setGravity(android.view.Gravity.CENTER_VERTICAL);
                    activity.margin(listing, item, -1, activity.dp(50), 7);
                }
            });
        });
    }

    private List<Entry> listEntries(Uri source, String id) {
        List<Entry> entries = new ArrayList<>();
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(source, id);
        String[] columns = {COLUMN_DOCUMENT_ID, COLUMN_DISPLAY_NAME, COLUMN_MIME_TYPE};
        try (Cursor cursor = activity.getContentResolver().query(children, columns, null, null, null)) {
            if (cursor == null) return null;
            while (cursor.moveToNext()) entries.add(new Entry(cursor.getString(0), cursor.getString(1), cursor.getString(2)));
        } catch (RuntimeException unavailable) {
            return null;
        }
        entries.sort(Comparator.comparing((Entry entry) -> !entry.isDirectory())
                .thenComparing(entry -> entry.label, String.CASE_INSENSITIVE_ORDER));
        return entries;
    }

    private void visit(Uri source, Entry newEntry) {
        if (newEntry.isDirectory()) {
            path.add(newEntry);
            showDirectory();
            return;
        }
        Uri document = DocumentsContract.buildDocumentUriUsingTree(source, newEntry.id);
        String type = newEntry.label.toLowerCase(java.util.Locale.ROOT).endsWith(".apk") ? APK : newEntry.type;
        if (APK.equals(type) && !activity.getPackageManager().canRequestPackageInstalls()) {
            Intent grant = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + activity.getPackageName()));
            try {
                pendingInstall = document;
                activity.startActivityForResult(grant, ALLOW_INSTALL);
            } catch (android.content.ActivityNotFoundException unavailable) {
                pendingInstall = null;
                activity.toast("无法打开安装权限设置");
            }
            return;
        }
        openFile(document, type);
    }

    private void openFile(Uri uri, String type) {
        Intent open = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, type == null ? "*/*" : type)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        activity.startExternal(open, "找不到能够打开此文件的应用");
    }

    private void showMessage(String message) {
        activity.margin(rows, style.text(message, 20, SECONDARY, false), -1, activity.dp(55), 18);
    }

    private static final class Entry {
        final String id;
        final String label;
        final String type;

        Entry(String id, String label, String type) {
            this.id = id;
            this.label = label == null ? "" : label;
            this.type = type;
        }

        boolean isDirectory() {
            return MIME_TYPE_DIR.equals(type);
        }
    }
}
