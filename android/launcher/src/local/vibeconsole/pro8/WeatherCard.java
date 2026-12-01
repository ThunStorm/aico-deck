package local.vibeconsole.pro8;

import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.net.Uri;
import android.text.format.DateFormat;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

import static local.vibeconsole.pro8.LauncherStyle.*;

final class WeatherCard {
    private static final long FRESH_FOR = TimeUnit.MINUTES.toMillis(30);
    private static final long RETRY_AFTER = TimeUnit.MINUTES.toMillis(5);
    private final MainActivity activity;
    private final LauncherStyle style;
    private final SharedPreferences preferences;
    private final ExecutorService worker;
    private TextView value;
    private TextView status;
    private TextView optionsButton;
    private boolean fetching;
    private boolean searchInProgress;
    private boolean error;
    private int selection;
    private long lastAttempt;

    WeatherCard(MainActivity activity, LauncherStyle style, SharedPreferences preferences, ExecutorService worker) {
        this.activity = activity;
        this.style = style;
        this.preferences = preferences;
        this.worker = worker;
    }

    void attach(LinearLayout view) {
        view.addView(style.text("天气", 21, SECONDARY, false));
        value = style.text("", 37, TEXT, true);
        value.setMaxLines(1);
        activity.margin(view, value, -1, activity.dp(58), 10);
        status = style.text("", 17, SECONDARY, false);
        activity.margin(view, status, -1, activity.dp(28), 6);
        optionsButton = activity.button("选择城市", this::options);
        activity.margin(view, optionsButton, activity.dp(126), activity.dp(48), 8);
        render();
        refreshIfDue();
    }

    void refreshIfDue() {
        long updated = preferences.getLong("weatherAt", 0);
        long now = System.currentTimeMillis();
        if ((now < updated || now - updated >= FRESH_FOR || error)
                && (now < lastAttempt || now - lastAttempt >= RETRY_AFTER)) fetch();
    }

    private void options() {
        if (preferences.getString("city", "").isEmpty()) {
            selectCity();
        } else {
            new AlertDialog.Builder(activity).setTitle("天气")
                    .setItems(new String[]{"刷新天气", "更换城市"}, (dialog, option) -> {
                        if (option == 0) fetch();
                        else selectCity();
                    }).show();
        }
    }

    private void selectCity() {
        EditText text = new EditText(activity);
        text.setSingleLine(true);
        text.setHint("输入城市名");
        new AlertDialog.Builder(activity).setTitle("选择城市").setView(text)
                .setNegativeButton("取消", null)
                .setPositiveButton("搜索", (dialog, which) -> search(text.getText().toString().trim())).show();
    }

    private void search(String name) {
        if (name.isEmpty() || searchInProgress) return;
        searchInProgress = true;
        worker.execute(() -> {
            JSONArray matches;
            try {
                String url = "https://geocoding-api.open-meteo.com/v1/search?count=8&language=zh&name=" + Uri.encode(name);
                matches = request(url).optJSONArray("results");
            } catch (Exception failure) {
                matches = null;
            }
            JSONArray results = matches;
            activity.runOnUiThread(() -> {
                searchInProgress = false;
                if (activity.isDestroyed() || value == null || !value.isAttachedToWindow()) return;
                if (results == null || results.length() == 0) {
                    activity.toast("未找到城市，或网络暂不可用");
                    return;
                }
                showCities(results);
            });
        });
    }

    private void showCities(JSONArray results) {
        String[] labels = new String[results.length()];
        for (int index = 0; index < labels.length; index++) {
            JSONObject item = results.optJSONObject(index);
            labels[index] = item.optString("name") + " · " + item.optString("admin1", item.optString("country"));
        }
        new AlertDialog.Builder(activity).setTitle("选择城市").setItems(labels, (dialog, index) -> {
            JSONObject item = results.optJSONObject(index);
            selection++;
            error = false;
            fetching = false;
            preferences.edit().putString("city", item.optString("name"))
                    .putString("weatherCountry", item.optString("country_code"))
                    .putString("weatherProvince", item.optString("admin1"))
                    .putString("weatherLat", item.optString("latitude"))
                    .putString("weatherLon", item.optString("longitude"))
                    .remove("weatherLine").remove("weatherAt").remove("weatherSource").apply();
            fetch();
        }).show();
    }

    private void fetch() {
        String latitude = preferences.getString("weatherLat", "");
        String longitude = preferences.getString("weatherLon", "");
        if (latitude.isEmpty() || longitude.isEmpty() || fetching) return;
        int revision = selection;
        long startedAt = System.currentTimeMillis();
        String country = preferences.getString("weatherCountry", "");
        String province = preferences.getString("weatherProvince", "");
        String city = preferences.getString("city", "");
        lastAttempt = startedAt;
        fetching = true;
        render();
        worker.execute(() -> {
            WeatherSources.Reading result = null;
            try {
                result = WeatherSources.fetch(WeatherCard::request, latitude, longitude,
                        country, province, city, startedAt);
            } catch (Exception unavailable) {
                // Retain the last validated reading when providers are unavailable.
            }
            WeatherSources.Reading reading = result;
            activity.runOnUiThread(() -> {
                if (revision != selection || activity.isDestroyed()) return;
                fetching = false;
                error = reading == null;
                if (reading != null) {
                    preferences.edit().putString("weatherLine", reading.line)
                            .putString("weatherSource", reading.source)
                            .putLong("weatherAt", System.currentTimeMillis()).apply();
                }
                render();
            });
        });
    }

    private void render() {
        String city = preferences.getString("city", "");
        String line = preferences.getString("weatherLine", "");
        long updated = preferences.getLong("weatherAt", 0);
        if (value == null || status == null) return;
        value.setText(line.isEmpty() ? "—" : line);
        optionsButton.setText(city.isEmpty() ? "选择城市" : "天气选项");
        if (city.isEmpty()) {
            status.setText("选择城市后查看天气");
        } else if (fetching) {
            status.setText(city + " · 更新中");
        } else if (error || updated == 0 || System.currentTimeMillis() - updated >= FRESH_FOR) {
            String suffix = updated == 0 ? "暂时无法更新"
                    : "上次更新 " + DateFormat.getTimeFormat(activity).format(new Date(updated));
            status.setText(city + " · " + suffix);
        } else {
            status.setText(city + " · " + preferences.getString("weatherSource", "Open-Meteo"));
        }
    }

    private static JSONObject request(String url) throws Exception {
        HttpURLConnection link = (HttpURLConnection) new URL(url).openConnection();
        link.setConnectTimeout(5000);
        link.setReadTimeout(5000);
        try (InputStream input = link.getInputStream(); ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int count;
            while ((count = input.read(buffer)) != -1) {
                bytes.write(buffer, 0, count);
                if (bytes.size() > 256 * 1024) throw new java.io.IOException("Weather response too large");
            }
            return new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
        } finally {
            link.disconnect();
        }
    }
}
