package in.rathik.preview;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Build;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import android.view.WindowInsets;
import android.webkit.*;
import android.widget.Toast;
import java.io.*;
import java.util.*;
import org.json.JSONObject;

public final class MainActivity extends Activity {
    private static final String HOST = "appassets.androidplatform.net";
    private static final String ORIGIN = "https://" + HOST;
    private static final int LOCATION = 20, DICTATION = 21;
    private WebView web;
    private TextToSpeech voice;
    private boolean voiceReady;
    private String speechField, pendingOrigin;
    private GeolocationPermissions.Callback pendingLocation;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        voice = new TextToSpeech(this, status -> voiceReady = status == TextToSpeech.SUCCESS);
        web = new WebView(this);
        web.setBackgroundColor(Color.WHITE);
        setContentView(web);
        if (Build.VERSION.SDK_INT >= 35) {
            web.setOnApplyWindowInsetsListener((view, insets) -> {
                android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                return insets;
            });
        }
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setGeolocationEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setSupportMultipleWindows(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        web.addJavascriptInterface(new NativeVoice(), "RathikNative");
        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri u = request.getUrl();
                if (local(u)) return asset(u);
                if ("https".equals(u.getScheme()) && "rathik-paired-sync-test.weedyjoy257.chatgpt.site".equals(u.getHost()) && (u.getPort() == -1 || u.getPort() == 443) && u.getPath() != null && u.getPath().startsWith("/api/") && !request.isForMainFrame()) return null;
                if ("https".equals(u.getScheme()) && "tile.openstreetmap.org".equals(u.getHost())
                    && u.getPath() != null && u.getPath().matches("/[0-9]+/[0-9]+/[0-9]+\\.png")) return null;
                return missing();
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri u = request.getUrl();
                if (local(u)) return false;
                if (request.isForMainFrame() && request.hasGesture() && "https".equals(u.getScheme())
                    && ("www.openstreetmap.org".equals(u.getHost()) || "www.google.com".equals(u.getHost()))) {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception ignored) { }
                }
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback callback) {
                if (!ORIGIN.equals(origin)) { callback.invoke(origin, false, false); return; }
                if (locationAllowed()) { callback.invoke(origin, true, false); return; }
                if (pendingLocation != null) pendingLocation.invoke(pendingOrigin, false, false);
                pendingOrigin = origin; pendingLocation = callback;
                requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION}, LOCATION);
            }
            @Override public void onPermissionRequest(PermissionRequest request) { request.deny(); }
        });
        String role = getPackageName().endsWith(".mechanic") ? "mechanic" : "driver";
        web.loadUrl(ORIGIN + "/assets/" + role + "/");
    }

    private boolean local(Uri u) { return u != null && "https".equals(u.getScheme()) && HOST.equals(u.getHost()) && (u.getPort() == -1 || u.getPort() == 443); }
    private boolean trustedPage() { return web != null && local(Uri.parse(web.getUrl() == null ? "" : web.getUrl())); }
    private boolean locationAllowed() { return checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED || checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED; }
    private WebResourceResponse missing() { return new WebResourceResponse("text/plain", "UTF-8", 404, "Not Found", Collections.emptyMap(), new ByteArrayInputStream(new byte[0])); }
    private WebResourceResponse asset(Uri u) {
        String p = u.getPath();
        if (p == null || !p.startsWith("/assets/") || p.contains("..") || p.contains("\\")) return missing();
        p = p.substring("/assets/".length()); if (p.isEmpty() || p.endsWith("/")) p += "index.html";
        String type = p.endsWith(".html") ? "text/html" : p.endsWith(".js") ? "application/javascript" : p.endsWith(".css") ? "text/css" : p.endsWith(".json") ? "application/json" : p.endsWith(".svg") ? "image/svg+xml" : p.endsWith(".png") ? "image/png" : "application/octet-stream";
        try { return new WebResourceResponse(type, type.startsWith("image/") && !p.endsWith(".svg") ? null : "UTF-8", getAssets().open(p)); }
        catch (IOException e) { return missing(); }
    }
    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(requestCode, permissions, grants);
        if (requestCode == LOCATION && pendingLocation != null) {
            pendingLocation.invoke(pendingOrigin, locationAllowed(), false);
            pendingLocation = null; pendingOrigin = null;
        }
    }
    final class NativeVoice {
        @JavascriptInterface public void shareText(String text) {
            runOnUiThread(() -> {
                if (!trustedPage() || text == null || text.length() > 300) return;
                Intent share = new Intent(Intent.ACTION_SEND);
                share.setType("text/plain");
                share.putExtra(Intent.EXTRA_TEXT, text);
                startActivity(Intent.createChooser(share, "Share Rathik pairing code"));
            });
        }
        @JavascriptInterface public void speak(String text, String lang) {
            runOnUiThread(() -> {
                if (!trustedPage() || text == null || text.length() > 4000) return;
                if (!voiceReady) { Toast.makeText(MainActivity.this, "Voice not ready", Toast.LENGTH_SHORT).show(); return; }
                int available = voice.setLanguage(Locale.forLanguageTag("hi-IN".equals(lang) ? "hi-IN" : "en-IN"));
                if (available == TextToSpeech.LANG_MISSING_DATA || available == TextToSpeech.LANG_NOT_SUPPORTED) {
                    Toast.makeText(MainActivity.this, "Install the required phone voice language", Toast.LENGTH_SHORT).show(); return;
                }
                voice.setSpeechRate(0.88f);
                voice.speak(text, TextToSpeech.QUEUE_FLUSH, null, "rathik-guide");
            });
        }
        @JavascriptInterface public void dictate(String field, String lang) {
            runOnUiThread(() -> {
                if (!trustedPage() || !Arrays.asList("first","location","notes").contains(field)) return;
                speechField = field;
                Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN".equals(lang) ? "hi-IN" : "en-IN");
                intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
                try { startActivityForResult(intent, DICTATION); }
                catch (Exception e) { speechField = null; Toast.makeText(MainActivity.this, "Voice input unavailable. Type or choose an icon.", Toast.LENGTH_LONG).show(); }
            });
        }
    }
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != DICTATION) return;
        String field = speechField; speechField = null;
        if (result != RESULT_OK || data == null || field == null || !trustedPage()) return;
        ArrayList<String> results = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
        if (results == null || results.isEmpty()) return;
        String resultText = results.get(0);
        if (resultText == null || resultText.length() > 2000) return;
        web.evaluateJavascript("window.rathikNativeSpoken&&window.rathikNativeSpoken("+JSONObject.quote(field)+","+JSONObject.quote(resultText)+")", null);
    }
    @Override public void onBackPressed() { if (web.canGoBack()) web.goBack(); else super.onBackPressed(); }
    @Override protected void onDestroy() {
        if (pendingLocation != null) pendingLocation.invoke(pendingOrigin, false, false);
        if (voice != null) { voice.stop(); voice.shutdown(); }
        if (web != null) { web.removeJavascriptInterface("RathikNative"); web.destroy(); }
        super.onDestroy();
    }
}
