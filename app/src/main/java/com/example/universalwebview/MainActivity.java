package com.example.universalwebview;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.content.Context;
import android.content.SharedPreferences;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceError;
import android.view.View;
import android.view.WindowInsets;
import android.widget.*;
import android.text.InputType;
import android.net.Uri;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import java.util.Base64;
import java.util.HashMap;
import java.util.ArrayList;
import android.os.Handler;
import android.os.Looper;
import android.webkit.WebResourceResponse;
import android.webkit.ConsoleMessage;
import android.webkit.CookieManager;
import android.webkit.WebSettings;
import android.webkit.SslErrorHandler;
import android.net.http.SslError;

public class MainActivity extends Activity {
    private static final String ALIAS = "webview_key_storage";
    private SharedPreferences prefs;
    private LinearLayout root, toolbar;
    private WebView web;
    private String site = "", token = "";
    private final ArrayList<String> servers = new ArrayList<>();
    private int activeIndex = -1;
    private boolean attemptDone = false;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable timeoutTask;
    private static final long TIMEOUT_MS = 12000;
    private TextView status;
    private String diagnostic = "";

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("config", Context.MODE_PRIVATE);
        for (int i=1; i<=5; i++) {
            String value = prefs.getString("url"+i, i==1 ? prefs.getString("url", "") : "");
            if (!value.isEmpty()) servers.add(value);
        }
        site = servers.isEmpty() ? "" : servers.get(0);
        try { token = decrypt(prefs.getString("key", "")); } catch (Exception e) { token = ""; Toast.makeText(this,"Stored key unavailable. Please enter it again.",Toast.LENGTH_LONG).show(); }
        if (site.isEmpty()) showSettings(); else showWeb();
    }
    private void initLayout(String title) {
        root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(Color.WHITE);
        // Keep all app controls below the status bar and above the navigation bar.
        // Android 15 enforces edge-to-edge for target SDK 35 apps.
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            int top, bottom, left, right;
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars());
                top = bars.top; bottom = bars.bottom; left = bars.left; right = bars.right;
            } else {
                top = insets.getSystemWindowInsetTop();
                bottom = insets.getSystemWindowInsetBottom();
                left = insets.getSystemWindowInsetLeft();
                right = insets.getSystemWindowInsetRight();
            }
            view.setPadding(left, top, right, bottom);
            return insets;
        });
        toolbar = new LinearLayout(this); toolbar.setOrientation(LinearLayout.HORIZONTAL); toolbar.setPadding(6,2,6,2);
        TextView label = new TextView(this); label.setText(title); label.setTextSize(16); label.setTextColor(Color.BLACK);
        toolbar.addView(label, new LinearLayout.LayoutParams(0,-2,1));
        root.addView(toolbar); setContentView(root);
    }
    private Button button(String text, Runnable action) {
        Button b = new Button(this); b.setText(text); b.setTextSize(12); b.setAllCaps(false); b.setMinimumHeight(0); b.setMinHeight(0); b.setOnClickListener(v -> action.run()); return b;
    }
    private boolean valid(String s) {
        try { Uri u = Uri.parse(s); return "https".equalsIgnoreCase(u.getScheme()) && u.getHost()!=null && !u.getHost().isEmpty() && u.getUserInfo()==null; }
        catch (Exception e) { return false; }
    }
    private void showSettings() {
        cancelTimeout();
        if (web != null) { web.destroy(); web = null; }
        initLayout("Website Settings");
        ScrollView scroll = new ScrollView(this); LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL); form.setPadding(24,20,24,24);
        TextView note = new TextView(this); note.setText("Enter an HTTPS website and optional API key. The key is sent as a Bearer header on the first page request only."); form.addView(note);
        EditText[] inputs = new EditText[5];
        for (int i=0; i<5; i++) {
            EditText field = new EditText(this); field.setSingleLine(true);
            field.setHint("Server " + (i+1) + " HTTPS URL" );
            field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
            field.setText(prefs.getString("url"+(i+1), i==0 ? site : ""));
            inputs[i] = field; form.addView(field);
        }
        EditText key = new EditText(this); key.setSingleLine(true); key.setHint("API key (optional)");
        key.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD); key.setText(token); form.addView(key);
        form.addView(button("Save & Launch", () -> {
            ArrayList<String> updated = new ArrayList<>();
            SharedPreferences.Editor edit = prefs.edit();
            for (int i=0; i<5; i++) {
                String value = inputs[i].getText().toString().trim();
                if (!value.isEmpty() && !valid(value)) {
                    inputs[i].setError("Enter a valid HTTPS URL or leave blank"); return;
                }
                edit.putString("url"+(i+1), value);
                if (!value.isEmpty()) updated.add(value);
            }
            if (updated.isEmpty()) { inputs[0].setError("At least one server is required"); return; }
            try {
                String newToken = key.getText().toString().trim();
                edit.putString("key",encrypt(newToken)).remove("url").apply();
                servers.clear(); servers.addAll(updated);
                site = servers.get(0); token = newToken; showWeb();
            } catch (Exception e) { Toast.makeText(this,"Could not save settings",Toast.LENGTH_LONG).show(); }
        }));
        if (!site.isEmpty()) form.addView(button("Cancel", this::showWeb));
        scroll.addView(form); root.addView(scroll);
    }
    private void showWeb() {
        cancelTimeout();
        if (web != null) { web.destroy(); web = null; }
        initLayout("Universal WebView");
        toolbar.addView(button("Refresh", () -> { if(web!=null) startAttempts(); }));
        toolbar.addView(button("Settings", this::showSettings));
        status = new TextView(this); status.setText("Connecting..."); status.setTextSize(12); status.setPadding(8,3,8,3); root.addView(status);
        web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setDatabaseEnabled(true);
        web.getSettings().setUseWideViewPort(true);
        web.getSettings().setLoadWithOverviewMode(true);
        web.getSettings().setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        web.getSettings().setAllowFileAccess(false);
        web.getSettings().setAllowContentAccess(false);
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onConsoleMessage(ConsoleMessage message) {
                if (message.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                    diagnostic = "Page script error: " + message.message();
                    if (status != null && attemptDone) status.setText(diagnostic);
                }
                return true;
            }
            @Override public void onProgressChanged(WebView view,int progress) {
                if(status!=null && !attemptDone) status.setText("Trying server " + (activeIndex+1) + ": " + progress + "%");
            }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri u=request.getUrl(); Uri home=Uri.parse(site);
                return !"https".equalsIgnoreCase(u.getScheme()) || !home.getHost().equalsIgnoreCase(u.getHost());
            }
            @Override public void onPageFinished(WebView view,String url) {
                if (!attemptDone && activeIndex>=0 && Uri.parse(url).getHost() != null && Uri.parse(url).getHost().equalsIgnoreCase(Uri.parse(site).getHost())) {
                    attemptDone=true; cancelTimeout();
                    if(status!=null) status.setText("Page loaded from server " + (activeIndex+1));
                      view.evaluateJavascript("(function(){return document.body ? document.body.innerText.trim().length : -1})()", value -> {
                          if (status != null && "0".equals(value)) status.setText("Page loaded but content is blank. " + diagnostic);
                      });
                }
            }
            @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if(request.isForMainFrame()) {
                    diagnostic = "Network error: " + error.getDescription();
                    failover();
                }
            }
            @Override public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
                handler.cancel(); // Never bypass certificate verification for a login page.
                diagnostic = "HTTPS certificate error: " + error.toString();
                failover();
            }
            @Override public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse response) {
                if(request.isForMainFrame() && response.getStatusCode()>=500) {
                    diagnostic = "Server HTTP " + response.getStatusCode();
                    failover();
                } else if(request.isForMainFrame() && response.getStatusCode()>=400 && status!=null) {
                    status.setText("HTTP " + response.getStatusCode() + ": check login or URL");
                }
            }
        });
        root.addView(web,new LinearLayout.LayoutParams(-1,0,1));
        startAttempts();
    }
    private void cancelTimeout() {
        if (timeoutTask != null) { handler.removeCallbacks(timeoutTask); timeoutTask = null; }
    }
    private void startAttempts() {
        cancelTimeout(); activeIndex = -1; attemptDone = false;
        tryNext();
    }
    private void failover() {
        if (attemptDone) return;
        attemptDone = true; cancelTimeout();
        // Post to avoid loading a new URL inside a WebView callback.
        handler.post(this::tryNext);
    }
    private void tryNext() {
        cancelTimeout();
        activeIndex++;
        if (activeIndex >= servers.size()) {
            attemptDone=true;
            status.setText("All servers failed. " + diagnostic);
            web.loadDataWithBaseURL(null,"<html><body><h3>No server available</h3><p>Check your connection and server addresses.</p></body></html>","text/html","UTF-8",null);
            return;
        }
        site = servers.get(activeIndex);
        attemptDone = false;
        status.setText("Trying server " + (activeIndex+1) + " of " + servers.size()); diagnostic = "";
        HashMap<String,String> headers = new HashMap<>();
        if (!token.isEmpty()) headers.put("Authorization","Bearer " + token);
        web.stopLoading();
        web.loadUrl(site,headers);
        final int thisAttempt = activeIndex;
        timeoutTask = () -> { if (!attemptDone && activeIndex == thisAttempt) failover(); };
        handler.postDelayed(timeoutTask,TIMEOUT_MS);
    }
    @Override public void onBackPressed() {
        if(web!=null && web.canGoBack()) web.goBack(); else if(web==null && !site.isEmpty()) showWeb(); else super.onBackPressed();
    }
    @Override protected void onDestroy() { cancelTimeout(); if(web!=null) web.destroy(); super.onDestroy(); }
    private SecretKey secret() throws Exception {
        KeyStore store=KeyStore.getInstance("AndroidKeyStore"); store.load(null);
        if(!store.containsAlias(ALIAS)) {
            KeyGenerator gen=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
            gen.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
            gen.generateKey();
        }
        return ((KeyStore.SecretKeyEntry)store.getEntry(ALIAS,null)).getSecretKey();
    }
    private String encrypt(String plain) throws Exception {
        if(plain.isEmpty()) return "";
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.ENCRYPT_MODE,secret());
        return Base64.getEncoder().encodeToString(cipher.getIV())+":"+Base64.getEncoder().encodeToString(cipher.doFinal(plain.getBytes("UTF-8")));
    }
    private String decrypt(String saved) throws Exception {
        if(saved==null||saved.isEmpty()) return "";
        String[] parts=saved.split(":",2);
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,secret(),new GCMParameterSpec(128,Base64.getDecoder().decode(parts[0])));
        return new String(cipher.doFinal(Base64.getDecoder().decode(parts[1])),"UTF-8");
    }
}
