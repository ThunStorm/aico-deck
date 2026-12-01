package local.vibeconsole.pro8;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.DragEvent;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextClock;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static local.vibeconsole.pro8.LauncherStyle.*;

public final class MainActivity extends Activity {
    private static final String[] DEFAULT_TABS = {"home", "music", "mijia", "files", "settings", "apps"};
    private static final String[] TAB_TITLES = {"首页", "音乐", "米家", "文件", "设置", "应用"};
    private static final String MICO = "com.xiaomi.micolauncher";
    private static final String HOMEVIEW = "io.github.wegooo_cell.homeview";
    private static final int FAVORITE_COUNT = 4;
    private static final int MICO_RETURN_PERMISSION = 20;
    private static final int RAIL_WIDTH = 145;
    private static final int TAB_HEIGHT = 112;

    private final Map<String, AppEntry> apps = new LinkedHashMap<>();
    private final List<String> tabs = new ArrayList<>();
    private final String[] favorites = new String[FAVORITE_COUNT];
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private SharedPreferences preferences;
    private LauncherStyle style;
    private WeatherCard weather;
    private FilePanel files;
    private BackButton backButton;
    private FrameLayout content;
    private FrameLayout pageBody;
    private MusicPane music;
    private LinearLayout root;
    private LinearLayout railShell;
    private TextClock clock;
    private LinearLayout addTab;
    private ScrollView rail;
    private LinearLayout tabList;
    private String page = "home";
    private boolean sorting;
    private boolean resumed;
    private int micoLaunch;
    private TextView memoryLabel;
    private ProgressBar memoryBar;

    private final BroadcastReceiver packagesChanged = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_PACKAGE_REMOVED.equals(intent.getAction())
                    && intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return;
            reloadApps();
            tabs.removeIf(tab -> defaultIndex(tab) < 0 && !apps.containsKey(tab));
            for (int slot = 0; slot < favorites.length; slot++) {
                if (!apps.containsKey(favorites[slot])) favorites[slot] = null;
            }
            saveOrder();
            if ("home".equals(page) || "apps".equals(page)) show(page);
            else renderRail();
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        preferences = getSharedPreferences("launcher", MODE_PRIVATE);
        style = new LauncherStyle(this);
        reloadApps();
        restoreOrder();
        weather = new WeatherCard(this, style, preferences, worker);
        files = new FilePanel(this, style, preferences, worker);
        backButton = new BackButton(this);
        if (state != null) page = state.getString("page", "home");
        if (MusicPlaybackService.ACTION_OPEN_MUSIC.equals(getIntent().getAction())) page = "music";

        root = horizontal();
        root.setBackgroundColor(BACKGROUND);
        railShell = vertical();
        clock = new TextClock(this);
        clock.setTextColor(SECONDARY);
        clock.setTextSize(17);
        clock.setGravity(Gravity.CENTER_VERTICAL);
        clock.setPadding(dp(26), 0, 0, 0);
        railShell.addView(clock, new LinearLayout.LayoutParams(-1, dp(40)));

        rail = new ScrollView(this);
        rail.setFillViewport(true);
        rail.setVerticalScrollBarEnabled(false);
        tabList = vertical();
        tabList.setPadding(dp(10), 0, dp(10), 0);
        rail.addView(tabList);
        railShell.addView(rail, new LinearLayout.LayoutParams(-1, 0, 1));

        addTab = shortcut("添加", "add", null, 29, 17, false);
        addTab.setOnClickListener(view -> chooseApp("添加到左栏", this::appendTab));
        addTab.setOnLongClickListener(view -> {
            sorting = true;
            show(page);
            return true;
        });
        LinearLayout.LayoutParams addPlacement = new LinearLayout.LayoutParams(-1, dp(72));
        addPlacement.setMargins(dp(10), 0, dp(10), dp(6));
        railShell.addView(addTab, addPlacement);
        root.addView(railShell, new LinearLayout.LayoutParams(dp(RAIL_WIDTH), -1));
        content = new FrameLayout(this);
        pageBody = new FrameLayout(this);
        content.addView(pageBody, new FrameLayout.LayoutParams(-1, -1));
        root.addView(content, new LinearLayout.LayoutParams(0, -1, 1));
        setContentView(root);
        show(page);
        IntentFilter changes = new IntentFilter(Intent.ACTION_PACKAGE_ADDED);
        changes.addAction(Intent.ACTION_PACKAGE_REMOVED);
        changes.addAction(Intent.ACTION_PACKAGE_CHANGED);
        changes.addAction(Intent.ACTION_PACKAGE_REPLACED);
        changes.addDataScheme("package");
        registerReceiver(packagesChanged, changes);
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        micoLaunch++;
        stopMicoReturn();
        if (music != null) {
            music.setForeground(true);
        } else if ("music".equals(page) && !sorting) {
            show("music");
        }
        setImmersive();
        if ("home".equals(page)) {
            updateMemory();
            weather.refreshIfDue();
        }
    }

    @Override protected void onPause() {
        resumed = false;
        if (music != null) music.setForeground(false);
        super.onPause();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) {
            setImmersive();
            if (resumed && music != null && "music".equals(page) && !sorting) {
                music.setForeground(true);
            }
        }
    }

    private void setImmersive() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
    }

    @Override protected void onNewIntent(Intent intent) {
        boolean visible = resumed || hasWindowFocus();
        super.onNewIntent(intent);
        setIntent(intent);
        if (Intent.ACTION_MAIN.equals(intent.getAction()) && intent.hasCategory(Intent.CATEGORY_HOME)) {
            backButton.homeRequested(visible);
        } else {
            backButton.cancel();
            if (MusicPlaybackService.ACTION_OPEN_MUSIC.equals(intent.getAction())) {
                sorting = false;
                show("music");
            }
        }
    }

    boolean openNativeHome() {
        Intent intent = getPackageManager().getLaunchIntentForPackage(MICO);
        if (intent == null) return false;
        return startExternal(intent, "无法打开小米原生桌面");
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putString("page", page);
        super.onSaveInstanceState(state);
    }

    @Override protected void onDestroy() {
        unregisterReceiver(packagesChanged);
        backButton.close();
        if (music != null) releaseMusic(music);
        worker.shutdownNow();
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (sorting) {
            sorting = false;
            show(page);
        } else if ("music".equals(page) && music != null) {
            music.back();
        } else if ("files".equals(page) && files.goUp()) {
            return;
        } else if (!"home".equals(page)) {
            show("home");
        } else {
            super.onBackPressed();
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == MICO_RETURN_PERMISSION) {
            if (Settings.canDrawOverlays(this)) content.post(this::launchMicoWithReturn);
            else toast("悬浮返回未启用，可用通知栏返回");
            return;
        }
        files.onResult(request, result, data);
    }

    private void reloadApps() {
        PackageManager manager = getPackageManager();
        List<ResolveInfo> matches = new ArrayList<>(manager.queryIntentActivities(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0));
        matches.addAll(manager.queryIntentActivities(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), 0));
        matches.sort(new ResolveInfo.DisplayNameComparator(manager));
        apps.clear();
        for (ResolveInfo match : matches) {
            String pkg = match.activityInfo.packageName;
            if (getPackageName().equals(pkg) || !match.activityInfo.exported) continue;
            ComponentName name = new ComponentName(pkg, match.activityInfo.name);
            apps.putIfAbsent(name.flattenToString(), new AppEntry(name, match.loadLabel(manager).toString(), match));
        }
    }

    private void restoreOrder() {
        for (String tab : preferences.getString("tabs", "").split("\n")) {
            if ((defaultIndex(tab) >= 0 || apps.containsKey(tab)) && !tabs.contains(tab)) tabs.add(tab);
        }
        for (String tab : DEFAULT_TABS) {
            if (!tabs.contains(tab)) tabs.add(tab);
        }
        for (int index = 0; index < favorites.length; index++) {
            favorites[index] = preferences.getString("favorite." + index, null);
        }
    }

    private void saveOrder() {
        SharedPreferences.Editor edit = preferences.edit().putString("tabs", TextUtils.join("\n", tabs));
        for (int index = 0; index < favorites.length; index++) {
            edit.putString("favorite." + index, favorites[index]);
        }
        edit.apply();
    }

    private void renderRail() {
        int position = rail.getScrollY();
        View focused = tabList.findFocus();
        Object focusTag = focused == null ? null : focused.getTag();
        View restoredFocus = null;
        tabList.removeAllViews();
        int railColor = style.color(RAIL);
        if ("files".equals(page) || "music".equals(page)) railColor = (railColor & 0x00ffffff) | 0xd1000000;
        railShell.setBackgroundColor(railColor);
        clock.setTextColor(style.color(SECONDARY));
        ((RailIcon) addTab.getChildAt(0)).setColor(style.color(TEXT));
        ((TextView) addTab.getChildAt(1)).setTextColor(style.color(TEXT));
        addTab.setBackground(style.control(Color.TRANSPARENT, 14));
        for (String tab : tabs) {
            AppEntry app = apps.get(tab);
            int builtin = defaultIndex(tab);
            if (builtin < 0 && app == null) continue;
            String label = builtin >= 0 ? TAB_TITLES[builtin] : app.label;
            boolean selected = tab.equals(page);
            LinearLayout item = shortcut(label, tab, app, 32, 18, selected);
            item.setTag(tab);
            item.setBackground(style.control(Color.TRANSPARENT, 12));
            ((TextView) item.getChildAt(1)).setTextColor(style.color(selected ? ACCENT : SECONDARY));
            tabList.addView(item, new LinearLayout.LayoutParams(-1, dp(TAB_HEIGHT)));
            if (tab.equals(focusTag)) restoredFocus = item;
            if (sorting) item.setOnDragListener((view, event) -> handleTabDrop(view, event, tab));
            item.setOnClickListener(view -> {
                if (sorting) tabActions(tab);
                else if (app == null) select(tab);
                else launch(app);
            });
            item.setOnLongClickListener(view -> {
                if (sorting && view.isInTouchMode()) {
                    return view.startDragAndDrop(null, new View.DragShadowBuilder(view), tab, 0);
                }
                if ("settings".equals(tab) && !sorting) backButton.showSettings();
                else tabActions(tab);
                return true;
            });
        }
        View target = restoredFocus;
        rail.post(() -> {
            rail.scrollTo(0, position);
            if (target != null && !rail.isInTouchMode()) target.requestFocus();
        });
    }

    private boolean handleTabDrop(View target, DragEvent event, String tab) {
        Object origin = event.getLocalState();
        if (!(origin instanceof String) || !tabs.contains(origin) || tab.equals(origin)) return false;
        switch (event.getAction()) {
            case DragEvent.ACTION_DRAG_ENTERED:
                target.setBackground(style.rounded(style.color(CARD), 12, style.color(ACCENT)));
                break;
            case DragEvent.ACTION_DRAG_EXITED:
            case DragEvent.ACTION_DRAG_ENDED:
                target.setBackground(style.control(Color.TRANSPARENT, 12));
                break;
            case DragEvent.ACTION_DROP:
                int destination = tabs.indexOf(tab);
                if (destination < 0) return false;
                tabs.remove(origin);
                tabs.add(destination, (String) origin);
                saveOrder();
                tabList.post(this::renderRail);
                break;
            default:
                break;
        }
        return true;
    }

    private void select(String key) {
        switch (key) {
            case "mijia":
                openMico();
                break;
            case "settings":
                startExternal(new Intent(Settings.ACTION_SETTINGS), "无法打开原生设置");
                break;
            default:
                show(key);
        }
    }

    private void show(String key) {
        page = key;
        style.setLight("files".equals(key) && !sorting);
        root.setBackgroundColor(style.color(BACKGROUND));
        renderRail();
        if ("music".equals(key) && !sorting) {
            pageBody.setVisibility(View.GONE);
            if (music == null) {
                music = new MusicPane(this, this::showHome, this::releaseMusic, false);
                content.addView(music.view(), new FrameLayout.LayoutParams(-1, -1));
                music.setForeground(resumed);
            }
            music.setVisible(true);
            return;
        }
        if (music != null) music.setVisible(false);
        pageBody.setVisibility(View.VISIBLE);
        pageBody.removeAllViews();
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout panel = vertical();
        panel.setPadding(dp(34), dp(30), dp(34), dp(32));
        scroll.addView(panel);
        pageBody.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout header = horizontal();
        header.setGravity(Gravity.CENTER_VERTICAL);
        int index = defaultIndex(key);
        TextView title = style.text(index < 0 ? "首页" : TAB_TITLES[index], 40, TEXT, true);
        header.addView(title, new LinearLayout.LayoutParams(0, dp(62), 1));
        header.addView(button(sorting ? "完成" : "编辑 Tab", () -> {
            sorting = !sorting;
            show(page);
        }), new LinearLayout.LayoutParams(dp(124), dp(50)));
        panel.addView(header);
        if (sorting) panel.addView(style.text("长按拖动左栏条目，或点选条目调整顺序", 16, SECONDARY, false));
        switch (key) {
            case "apps":
                renderApps(panel);
                break;
            case "files":
                files.attach(panel);
                break;
            case "music":
                panel.addView(style.text("完成编辑后继续使用音乐", 20, SECONDARY, false));
                break;
            default:
                renderHome(panel);
        }
    }

    private void renderHome(LinearLayout panel) {
        LinearLayout widgets = horizontal();
        LinearLayout.LayoutParams widgetRow = new LinearLayout.LayoutParams(-1, dp(246));
        widgetRow.topMargin = dp(24);
        panel.addView(widgets, widgetRow);
        LinearLayout weatherPanel = card();
        LinearLayout.LayoutParams left = new LinearLayout.LayoutParams(0, -1, 1);
        left.rightMargin = dp(20);
        widgets.addView(weatherPanel, left);
        weather.attach(weatherPanel);
        LinearLayout memory = card();
        widgets.addView(memory, new LinearLayout.LayoutParams(0, -1, 1));
        memory.addView(style.text("内存", 21, SECONDARY, false));
        memoryLabel = style.text("", 36, TEXT, true);
        margin(memory, memoryLabel, -1, dp(58), 10);
        memoryBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        memoryBar.setMax(100);
        memoryBar.setProgressTintList(android.content.res.ColorStateList.valueOf(ACCENT));
        margin(memory, memoryBar, -1, dp(12), 4);
        margin(memory, button("清理后台", this::clearMemory), dp(156), dp(54), 18);
        updateMemory();

        margin(panel, style.text("常用应用", 29, TEXT, true), -1, dp(42), 32);
        LinearLayout items = horizontal();
        margin(panel, items, -1, dp(152), 14);
        for (int index = 0; index < favorites.length; index++) {
            final int slot = index;
            AppEntry app = apps.get(favorites[index]);
            LinearLayout tile = shortcut(app == null ? "添加应用" : app.label, "add", app, 52, 22, false);
            tile.setBackground(style.control(CARD, 18));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -1, 1);
            if (index > 0) params.leftMargin = dp(16);
            items.addView(tile, params);
            tile.setOnClickListener(view -> {
                if (app != null) launch(app);
                else pickFavorite(slot);
            });
            tile.setOnLongClickListener(view -> {
                favoriteActions(slot);
                return true;
            });
        }
    }

    private void renderApps(LinearLayout panel) {
        int column = 0;
        LinearLayout row = null;
        for (AppEntry app : apps.values()) {
            if (column == 0) {
                row = horizontal();
                margin(panel, row, -1, dp(116), 12);
            }
            LinearLayout tile = shortcut(app.label, "apps", app, 44, 17, false);
            tile.setBackground(style.control(CARD, 14));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -1, 1);
            if (column > 0) params.leftMargin = dp(12);
            row.addView(tile, params);
            tile.setOnClickListener(view -> launch(app));
            tile.setOnLongClickListener(view -> {
                new AlertDialog.Builder(this).setTitle(app.label)
                        .setItems(new String[]{"固定到首页", "添加到左栏"}, (dialog, option) -> {
                            if (option == 1) appendTab(app);
                            else chooseFavoriteSlot(app);
                        }).show();
                return true;
            });
            column = (column + 1) % 5;
        }
        if (row != null && column != 0) {
            while (column++ < 5) row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        }
    }

    void showHome() {
        show("home");
    }

    void releaseMusic(MusicPane pane) {
        if (music != pane) return;
        music = null;
        content.removeView(pane.view());
        pane.close();
    }

    private void openMico() {
        if (Settings.canDrawOverlays(this) || preferences.getBoolean("micoReturnPromptSeen", false)) {
            launchMicoWithReturn();
            return;
        }
        new AlertDialog.Builder(this).setTitle("从米家返回")
                .setMessage("开启悬浮显示后，米家页会出现「返回桌面」。也可以从通知栏返回。")
                .setNegativeButton("先打开米家", (dialog, which) -> {
                    preferences.edit().putBoolean("micoReturnPromptSeen", true).apply();
                    launchMicoWithReturn();
                })
                .setPositiveButton("开启悬浮按钮", (dialog, which) -> {
                    try {
                        startActivityForResult(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:" + getPackageName())), MICO_RETURN_PERMISSION);
                    } catch (android.content.ActivityNotFoundException unavailable) {
                        toast("可从通知栏返回桌面");
                        launchMicoWithReturn();
                    }
                }).show();
    }

    private void launchMicoWithReturn() {
        try {
            startForegroundService(new Intent(this, MicoReturnService.class));
        } catch (IllegalStateException | SecurityException unavailable) {
            toast("返回入口暂不可用");
        }
        Intent deeper = new Intent(Intent.ACTION_VIEW, Uri.parse("mico://launcher/miot"))
                .setPackage(MICO).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Intent nativeHome = getPackageManager().getLaunchIntentForPackage(MICO);
        if (nativeHome == null && deeper.resolveActivity(getPackageManager()) != null) {
            if (!startExternal(deeper, "米家直达暂不可用")) stopMicoReturn();
            return;
        }
        if (nativeHome == null) {
            nativeHome = Intent.makeMainActivity(new ComponentName(MICO, MICO + ".Launcher"));
        }
        int attempt = ++micoLaunch;
        if (!startExternal(nativeHome, "无法打开小米原生桌面")) {
            stopMicoReturn();
            return;
        }
        if (deeper.resolveActivity(getPackageManager()) != null) {
            content.postDelayed(() -> {
                if (attempt == micoLaunch && !resumed && !isDestroyed()) {
                    startExternal(deeper, "米家直达暂不可用");
                }
            }, 1400);
        }
    }

    private void stopMicoReturn() {
        stopService(new Intent(this, MicoReturnService.class));
    }

    private void launch(AppEntry app) {
        startExternal(Intent.makeMainActivity(app.component), "无法打开 " + app.label);
    }

    boolean startExternal(Intent intent, String failure) {
        try {
            startActivity(intent);
            return true;
        } catch (android.content.ActivityNotFoundException | SecurityException unavailable) {
            toast(failure);
            return false;
        }
    }

    private void chooseApp(String title, java.util.function.Consumer<AppEntry> action) {
        if (apps.isEmpty()) {
            toast("没有可添加的应用");
            return;
        }
        List<AppEntry> choices = new ArrayList<>(apps.values());
        String[] labels = choices.stream().map(entry -> entry.label).toArray(String[]::new);
        new AlertDialog.Builder(this).setTitle(title)
                .setItems(labels, (dialog, index) -> action.accept(choices.get(index))).show();
    }

    private void appendTab(AppEntry app) {
        String key = app.component.flattenToString();
        if (tabs.contains(key)) {
            toast("已在左栏");
            return;
        }
        tabs.add(key);
        saveOrder();
        renderRail();
        rail.post(() -> rail.fullScroll(View.FOCUS_DOWN));
    }

    private void tabActions(String tab) {
        int index = tabs.indexOf(tab);
        if (index < 0) return;
        List<String> actions = new ArrayList<>();
        if (index > 0) actions.add("上移");
        if (index < tabs.size() - 1) actions.add("下移");
        if (defaultIndex(tab) < 0) actions.add("从左栏移除");
        new AlertDialog.Builder(this).setTitle("编辑 Tab").setItems(actions.toArray(new String[0]), (dialog, choice) -> {
            switch (actions.get(choice)) {
                case "上移": Collections.swap(tabs, index, index - 1); break;
                case "下移": Collections.swap(tabs, index, index + 1); break;
                default: tabs.remove(index);
            }
            saveOrder();
            renderRail();
        }).show();
    }

    private void pickFavorite(int slot) {
        chooseApp("选择常用应用", app -> setFavorite(slot, app));
    }

    private void setFavorite(int slot, AppEntry app) {
        favorites[slot] = app.component.flattenToString();
        saveOrder();
        if ("home".equals(page)) show("home");
        else toast("已固定到首页");
    }

    private void chooseFavoriteSlot(AppEntry app) {
        String[] slots = new String[FAVORITE_COUNT];
        for (int slot = 0; slot < slots.length; slot++) {
            AppEntry current = apps.get(favorites[slot]);
            slots[slot] = "位置 " + (slot + 1) + "  " + (current == null ? "空位" : current.label);
        }
        new AlertDialog.Builder(this).setTitle("选择首页位置")
                .setItems(slots, (dialog, slot) -> setFavorite(slot, app)).show();
    }

    private void favoriteActions(int slot) {
        if (!apps.containsKey(favorites[slot])) {
            pickFavorite(slot);
            return;
        }
        new AlertDialog.Builder(this).setTitle("编辑常用应用")
                .setItems(new String[]{"替换", "移动", "移除"}, (dialog, choice) -> {
                    if (choice == 0) pickFavorite(slot);
                    else if (choice == 1) moveFavorite(slot);
                    else {
                        favorites[slot] = null;
                        saveOrder();
                        show("home");
                    }
                }).show();
    }

    private void moveFavorite(int slot) {
        List<Integer> targets = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        for (int index = 0; index < favorites.length; index++) {
            if (index != slot) {
                targets.add(index);
                labels.add("位置 " + (index + 1));
            }
        }
        new AlertDialog.Builder(this).setTitle("移动到")
                .setItems(labels.toArray(new String[0]), (dialog, option) -> {
                    int target = targets.get(option);
                    String previous = favorites[target];
                    favorites[target] = favorites[slot];
                    favorites[slot] = previous;
                    saveOrder();
                    show("home");
                }).show();
    }

    private void updateMemory() {
        if (memoryLabel == null || !memoryLabel.isAttachedToWindow() && !"home".equals(page)) return;
        ActivityManager manager = getSystemService(ActivityManager.class);
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        manager.getMemoryInfo(info);
        memoryLabel.setText("可用 " + info.availMem / (1024 * 1024) + " MiB");
        memoryBar.setProgress(info.totalMem > 0 ? (int) (100 * (info.totalMem - info.availMem) / info.totalMem) : 0);
        memoryBar.setContentDescription("内存已用 " + memoryBar.getProgress() + "%");
    }

    private void clearMemory() {
        ActivityManager manager = getSystemService(ActivityManager.class);
        List<ActivityManager.RunningAppProcessInfo> processes = manager.getRunningAppProcesses();
        Set<String> cached = new HashSet<>();
        Set<String> active = new HashSet<>();
        if (processes != null) {
            for (ActivityManager.RunningAppProcessInfo process : processes) {
                if (process.pkgList == null) continue;
                Set<String> group = process.importance >= ActivityManager.RunningAppProcessInfo.IMPORTANCE_CACHED
                        ? cached : active;
                group.addAll(Arrays.asList(process.pkgList));
            }
        }
        cached.removeAll(active);
        cached.removeAll(Arrays.asList(getPackageName(), MICO, HOMEVIEW, "local.vibeconsole.pro8.music"));
        int requested = 0;
        for (String pkg : cached) {
            try {
                ApplicationInfo info = getPackageManager().getApplicationInfo(pkg, 0);
                if ((info.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) == 0) {
                    manager.killBackgroundProcesses(pkg);
                    requested++;
                }
            } catch (PackageManager.NameNotFoundException | SecurityException ignored) {
                // A package can disappear or become unavailable between sampling and cleanup.
            }
        }
        final int count = requested;
        if (music == null) {
            reportCleanup(count, false);
        } else {
            music.releaseIfIdle(released -> reportCleanup(count, released));
        }
    }

    private void reportCleanup(int count, boolean musicReleased) {
        memoryLabel.postDelayed(() -> {
            updateMemory();
            String message = musicReleased ? "已释放空闲音乐页" : "没有可清理的后台应用";
            if (count > 0) {
                String requested = "已请求清理 " + count + " 个后台应用";
                message = musicReleased ? message + "，" + requested : requested;
            }
            toast(message);
        }, 500);
    }

    private LinearLayout shortcut(String label, String symbol, AppEntry app, int iconSize, int font, boolean selected) {
        LinearLayout view = vertical();
        view.setGravity(Gravity.CENTER);
        view.setFocusable(true);
        view.setClickable(true);
        view.setContentDescription(label);
        view.setBackground(style.control(selected ? 0xff294765 : Color.TRANSPARENT, 14));
        View icon = new RailIcon(this, symbol, style.color(selected ? ACCENT : TEXT));
        if (app != null) {
            ImageView image = new ImageView(this);
            image.setImageDrawable(app.info.loadIcon(getPackageManager()));
            image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            icon = image;
        }
        view.addView(icon, new LinearLayout.LayoutParams(dp(iconSize), dp(iconSize)));
        TextView text = style.text(label, font, TEXT, selected);
        text.setSingleLine(true);
        text.setEllipsize(TextUtils.TruncateAt.END);
        text.setGravity(Gravity.CENTER);
        text.setPadding(dp(4), 0, dp(4), 0);
        text.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        margin(view, text, -1, -2, 7);
        return view;
    }

    TextView button(String label, Runnable action) {
        TextView view = style.text(label, 17, TEXT, true);
        view.setGravity(Gravity.CENTER);
        view.setMinHeight(dp(48));
        view.setPadding(dp(12), 0, dp(12), 0);
        view.setBackground(style.control(0xff2a415c, 12));
        view.setFocusable(true);
        view.setOnClickListener(v -> action.run());
        return view;
    }

    private LinearLayout card() {
        LinearLayout view = vertical();
        view.setPadding(dp(24), dp(22), dp(24), dp(22));
        view.setBackground(style.rounded(CARD, 18, Color.TRANSPARENT));
        return view;
    }

    private LinearLayout vertical() {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.VERTICAL);
        return view;
    }

    private LinearLayout horizontal() {
        return new LinearLayout(this);
    }

    void margin(LinearLayout parent, View view, int width, int height, int top) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(width, height);
        params.topMargin = dp(top);
        parent.addView(view, params);
    }

    void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    int dp(int size) {
        return style.dp(size);
    }

    private static int defaultIndex(String item) {
        return Arrays.asList(DEFAULT_TABS).indexOf(item);
    }

    private static final class AppEntry {
        final ComponentName component;
        final String label;
        final ResolveInfo info;

        AppEntry(ComponentName component, String label, ResolveInfo info) {
            this.component = component;
            this.label = label;
            this.info = info;
        }
    }
}
