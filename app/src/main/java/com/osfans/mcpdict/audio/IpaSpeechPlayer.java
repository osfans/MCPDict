package com.osfans.mcpdict.audio;

import android.app.Activity;
import android.util.Log;
import android.view.View;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.webkit.WebViewAssetLoader;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import com.osfans.mcpdict.DB;
import com.osfans.mcpdict.R;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URLConnection;
import java.util.Collections;

/** Activity-owned, offline playback of the IPA-TTS dictionary voice. */
public final class IpaSpeechPlayer {
    private static final String TAG = "IpaSpeech";
    private static final String ORIGIN = "https://appassets.androidplatform.net";
    private static final String PAGE = ORIGIN + "/ipa/player.html";
    private final Activity activity;
    private WebView web;
    private boolean loaded;
    private int selection;
    private JSONObject pending;

    public IpaSpeechPlayer(Activity activity) {
        this.activity = activity;
    }

    public static boolean isAvailable(Activity activity) {
        try (InputStream ignored = activity.getAssets().open("ipa_tts/engine/source.zip")) {
            return WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER);
        } catch (IOException error) {
            return false;
        }
    }

    public void play(String table, String raw, String preferred) {
        JSONObject tones = DB.getToneName(table);
        try {
            pending = new JSONObject()
                    .put("table", table)
                    .put("ipa", raw)
                    .put("tones", tones == null ? "{}" : tones.toString())
                    .put("preferred", preferred);
        } catch (JSONException error) {
            show(R.string.ipa_voice_reading_error);
            return;
        }
        ++selection;
        if (web == null) {
            show(R.string.ipa_voice_loading);
            open();
        }
        submit();
    }

    private void submit() {
        if (!loaded || pending == null) return;
        String request = JSONObject.quote(pending.toString());
        pending = null;
        web.evaluateJavascript("window.speak(" + selection + ", JSON.parse(" + request + "))", null);
    }

    private void show(int message) {
        Toast.makeText(activity, message, Toast.LENGTH_SHORT).show();
    }

    private WebResourceResponse resource(String path) {
        try {
            InputStream file = activity.getAssets().open("ipa_tts/" + path);
            String mime = path.endsWith(".wasm") ? "application/wasm"
                    : path.endsWith(".js") || path.endsWith(".mjs") ? "text/javascript"
                    : URLConnection.guessContentTypeFromName(path);
            return new WebResourceResponse(mime == null ? "application/octet-stream" : mime, null, file);
        } catch (IOException error) {
            return blocked();
        }
    }

    private static WebResourceResponse blocked() {
        return new WebResourceResponse("text/plain", "UTF-8", 404, "Not Found",
                Collections.emptyMap(), new ByteArrayInputStream(new byte[0]));
    }

    private void open() {
        WebViewAssetLoader loader = new WebViewAssetLoader.Builder()
                .addPathHandler("/ipa/", this::resource)
                .build();
        web = new WebView(activity);
        web.setAlpha(0f);
        web.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        web.setFocusable(false);
        web.setClickable(false);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setMediaPlaybackRequiresUserGesture(false);
        web.getSettings().setAllowFileAccess(false);
        web.getSettings().setAllowContentAccess(false);
        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                WebResourceResponse response = loader.shouldInterceptRequest(request.getUrl());
                return response != null ? response : blocked();
            }

            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return true;
            }

            @Override public void onPageFinished(WebView view, String url) {
                if (view != web || !PAGE.equals(url)) return;
                loaded = true;
                submit();
            }

            @Override public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                if (view == web) {
                    close();
                    show(R.string.ipa_voice_engine_error);
                }
                return true;
            }
        });
        WebViewCompat.addWebMessageListener(web, "AndroidSpeech", Collections.singleton(ORIGIN),
                (view, message, origin, mainFrame, reply) -> {
                    if (view == web && mainFrame) handleMessage(message.getData());
                });
        activity.addContentView(web, new FrameLayout.LayoutParams(1, 1));
        web.loadUrl(PAGE);
    }

    private void handleMessage(String json) {
        try {
            JSONObject message = new JSONObject(json);
            if (message.optInt("id") != selection) return;
            switch (message.optString("state")) {
                case "playing" -> Log.d(TAG, "Synthesized and started playback");
                case "reading_error" -> {
                    Log.w(TAG, message.optString("detail"));
                    show(R.string.ipa_voice_reading_error);
                }
                case "engine_error" -> {
                    Log.e(TAG, message.optString("detail"));
                    close();
                    show(R.string.ipa_voice_engine_error);
                }
            }
        } catch (JSONException error) {
            Log.w(TAG, "Invalid playback response", error);
        }
    }

    public void stop() {
        ++selection;
        pending = null;
        if (loaded) web.evaluateJavascript("window.stopSpeech()", null);
    }

    public void close() {
        pending = null;
        loaded = false;
        if (web == null) return;
        if (web.getParent() instanceof android.view.ViewGroup parent) parent.removeView(web);
        web.destroy();
        web = null;
    }
}
