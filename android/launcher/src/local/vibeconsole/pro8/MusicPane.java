package local.vibeconsole.pro8;

import android.app.Activity;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import dev.pro8.homeview.direct.MusicEndpoint;

final class MusicPane {
    private static final String ORIGIN = "https://music.vibe.invalid";
    private static final String HOST = "music.vibe.invalid";
    private static final String ROUTE = "/api/frame/netease/";
    private static final String CONTENT_SECURITY_POLICY = "default-src 'self'; script-src 'self'; "
            + "img-src 'self' data: blob:; style-src 'self' 'unsafe-inline'; "
            + "media-src 'self' https://*.music.126.net; worker-src 'self' blob:; "
            + "object-src 'none'; frame-src 'none'; base-uri 'none'";

    private final Activity activity;
    private final Runnable exit;
    private final Consumer<MusicPane> releasePane;
    private final MusicEndpoint endpoint;
    private final ExecutorService commands = Executors.newSingleThreadExecutor();
    private final WebView web;
    private volatile boolean closed;
    private boolean visible;
    private boolean foreground;
    private int releaseGeneration;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable trim = this::trimPresentation;
    private final Runnable release = this::releaseIfIdle;

    MusicPane(Activity activity, Runnable exit, Consumer<MusicPane> releasePane, boolean standalone) {
        this.activity = activity;
        this.exit = exit;
        this.releasePane = releasePane;
        endpoint = new MusicEndpoint(activity);
        web = new WebView(activity);
        web.setBackgroundColor(LauncherStyle.BACKGROUND);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setAllowFileAccess(false);
        web.getSettings().setAllowContentAccess(false);
        web.getSettings().setMediaPlaybackRequiresUserGesture(false);
        web.addJavascriptInterface(new Commands(), "VibeMusic");
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (!request.isForMainFrame() || !isLocal(request.getUrl())) return true;
                String path = request.getUrl().getPath();
                if ("/frame/hv/".equals(path)) exit.run();
                return !"/frame/hv/music/".equals(path);
            }

            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return serve(request);
            }

            @Override public void onPageFinished(WebView view, String url) {
                updateVisibility();
            }
        });
        web.loadUrl(ORIGIN + "/frame/hv/music/" + (standalone ? "?standalone=1" : ""));
    }

    WebView view() {
        return web;
    }

    void setVisible(boolean visible) {
        this.visible = visible;
        web.setVisibility(visible ? View.VISIBLE : View.INVISIBLE);
        updateVisibility();
    }

    void setForeground(boolean foreground) {
        this.foreground = foreground;
        updateVisibility();
    }

    void back() {
        web.evaluateJavascript("if (location.origin === '" + ORIGIN
                + "') window.postMessage({type:'hv-music:action',action:'back'},location.origin);", null);
    }

    void close() {
        closed = true;
        MusicPlaybackService.setPlaying(activity, false);
        handler.removeCallbacks(trim);
        handler.removeCallbacks(release);
        commands.shutdownNow();
        web.removeJavascriptInterface("VibeMusic");
        web.stopLoading();
        web.destroy();
    }

    private boolean isPresented() {
        return visible && foreground;
    }

    private void updateVisibility() {
        if (closed) return;
        boolean presented = isPresented();
        web.evaluateJavascript("if (location.origin === '" + ORIGIN
                + "') window.postMessage({type:'hv-music:visibility',visible:" + presented
                + "},location.origin);", null);
        handler.removeCallbacks(trim);
        if (!presented) handler.postDelayed(trim, 900);
        scheduleRelease();
    }

    private void trimPresentation() {
        if (closed || isPresented()) return;
        web.evaluateJavascript("typeof HVMusicTrimUI === 'function' && HVMusicTrimUI();", null);
    }

    private void scheduleRelease() {
        if (closed) return;
        ++releaseGeneration;
        handler.removeCallbacks(release);
        if (!isPresented()) handler.postDelayed(release, 20_000);
    }

    private void releaseIfIdle() {
        releaseIfIdle(null);
    }

    void releaseIfIdle(Consumer<Boolean> completion) {
        if (closed || isPresented()) {
            if (completion != null) completion.accept(false);
            return;
        }
        int generation = releaseGeneration;
        web.evaluateJavascript("(function(){if(typeof HVMusicCanRelease!=='function'||!HVMusicCanRelease())"
                + "return false;HVMusicRemember();return true;})()", idle -> {
            boolean released = !closed && !isPresented() && generation == releaseGeneration && "true".equals(idle);
            if (released) {
                android.util.Log.i("VibeMusic", "Releasing idle music view");
                releasePane.accept(this);
            }
            if (completion != null) completion.accept(released);
        });
    }

    private static boolean isLocal(Uri uri) {
        return "https".equals(uri.getScheme()) && HOST.equals(uri.getHost()) && uri.getPort() == -1;
    }

    private WebResourceResponse serve(WebResourceRequest request) {
        Uri uri = request.getUrl();
        if (!isLocal(uri)) {
            String host = uri.getHost();
            if (!request.isForMainFrame() && "https".equals(uri.getScheme()) && host != null
                    && host.endsWith(".music.126.net") && uri.getUserInfo() == null) return null;
            return missing();
        }
        String path = uri.getPath();
        if (!"GET".equals(request.getMethod()) || path == null || path.contains("..")) return missing();
        if (path.startsWith(ROUTE)) {
            String action = path.substring(ROUTE.length());
            if ("art".equals(action)) {
                try {
                    return response("image/jpeg", new ByteArrayInputStream(endpoint.artwork(uri)));
                } catch (Exception unavailable) {
                    return missing();
                }
            }
            return response("application/json", bytes(endpoint.get(action, uri)));
        }
        if ("/frame/hv/music/".equals(path)) path += "index.html";
        if (!path.startsWith("/frame/")) return missing();
        try {
            InputStream stream = activity.getAssets().open(path.substring(1));
            return response(type(path), stream);
        } catch (IOException unavailable) {
            return missing();
        }
    }

    private static String type(String path) {
        if (path.endsWith(".js")) return "application/javascript";
        if (path.endsWith(".css")) return "text/css";
        if (path.endsWith(".png")) return "image/png";
        if (path.endsWith(".svg")) return "image/svg+xml";
        return "text/html";
    }

    private static InputStream bytes(String value) {
        return new ByteArrayInputStream(value.getBytes(StandardCharsets.UTF_8));
    }

    private static WebResourceResponse response(String contentType, InputStream body) {
        return new WebResourceResponse(contentType, "UTF-8", 200, "OK",
                Collections.singletonMap("Content-Security-Policy", CONTENT_SECURITY_POLICY), body);
    }

    private static WebResourceResponse missing() {
        return new WebResourceResponse("text/plain", "UTF-8", 404, "Not Found",
                Collections.emptyMap(), bytes(""));
    }

    public final class Commands {
        @JavascriptInterface public void post(int id, String path, String payload) {
            if (closed || path == null || !path.startsWith(ROUTE) || payload == null) return;
            try {
                commands.execute(() -> {
                    String result = endpoint.post(path.substring(ROUTE.length()), payload);
                    web.post(() -> {
                        if (!closed) web.evaluateJavascript("window.vibeMusicComplete(" + id + ","
                                + org.json.JSONObject.quote(result) + ");", null);
                    });
                });
            } catch (java.util.concurrent.RejectedExecutionException closedDuringCall) {
                // The launcher can be closed during a page request.
            }
        }

        @JavascriptInterface public void playbackActive(boolean active) {
            handler.post(() -> {
                if (!closed) MusicPlaybackService.setPlaying(activity, active);
            });
        }

        @JavascriptInterface public void idle() {
            handler.post(MusicPane.this::scheduleRelease);
        }

        @JavascriptInterface public void home() {
            activity.runOnUiThread(() -> {
                if (!closed && visible) exit.run();
            });
        }
    }
}
