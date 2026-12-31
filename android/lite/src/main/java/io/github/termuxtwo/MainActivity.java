package io.github.termuxtwo;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;
import com.termux.terminal.TerminalSessionClient;
import com.termux.view.TerminalView;
import com.termux.view.TerminalViewClient;

import java.util.Locale;

public class MainActivity extends Activity implements TerminalViewClient, TerminalSessionClient {

    private static final String TAG = "Termux2";

    // The session outlives the screen; KeepAliveService keeps the process running.
    private static TerminalSession session;
    private static MainActivity current;

    private TerminalView terminal;
    private TextView status;
    private TextView ctrlKey;
    private TextView altKey;
    private Linux linux;
    private SharedPreferences settings;
    private boolean ctrl;
    private boolean alt;
    private int textSize;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        settings = getSharedPreferences("settings", MODE_PRIVATE);
        applyLanguage();
        linux = new Linux(this);
        textSize = settings.getInt("textSize", sp(13));
        buildScreen();
        current = this;
        if (settings.getBoolean("checkUpdates", true)) AppUpdater.checkOnStart(this);
        if (session != null && session.isRunning()) {
            session.updateTerminalSessionClient(this);
            status.setVisibility(View.GONE);
            terminal.attachSession(session);
            terminal.requestFocus();
        } else {
            start();
        }
    }

    @Override
    protected void onDestroy() {
        if (current == this) current = null;
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        moveTaskToBack(true);
    }

    /** Ends the session and closes the app (menu, or the notification's Stop button). */
    static void quit() {
        TerminalSession ending = session;
        session = null;
        if (ending != null) ending.finishIfRunning();
        if (current != null) current.finishAndRemoveTask();
    }

    private void start() {
        status.setVisibility(View.VISIBLE);
        status.setText(linux.isInstalled()
            ? text("Starting…", "جارٍ التشغيل…")
            : text("Setting up Linux for the first time…", "جارٍ تجهيز لينكس لأول مرة…"));
        new Thread(() -> {
            Exception failure = null;
            try {
                linux.prepare();
            } catch (Exception e) {
                failure = e;
            }
            final Exception error = failure;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (error != null) {
                    status.setText(text("Setup failed:\n", "فشل التجهيز:\n") + error.getMessage());
                    return;
                }
                status.setVisibility(View.GONE);
                newSession();
            });
        }, "setup").start();
    }

    private void newSession() {
        if (session != null) session.finishIfRunning();
        session = new TerminalSession(linux.program(), linux.directory(),
            linux.arguments(arabic(), settings.getBoolean("checkUpdates", true)),
            linux.environment(), 5000, this);
        terminal.attachSession(session);
        terminal.requestFocus();
        KeepAliveService.start(this);
    }

    // ---- screen ----

    private void buildScreen() {
        LinearLayout screen = new LinearLayout(this);
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.setBackgroundColor(Color.BLACK);
        screen.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);

        terminal = new TerminalView(this, null);
        terminal.setTerminalViewClient(this);
        terminal.setTextSize(textSize);
        terminal.setTypeface(Typeface.MONOSPACE);
        terminal.setFocusable(true);
        terminal.setFocusableInTouchMode(true);
        terminal.setKeepScreenOn(false);

        status = new TextView(this);
        status.setTextColor(Color.WHITE);
        status.setTypeface(Typeface.MONOSPACE);
        status.setPadding(dp(16), dp(16), dp(16), dp(16));

        FrameLayout area = new FrameLayout(this);
        area.addView(terminal);
        area.addView(status);
        screen.addView(area, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        screen.addView(row(new String[]{"ESC", "/", "-", "HOME", "↑", "END", "PGUP", "☰"}));
        screen.addView(row(new String[]{"TAB", "CTRL", "ALT", "|", "←", "↓", "→", "PGDN"}));
        setContentView(screen);
    }

    private LinearLayout row(String[] labels) {
        LinearLayout row = new LinearLayout(this);
        for (String label : labels) {
            TextView key = new TextView(this);
            key.setText(label);
            key.setTextColor(Color.WHITE);
            key.setTextSize(13);
            key.setGravity(Gravity.CENTER);
            key.setFocusable(true);
            key.setClickable(true);
            key.setOnClickListener(v -> press(label));
            if (label.equals("CTRL")) ctrlKey = key;
            if (label.equals("ALT")) altKey = key;
            row.addView(key, new LinearLayout.LayoutParams(0, dp(40), 1));
        }
        return row;
    }

    private void press(String label) {
        if (label.equals("☰")) { menu(); return; }
        if (label.equals("CTRL")) { ctrl = !ctrl; showModifiers(); return; }
        if (label.equals("ALT")) { alt = !alt; showModifiers(); return; }
        if (session == null) return;
        int code;
        switch (label) {
            case "ESC": code = KeyEvent.KEYCODE_ESCAPE; break;
            case "TAB": code = KeyEvent.KEYCODE_TAB; break;
            case "HOME": code = KeyEvent.KEYCODE_MOVE_HOME; break;
            case "END": code = KeyEvent.KEYCODE_MOVE_END; break;
            case "PGUP": code = KeyEvent.KEYCODE_PAGE_UP; break;
            case "PGDN": code = KeyEvent.KEYCODE_PAGE_DOWN; break;
            case "↑": code = KeyEvent.KEYCODE_DPAD_UP; break;
            case "↓": code = KeyEvent.KEYCODE_DPAD_DOWN; break;
            case "←": code = KeyEvent.KEYCODE_DPAD_LEFT; break;
            case "→": code = KeyEvent.KEYCODE_DPAD_RIGHT; break;
            default:
                terminal.inputCodePoint(TerminalView.KEY_EVENT_SOURCE_VIRTUAL_KEYBOARD, label.charAt(0), false, false);
                return;
        }
        terminal.handleKeyCode(code, 0);
    }

    private void showModifiers() {
        ctrlKey.setBackgroundColor(ctrl ? 0xFF6495ED : Color.TRANSPARENT);
        altKey.setBackgroundColor(alt ? 0xFF6495ED : Color.TRANSPARENT);
    }

    // ---- menu and settings ----

    private void menu() {
        boolean check = settings.getBoolean("checkUpdates", true);
        boolean awake = settings.getBoolean("keepAwake", true);
        String[] items = {
            text("Paste", "لصق"),
            text("Keyboard", "لوحة المفاتيح"),
            text("New session", "جلسة جديدة"),
            text("Language: العربية", "اللغة: English"),
            check ? text("Update check: on", "فحص التحديثات: مفعّل") : text("Update check: off", "فحص التحديثات: متوقف"),
            text("Check for updates", "التحقق من التحديثات"),
            text("Allow phone storage", "السماح بملفات الهاتف"),
            awake ? text("Stay awake with screen off: on", "العمل والشاشة مطفأة: مفعّل")
                  : text("Stay awake with screen off: off", "العمل والشاشة مطفأة: متوقف"),
            text("Allow background (battery)", "السماح بالعمل في الخلفية (البطارية)"),
            text("Exit", "إنهاء")
        };
        new AlertDialog.Builder(this).setItems(items, (dialog, which) -> {
            switch (which) {
                case 0: onPasteTextFromClipboard(session); break;
                case 1: showKeyboard(); break;
                case 2: if (linux.isInstalled()) newSession(); break;
                case 3:
                    settings.edit().putString("language", arabic() ? "en" : "ar").apply();
                    applyLanguage();
                    if (linux.isInstalled()) newSession();
                    break;
                case 4: settings.edit().putBoolean("checkUpdates", !check).apply(); break;
                case 5: AppUpdater.checkNow(this); break;
                case 6:
                    requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE,
                        Manifest.permission.WRITE_EXTERNAL_STORAGE}, 1);
                    break;
                case 7:
                    settings.edit().putBoolean("keepAwake", !awake).apply();
                    if (session != null && session.isRunning()) KeepAliveService.start(this);
                    break;
                case 8: allowBackground(); break;
                case 9: KeepAliveService.stop(this); quit(); break;
                default: break;
            }
        }).show();
    }

    private void allowBackground() {
        PowerManager power = (PowerManager) getSystemService(Context.POWER_SERVICE);
        if (power.isIgnoringBatteryOptimizations(getPackageName())) {
            Toast.makeText(this, text("Already allowed", "مسموح بالفعل"), Toast.LENGTH_SHORT).show();
            return;
        }
        startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:" + getPackageName())));
    }

    private boolean arabic() {
        String saved = settings.getString("language", null);
        String language = saved != null ? saved
            : getResources().getConfiguration().getLocales().get(0).getLanguage();
        return "ar".equals(language);
    }

    private void applyLanguage() {
        Locale.setDefault(new Locale(arabic() ? "ar" : "en"));
    }

    private String text(String en, String ar) {
        return arabic() ? ar : en;
    }

    private void showKeyboard() {
        terminal.requestFocus();
        ((InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE)).showSoftInput(terminal, 0);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private int sp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().scaledDensity);
    }

    @Override
    public void onConfigurationChanged(Configuration configuration) {
        super.onConfigurationChanged(configuration);
        applyLanguage();
    }

    // ---- TerminalViewClient ----

    @Override
    public float onScale(float scale) {
        if (scale < 0.9f || scale > 1.1f) {
            textSize = Math.max(sp(8), Math.min(sp(32), textSize + (scale > 1f ? 2 : -2)));
            terminal.setTextSize(textSize);
            settings.edit().putInt("textSize", textSize).apply();
            return 1.0f;
        }
        return scale;
    }

    @Override public void onSingleTapUp(MotionEvent e) { showKeyboard(); }
    @Override public boolean shouldBackButtonBeMappedToEscape() { return false; }
    @Override public boolean shouldEnforceCharBasedInput() { return true; }
    @Override public boolean shouldUseCtrlSpaceWorkaround() { return false; }
    @Override public boolean isTerminalViewSelected() { return true; }
    @Override public void copyModeChanged(boolean copyMode) {}
    @Override public boolean onKeyDown(int keyCode, KeyEvent e, TerminalSession current) {
        if (keyCode == KeyEvent.KEYCODE_ENTER && !current.isRunning()) {
            newSession();
            return true;
        }
        return false;
    }
    @Override public boolean onKeyUp(int keyCode, KeyEvent e) { return false; }
    @Override public boolean onLongPress(MotionEvent event) { return false; }
    @Override public boolean readControlKey() { return ctrl; }
    @Override public boolean readAltKey() { return alt; }
    @Override public boolean readShiftKey() { return false; }
    @Override public boolean readFnKey() { return false; }

    @Override
    public boolean onCodePoint(int codePoint, boolean ctrlDown, TerminalSession current) {
        // CTRL and ALT apply to one key, then switch off.
        if (ctrl || alt) {
            ctrl = false;
            alt = false;
            showModifiers();
        }
        return false;
    }

    @Override public void onEmulatorSet() {}

    // ---- TerminalSessionClient ----

    @Override public void onTextChanged(TerminalSession changed) { if (changed == session) terminal.onScreenUpdated(); }
    @Override public void onTitleChanged(TerminalSession changed) {}
    @Override
    public void onSessionFinished(TerminalSession finished) {
        if (finished != session) return;
        terminal.onScreenUpdated();
        KeepAliveService.stop(this);
    }

    @Override
    public void onCopyTextToClipboard(TerminalSession current, String copied) {
        ((ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE))
            .setPrimaryClip(ClipData.newPlainText("Termux 2", copied));
    }

    @Override
    public void onPasteTextFromClipboard(TerminalSession current) {
        ClipData clip = ((ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE)).getPrimaryClip();
        TerminalEmulator emulator = current == null ? null : current.getEmulator();
        if (emulator == null || clip == null || clip.getItemCount() == 0) return;
        CharSequence value = clip.getItemAt(0).coerceToText(this);
        if (value != null) emulator.paste(value.toString());
    }

    @Override public void onBell(TerminalSession current) {}
    @Override public void onColorsChanged(TerminalSession current) { terminal.onScreenUpdated(); }
    @Override public void onTerminalCursorStateChange(boolean state) {}
    @Override public void setTerminalShellPid(TerminalSession current, int pid) {}
    @Override public Integer getTerminalCursorStyle() { return null; }

    @Override public void logError(String tag, String message) { Log.e(TAG, message); }
    @Override public void logWarn(String tag, String message) { Log.w(TAG, message); }
    @Override public void logInfo(String tag, String message) {}
    @Override public void logDebug(String tag, String message) {}
    @Override public void logVerbose(String tag, String message) {}
    @Override public void logStackTraceWithMessage(String tag, String message, Exception e) { Log.e(TAG, message, e); }
    @Override public void logStackTrace(String tag, Exception e) { Log.e(TAG, "error", e); }
    public boolean hasLogLevelDebug() { return false; }
    public boolean hasLogLevelVerbose() { return false; }
}
