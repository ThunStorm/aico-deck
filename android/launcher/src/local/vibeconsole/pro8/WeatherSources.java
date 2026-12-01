package local.vibeconsole.pro8;

import android.net.Uri;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
import org.json.JSONObject;

final class WeatherSources {
    interface Fetcher {
        JSONObject get(String url) throws Exception;
    }

    static final class Reading {
        final String line;
        final String source;

        Reading(double temperature, String condition, String source) throws IOException {
            if (!Double.isFinite(temperature) || temperature < -100 || temperature > 70) {
                throw new IOException("天气温度超出范围");
            }
            this.line = Math.round(temperature) + "°  " + condition;
            this.source = source;
        }
    }

    static Reading fetch(Fetcher fetcher, String lat, String lon, String country,
                         String province, String city, long now) throws Exception {
        try {
            String url = "https://api.open-meteo.com/v1/forecast?current=temperature_2m,weather_code"
                    + "&timeformat=unixtime&latitude=" + Uri.encode(lat) + "&longitude=" + Uri.encode(lon);
            JSONObject current = fetcher.get(url).getJSONObject("current");
            requireRecent(current.getLong("time") * 1000L, now);
            return new Reading(current.getDouble("temperature_2m"),
                    condition(current.getInt("weather_code")), "Open-Meteo");
        } catch (Exception primary) {
            if (!"CN".equals(country) || province.isEmpty() || city.isEmpty()) throw primary;
            String name = city.startsWith(province) ? city : province + city;
            JSONObject fallback = fetcher.get("https://uapis.cn/api/v1/misc/weather?city=" + Uri.encode(name));
            String matchedCity = fallback.optString("district").trim();
            if (matchedCity.isEmpty()) matchedCity = fallback.optString("city");
            if (!shortName(province).equals(shortName(fallback.optString("province")))
                    || !shortName(city).equals(shortName(matchedCity))) {
                throw new IOException("备用天气城市与所选城市不一致");
            }
            SimpleDateFormat chinaTime = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT);
            chinaTime.setLenient(false);
            chinaTime.setTimeZone(TimeZone.getTimeZone("Asia/Shanghai"));
            Date reported = chinaTime.parse(fallback.getString("report_time"));
            requireRecent(reported.getTime(), now);
            return new Reading(fallback.getDouble("temperature"), fallback.getString("weather"), "UAPI");
        }
    }

    private static String shortName(String name) {
        return name.trim().replaceFirst("(?:维吾尔自治区|壮族自治区|回族自治区|自治区|特别行政区|[市省])$", "");
    }

    private static void requireRecent(long timestamp, long now) throws IOException {
        if (timestamp < now - 6L * 3_600_000 || timestamp > now + 15L * 60_000) {
            throw new IOException("天气数据已过期或时间无效");
        }
    }

    private static String condition(int code) {
        if (code == 0) return "晴";
        if (code <= 3) return "多云";
        if (code <= 48) return "雾";
        if (code >= 95) return "雷雨";
        if (code >= 71 && code <= 77 || code >= 85) return "雪";
        return "雨";
    }
}
