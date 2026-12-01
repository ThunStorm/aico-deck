package dev.pro8.homeview.direct;

import android.content.Context;
import android.net.Uri;
import org.json.JSONObject;

/** Local-only adapter for the upstream HomeView music UI. */
public final class MusicEndpoint {
    private final NetEaseClient music;

    public MusicEndpoint(Context context) {
        music = new NetEaseClient(context.getApplicationContext());
    }

    public String get(String action, Uri uri) {
        try {
            return music.get(action, uri).put("ok", true).toString();
        } catch (Exception failure) {
            return failure(failure);
        }
    }

    public byte[] artwork(Uri uri) throws Exception {
        int size = Math.max(32, Math.min(512, Integer.parseInt(uri.getQueryParameter("size") == null
                ? "512" : uri.getQueryParameter("size"))));
        boolean ambient = "1".equals(uri.getQueryParameter("ambient"));
        return music.artwork(uri.getQueryParameter("url"), size, ambient);
    }

    public String post(String action, String payload) {
        try {
            if (payload.length() > 8192) throw new IllegalArgumentException("请求过大");
            JSONObject data = new JSONObject(payload);
            switch (action) {
                case "qr/start":
                    return music.qr("start", data).put("ok", true).toString();
                case "qr/check":
                    return music.qr("check", data).put("ok", true).toString();
                case "like":
                    return music.post("like", data).put("ok", true).toString();
                default:
                    throw new IllegalArgumentException("未找到音乐操作");
            }
        } catch (Exception failure) {
            return failure(failure);
        }
    }

    private static String failure(Exception failure) {
        String message = failure instanceof MusicServiceException || failure instanceof IllegalArgumentException
                || failure instanceof NetEaseClient.LoginFailure
                ? failure.getMessage() : "网易云音乐暂时无法连接，请稍后重试";
        return "{\"ok\":false,\"error\":" + JSONObject.quote(message) + "}";
    }
}
