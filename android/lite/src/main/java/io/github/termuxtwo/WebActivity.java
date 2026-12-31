package io.github.termuxtwo;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.ConsoleMessage;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;

/** Live preview for web pages and HTML games, with the JavaScript console. */
public class WebActivity extends Activity {

    private WebView web;
    private LinearLayout bar;
    private final StringBuilder console = new StringBuilder();

    static void open(Context context, String url, String source) {
        context.startActivity(new Intent(context, WebActivity.class)
            .putExtra("url", url).putExtra("source", source).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Ui.localized(base));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout screen = Ui.column(this);
        web = new WebView(this);
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        web.setWebViewClient(new WebViewClient());
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onConsoleMessage(ConsoleMessage m) {
                if (console.length() > 40000) console.delete(0, 20000);
                console.append(m.messageLevel()).append(' ').append(m.message())
                    .append("  (line ").append(m.lineNumber()).append(")\n");
                return true;
            }
        });

        bar = new LinearLayout(this);
        bar.addView(Ui.button(this, "⟳", v -> web.reload()));
        bar.addView(Ui.button(this, "URL", v -> Ui.ask(this, "URL", web.getUrl(),
            url -> web.loadUrl(url.contains("://") ? url : "http://" + url))));
        bar.addView(Ui.button(this, "Console", v -> {
            TextView view = new TextView(this);
            view.setText(console.length() == 0 ? "—" : console.toString());
            view.setTextIsSelectable(true);
            view.setPadding(32, 16, 32, 16);
            android.widget.ScrollView scroll = new android.widget.ScrollView(this);
            scroll.addView(view);
            new AlertDialog.Builder(this).setTitle("Console").setView(scroll)
                .setPositiveButton("OK", null)
                .setNeutralButton(Ui.t(this, "Clear", "مسح"), (d, w) -> console.setLength(0)).show();
        }));
        bar.addView(Ui.button(this, Ui.t(this, "Full screen", "ملء الشاشة"), v -> fullScreen(true)));
        String source = getIntent().getStringExtra("source");
        if (source != null) bar.addView(Ui.button(this, "</>", v -> startActivity(
            new Intent(this, ViewerActivity.class).putExtra("path", new File(source).getPath()).putExtra("source", true))));
        screen.addView(bar);
        screen.addView(web, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(screen);
        web.loadUrl(getIntent().getStringExtra("url"));
    }

    private void fullScreen(boolean on) {
        bar.setVisibility(on ? View.GONE : View.VISIBLE);
        getWindow().getDecorView().setSystemUiVisibility(on ? View.SYSTEM_UI_FLAG_FULLSCREEN
            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY : 0);
    }

    @Override
    public void onBackPressed() {
        if (bar.getVisibility() == View.GONE) fullScreen(false);
        else if (web.canGoBack()) web.goBack();
        else finish();
    }

    @Override
    protected void onDestroy() {
        web.destroy();
        super.onDestroy();
    }
}
