package com.osfans.mcpdict.UI;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.net.Uri;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebViewClient;

import androidx.webkit.WebViewAssetLoader;

import com.osfans.mcpdict.Util.FontUtil;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.StringJoiner;

/** Keep the HTML table and section anchors, using the fonts selected for the dictionary. */
public final class DivisionHelp extends WebViewClient {
    private static final String PAGE = "https://" + WebViewAssetLoader.DEFAULT_DOMAIN + "/assets/help/division.htm";
    private final WebViewAssetLoader loader;

    public static void load(WebView view) {
        view.getSettings().setJavaScriptEnabled(false);
        view.setWebViewClient(new DivisionHelp(view.getContext()));
        view.loadUrl(PAGE);
    }

    private DivisionHelp(Context context) {
        String[] selection = FontUtil.getFontFamily().split(":", 2);
        StringBuilder css = new StringBuilder();
        StringJoiner families = new StringJoiner(", ");
        WebViewAssetLoader.Builder builder = new WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(context));
        addFont(builder, css, families, context.getResources(), FontUtil.getIpaFontId());
        if (selection.length == 2 && selection[1].startsWith("com.osfans.font.")) {
            try {
                Resources fonts = context.getPackageManager().getResourcesForApplication(selection[1]);
                for (String name : selection[0].split(",")) {
                    if ("serif".equals(name)) families.add("serif");
                    else if ("sans".equals(name)) families.add("sans-serif");
                    else addFont(builder, css, families, fonts, fonts.getIdentifier(name, "font", selection[1]));
                }
            } catch (PackageManager.NameNotFoundException ignored) {
                // The selected font package may have been uninstalled.
            }
        }
        families.add("serif".equals(FontUtil.getSystemFallbackFont()) ? "serif" : "sans-serif");
        css.append("body {font-family:").append(families).append(';');
        String features = FontUtil.getFontFeatureSettings();
        if (!features.isEmpty()) css.append("font-feature-settings:'").append(features).append("';");
        css.append('}');
        byte[] stylesheet = css.toString().getBytes(StandardCharsets.UTF_8);
        loader = builder.addPathHandler("/style/", path -> "division.css".equals(path)
                ? new WebResourceResponse("text/css", "UTF-8", new ByteArrayInputStream(stylesheet)) : null).build();
    }

    private static void addFont(WebViewAssetLoader.Builder builder, StringBuilder css, StringJoiner families,
                                Resources resources, int id) {
        if (id == 0) return;
        String face = "face_" + resources.getResourceEntryName(id);
        String path = "/fonts/" + face + "/";
        builder.addPathHandler(path, file -> "font".equals(file)
                ? new WebResourceResponse("application/octet-stream", null, resources.openRawResource(id)) : null);
        css.append("@font-face{font-family:").append(face).append(";src:url('").append(path)
                .append("font');font-display:swap;}");
        families.add(face);
    }

    @Override public WebResourceResponse shouldInterceptRequest(android.webkit.WebView view, WebResourceRequest request) {
        return loader.shouldInterceptRequest(request.getUrl());
    }

    @Override public boolean shouldOverrideUrlLoading(android.webkit.WebView view, WebResourceRequest request) {
        Uri url = request.getUrl();
        if (PAGE.equals(url.buildUpon().fragment(null).build().toString())) return false;
        if ("https".equals(url.getScheme()) || "http".equals(url.getScheme())) {
            try {
                view.getContext().startActivity(new Intent(Intent.ACTION_VIEW, url));
            } catch (ActivityNotFoundException ignored) {
                // No browser is installed. Keep the explanation open.
            }
        }
        return true;
    }
}
