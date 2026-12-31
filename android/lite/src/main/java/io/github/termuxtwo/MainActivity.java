package io.github.termuxtwo;

import android.Manifest;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.PowerManager;
import android.os.StatFs;
import android.provider.Settings;
import android.util.Log;
import android.view.ContextMenu;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MenuItem;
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
import android.content.pm.PackageManager;
import android.os.Environment;
import android.os.FileObserver;
import android.widget.HorizontalScrollView;
import android.widget.ScrollView;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.IOException;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;

public class MainActivity extends Activity implements TerminalViewClient, TerminalSessionClient {

    private static final String TAG = "Termux2";

    // The session outlives the screen; KeepAliveService keeps the process running.
    private static TerminalSession session;
    private static final List<TerminalSession> sessions = new ArrayList<>();
    private static String pendingInput;
    private static MainActivity current;

    private TerminalView terminal;
    private LinearLayout tabs;
    private FileObserver requests;
    private TextView status;
    private TextView ctrlKey;
    private TextView altKey;
    private Linux linux;
    private SharedPreferences settings;
    private boolean ctrl;
    private boolean alt;
    private int textSize;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Ui.localized(base));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        settings = getSharedPreferences("settings", MODE_PRIVATE);
        linux = new Linux(this);
        textSize = settings.getInt("textSize", sp(13));
        buildScreen();
        current = this;
        if (settings.getBoolean("checkUpdates", true)) AppUpdater.checkOnStart(this);
        if (session != null && session.isRunning()) {
            session.updateTerminalSessionClient(this);
            for (TerminalSession each : sessions) each.updateTerminalSessionClient(this);
            status.setVisibility(View.GONE);
            show(session);
            watchRequests();
        } else {
            start();
        }
    }

    @Override
    protected void onDestroy() {
        if (current == this) current = null;
        if (requests != null) requests.stopWatching();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        moveTaskToBack(true);
    }

    /** Ends the session and closes the app (menu, or the notification's Stop button). */
    static void quit() {
        List<TerminalSession> ending = new ArrayList<>(sessions);
        sessions.clear();
        session = null;
        for (TerminalSession each : ending) each.finishIfRunning();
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
                watchRequests();
                newSession();
            });
        }, "setup").start();
    }

    private void newSession() {
        // A finished tab is replaced; running ones stay.
        if (session != null && !session.isRunning()) sessions.remove(session);
        if (sessions.size() >= 8) return;
        TerminalSession created = new TerminalSession(linux.program(), linux.directory(),
            linux.arguments(arabic(), settings.getBoolean("checkUpdates", true)),
            linux.environment(), 5000, this);
        sessions.add(created);
        show(created);
        KeepAliveService.start(this);
    }

    private void show(TerminalSession chosen) {
        session = chosen;
        terminal.attachSession(chosen);
        terminal.onScreenUpdated();
        terminal.requestFocus();
        buildTabs();
    }

    private void closeSession() {
        if (session == null) return;
        TerminalSession closing = session;
        sessions.remove(closing);
        closing.finishIfRunning();
        if (sessions.isEmpty()) {
            session = null;
            KeepAliveService.stop(this);
            quit();
        } else {
            show(sessions.get(sessions.size() - 1));
        }
    }

    private void buildTabs() {
        tabs.removeAllViews();
        for (int i = 0; i < sessions.size(); i++) {
            TerminalSession each = sessions.get(i);
            TextView tab = Ui.button(this, String.valueOf(i + 1), v -> show(each));
            if (each == session) tab.setBackgroundColor(0xFF335577);
            tabs.addView(tab);
        }
        tabs.addView(Ui.button(this, "+", v -> { if (linux.isInstalled()) newSession(); }));
    }

    /** Types into the current terminal (used by the editor's run button). */
    static void type(String input) {
        if (session != null && session.isRunning()) session.write(input);
        else pendingInput = input;
    }

    /** "open" and "share" inside Linux leave a small request file in /tmp. */
    private void watchRequests() {
        File temp = linux.temp();
        temp.mkdirs();
        if (requests != null) requests.stopWatching();
        requests = new FileObserver(temp.getPath(), FileObserver.MOVED_TO) {
            @Override
            public void onEvent(int event, String path) {
                if (".app-request".equals(path)) runOnUiThread(() -> handleRequest());
            }
        };
        requests.startWatching();
    }

    private void handleRequest() {
        File request = new File(linux.temp(), ".app-request");
        try (BufferedReader in = new BufferedReader(new FileReader(request))) {
            String action = in.readLine();
            String target = in.readLine();
            if (action == null || target == null) return;
            if (action.equals("web")) {
                WebActivity.open(this, target, null);
                return;
            }
            File file = linux.follow(linux.file(target));
            if (action.equals("share")) FileShare.send(this, file, false);
            else if (file.isDirectory()) startActivity(new Intent(this, FilesActivity.class));
            else ViewerActivity.open(this, file);
        } catch (IOException ignored) {
        } finally {
            request.delete();
        }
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
        // "More..." in the selection bar opens this list.
        registerForContextMenu(terminal);

        status = new TextView(this);
        status.setTextColor(Color.WHITE);
        status.setTypeface(Typeface.MONOSPACE);
        status.setPadding(dp(16), dp(16), dp(16), dp(16));

        LinearLayout top = new LinearLayout(this);
        tabs = new LinearLayout(this);
        HorizontalScrollView scroller = new HorizontalScrollView(this);
        scroller.addView(tabs);
        top.addView(scroller, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        top.addView(Ui.button(this, "📁", v -> { if (linux.isInstalled()) startActivity(new Intent(this, FilesActivity.class)); }));
        top.addView(Ui.button(this, "🌐", v -> preview()));
        top.addView(Ui.button(this, "⚡", v -> commands()));
        top.addView(Ui.button(this, "💾", v -> output()));
        screen.addView(top);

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
        String[] items = {
            text("Paste", "لصق"),
            text("Keyboard", "لوحة المفاتيح"),
            text("Save / copy output", "حفظ ونسخ المخرجات"),
            text("Files", "مدير الملفات"),
            text("Web / game preview", "معاينة المواقع والألعاب"),
            text("My commands", "أوامري"),
            text("New project", "مشروع جديد"),
            text("Close this session", "إغلاق هذه الجلسة"),
            "Git",
            text("Set up C / C++", "تجهيز C و C++"),
            text("PS3 / PS4 transfer (FTP)", "نقل الملفات إلى PS3 / PS4"),
            text("GitHub builds", "بناء GitHub"),
            text("Phone memory and storage", "الرام ومساحة الهاتف"),
            "Unity / UnityPy",
            text("Emulators (PS3 / PS4)", "المحاكيات (PS3 / PS4)"),
            text("Settings", "الإعدادات"),
            text("Exit", "إنهاء")
        };
        new AlertDialog.Builder(this).setItems(items, (dialog, which) -> {
            switch (which) {
                case 0: onPasteTextFromClipboard(session); break;
                case 1: showKeyboard(); break;
                case 2: output(); break;
                case 3: if (linux.isInstalled()) startActivity(new Intent(this, FilesActivity.class)); break;
                case 4: preview(); break;
                case 5: commands(); break;
                case 6: newProject(); break;
                case 7: closeSession(); break;
                case 8: gitMenu(); break;
                case 9: type("pkg install build-base cmake\n"); break;
                case 10: consoleMenu(); break;
                case 11: buildsMenu(); break;
                case 12: phoneStatus(); break;
                case 13: unityMenu(); break;
                case 14: emulatorsMenu(); break;
                case 15: settingsMenu(); break;
                case 16: KeepAliveService.stop(this); quit(); break;
                default: break;
            }
        }).show();
    }

    private void settingsMenu() {
        boolean check = settings.getBoolean("checkUpdates", true);
        boolean awake = settings.getBoolean("keepAwake", true);
        String[] items = {
            text("Language: العربية", "اللغة: English"),
            check ? text("Update check: on", "فحص التحديثات: مفعّل") : text("Update check: off", "فحص التحديثات: متوقف"),
            text("Check for updates", "التحقق من التحديثات"),
            text("Allow phone storage", "السماح بملفات الهاتف"),
            awake ? text("Stay awake with screen off: on", "العمل والشاشة مطفأة: مفعّل")
                  : text("Stay awake with screen off: off", "العمل والشاشة مطفأة: متوقف"),
            text("Allow background (battery)", "السماح بالعمل في الخلفية (البطارية)")
        };
        new AlertDialog.Builder(this).setItems(items, (dialog, which) -> {
            switch (which) {
                case 0:
                    settings.edit().putString("language", arabic() ? "en" : "ar").apply();
                    // Rebuild the screen in the new language; running sessions stay.
                    if (linux.isInstalled()) newSession();
                    recreate();
                    break;
                case 1: settings.edit().putBoolean("checkUpdates", !check).apply(); break;
                case 2: AppUpdater.checkNow(this); break;
                case 3: askStorage(); break;
                case 4:
                    settings.edit().putBoolean("keepAwake", !awake).apply();
                    if (session != null && session.isRunning()) KeepAliveService.start(this);
                    break;
                case 5: allowBackground(); break;
                default: break;
            }
        }).show();
    }

    private void askStorage() {
        requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE}, 1);
    }

    // ---- output: select, copy, save, share ----

    private void output() {
        if (session == null || session.getEmulator() == null) return;
        String all = session.getEmulator().getScreen().getTranscriptText();
        String[] items = {
            text("Select text", "تحديد النص"), text("Copy everything", "نسخ الكل"),
            text("Save as TXT", "حفظ TXT"), text("Save as HTML", "حفظ HTML"),
            text("Save as Markdown", "حفظ Markdown"), text("Share as file", "مشاركة كملف"),
            text("Save the last command's output", "حفظ مخرج آخر أمر")
        };
        new AlertDialog.Builder(this).setItems(items, (dialog, which) -> {
            switch (which) {
                case 0: select(all); break;
                case 1: onCopyTextToClipboard(session, all); break;
                case 2: export(all, "txt"); break;
                case 3: export(html(all), "html"); break;
                case 4: export("```\n" + all + "\n```\n", "md"); break;
                case 5:
                    File file = new File(linux.temp(), "terminal.txt");
                    if (write(file, all)) FileShare.send(this, file, false);
                    break;
                case 6: export(lastOutput(all), "txt"); break;
                default: break;
            }
        }).show();
    }

    /** From the last prompt that has a command to the end, without the empty prompt. */
    private static String lastOutput(String all) {
        String[] lines = all.split("\n");
        int end = lines.length;
        while (end > 0 && lines[end - 1].matches("\\s*|[~/]\\S* [$#]\\s*")) end--;
        int start = end - 1;
        while (start > 0 && !lines[start].matches("[~/]\\S* [$#] .+")) start--;
        StringBuilder out = new StringBuilder();
        for (int i = Math.max(start, 0); i < end; i++) out.append(lines[i]).append('\n');
        return out.toString();
    }

    private void select(String all) {
        TextView view = new TextView(this);
        view.setText(all);
        view.setTypeface(Typeface.MONOSPACE);
        view.setTextSize(12);
        view.setTextIsSelectable(true);
        view.setPadding(dp(12), dp(12), dp(12), dp(12));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(view);
        new AlertDialog.Builder(this).setView(scroll).setPositiveButton("OK", null).show();
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
    }

    private void export(String content, String type) {
        saveAs(content, "terminal-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date()) + "." + type);
    }

    /** Saves into Downloads/Termux2, never over an existing file. */
    private void saveAs(String content, String name) {
        if (checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            askStorage();
            Ui.toast(this, text("Allow storage, then save again", "اسمح بالملفات ثم احفظ مرة أخرى"));
            return;
        }
        File folder = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Termux2");
        folder.mkdirs();
        File file = new File(folder, name);
        for (int n = 2; file.exists(); n++) file = new File(folder, n + "-" + name);
        if (write(file, content)) Ui.toast(this, file.getPath());
    }

    private boolean write(File file, String content) {
        try (OutputStream out = new FileOutputStream(file)) {
            out.write(content.getBytes("UTF-8"));
            return true;
        } catch (IOException e) {
            Ui.toast(this, e.getMessage());
            return false;
        }
    }

    // ---- the selected part only: "More..." ----

    private String selected = "";

    @Override
    public void onCreateContextMenu(ContextMenu menu, View view, ContextMenu.ContextMenuInfo info) {
        String stored = terminal.getStoredSelectedText();
        terminal.unsetStoredSelectedText();
        if (stored == null || stored.isEmpty()) return;
        selected = stored;
        String[] items = {
            text("Save selection as TXT", "حفظ المحدد TXT"),
            text("Save selection as HTML", "حفظ المحدد HTML"),
            text("Save selection as Markdown", "حفظ المحدد Markdown"),
            text("Save with another name or type…", "حفظ باسم أو صيغة أخرى…"),
            text("Share selection as text", "مشاركة المحدد كنص"),
            text("Share selection as file", "مشاركة المحدد كملف"),
            text("Open selection in editor", "فتح المحدد في المحرر"),
            text("Put in command line", "وضعه في سطر الأوامر"),
            text("Add to my commands", "إضافته إلى أوامري"),
            text("Search the web", "بحث في الإنترنت")
        };
        for (int i = 0; i < items.length; i++) menu.add(0, i, i, items[i]);
    }

    @Override
    public boolean onContextItemSelected(MenuItem item) {
        String part = selected;
        switch (item.getItemId()) {
            case 0: export(part, "txt"); break;
            case 1: export(html(part), "html"); break;
            case 2: export("```\n" + part + "\n```\n", "md"); break;
            case 3:
                Ui.ask(this, text("File name, e.g. script.py", "اسم الملف، مثل script.py"), "note.txt",
                    name -> saveAs(part, name.replace('/', '_')));
                break;
            case 4:
                startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND)
                    .setType("text/plain").putExtra(Intent.EXTRA_TEXT, part), null));
                break;
            case 5: {
                File file = new File(linux.temp(), "selection.txt");
                if (write(file, part)) FileShare.send(this, file, false);
                break;
            }
            case 6: {
                File file = new File(linux.file("/root"), "selection.txt");
                if (write(file, part)) ViewerActivity.open(this, file);
                break;
            }
            // No newline: the user reviews it, then presses Enter.
            case 7: type(part.trim()); break;
            case 8: {
                String saved = settings.getString("commands", "");
                String line = part.trim().replace('\n', ' ');
                settings.edit().putString("commands", saved.isEmpty() ? line : saved + "\n" + line).apply();
                break;
            }
            case 9:
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW,
                        Uri.parse("https://www.google.com/search?q=" + Uri.encode(part.trim()))));
                } catch (Exception e) {
                    Ui.toast(this, e.getMessage());
                }
                break;
            default: return false;
        }
        return true;
    }

    private static String html(String content) {
        return "<!doctype html><meta charset=\"utf-8\"><pre dir=\"auto\">"
            + content.replace("&", "&amp;").replace("<", "&lt;") + "</pre>\n";
    }

    // ---- developer tools ----

    private void preview() {
        Ui.ask(this, text("Port or address", "المنفذ أو العنوان"), settings.getString("preview", "8000"), value -> {
            settings.edit().putString("preview", value).apply();
            String url = value.matches("\\d+") ? "http://127.0.0.1:" + value
                : value.contains("://") ? value : "http://" + value;
            WebActivity.open(this, url, null);
        });
    }

    private void commands() {
        String saved = settings.getString("commands",
            "git status\ngit add -A && git commit -m update && git push\npython3 -m http.server 8000\npkg upgrade");
        String[] list = saved.isEmpty() ? new String[0] : saved.split("\n");
        new AlertDialog.Builder(this)
            .setTitle(text("My commands", "أوامري"))
            .setItems(list, (d, which) -> type(list[which] + "\n"))
            .setPositiveButton(text("Add", "إضافة"), (d, w) -> Ui.ask(this, text("Command", "الأمر"), "",
                value -> settings.edit().putString("commands", saved.isEmpty() ? value : saved + "\n" + value).apply()))
            .setNeutralButton(text("Remove", "حذف"), (d, w) -> new AlertDialog.Builder(this)
                .setItems(list, (x, which) -> {
                    List<String> rest = new ArrayList<>(Arrays.asList(list));
                    rest.remove(which);
                    settings.edit().putString("commands", String.join("\n", rest)).apply();
                }).show())
            .show();
    }

    /** Git commands for the folder the terminal is in. */
    private void gitMenu() {
        String[] items = {
            text("What changed", "ما الذي تغير"), text("Show the edits", "عرض التعديلات"),
            text("Save and upload (commit + push)", "حفظ ورفع (commit + push)"),
            text("Download updates (pull)", "جلب التحديثات (pull)"), text("History", "السجل"),
            text("Clone a repository", "نسخ مستودع"), text("My name and email", "اسمي وبريدي")
        };
        new AlertDialog.Builder(this).setItems(items, (d, which) -> {
            switch (which) {
                case 0: type("git status\n"); break;
                case 1: type("git diff\n"); break;
                case 2: Ui.ask(this, text("What did you change?", "ماذا عدّلت؟"), "update",
                    message -> type("git -c core.autocrlf=input add -A && git commit -m " + Ui.quote(message) + " && git push\n")); break;
                case 3: type("git pull\n"); break;
                case 4: type("git log --oneline -15\n"); break;
                case 5: Ui.ask(this, text("Repository address", "رابط المستودع"), "https://github.com/",
                    url -> type("git clone " + Ui.quote(url) + "\n")); break;
                case 6: Ui.ask(this, text("Name", "الاسم"), "", name ->
                    Ui.ask(this, text("Email", "البريد"), "", mail ->
                        type("git config --global user.name " + Ui.quote(name)
                            + " && git config --global user.email " + Ui.quote(mail) + "\n"))); break;
                default: break;
            }
        }).show();
    }

    private void consoleMenu() {
        String[] items = {
            text("Console address and folder", "عنوان الجهاز والمجلد"),
            text("Show the folder", "عرض المجلد"), text("Fetch a file (log)", "سحب ملف (السجل)")
        };
        new AlertDialog.Builder(this).setItems(items, (d, which) -> {
            if (which == 0) Ui.ask(this, text("IP:port", "العنوان:المنفذ"), "192.168.1.10:2121", address ->
                Ui.ask(this, text("Folder on the console", "المجلد في الجهاز"), "/data",
                    folder -> type("console set " + Ui.quote(address) + " " + Ui.quote(folder) + "\n")));
            if (which == 1) type("console ls\n");
            if (which == 2) Ui.ask(this, text("File name", "اسم الملف"), "log.txt",
                name -> type("console get " + Ui.quote(name) + "\n"));
        }).show();
    }

    private void buildsMenu() {
        String[] items = {
            text("Set up (install and sign in)", "الإعداد (تثبيت وتسجيل دخول)"),
            text("Latest builds", "آخر عمليات البناء"), text("Why did it fail?", "لماذا فشل؟"),
            text("Download the latest release files", "تحميل ملفات آخر إصدار")
        };
        String[] commands = {
            "pkg install github-cli && gh auth login",
            "gh run list -L 5",
            "gh run view \"$(gh run list -s failure -L 1 --json databaseId -q '.[0].databaseId')\" --log-failed | tail -n 30",
            "gh release download --clobber"
        };
        new AlertDialog.Builder(this).setTitle(text("Run inside your project folder", "تعمل داخل مجلد مشروعك"))
            .setItems(items, (d, which) -> type(commands[which] + "\n")).show();
    }

    private void unityMenu() {
        String[] items = {text("Install UnityPy", "تثبيت UnityPy"), text("Inspect a Unity file", "فحص ملف Unity")};
        new AlertDialog.Builder(this).setItems(items, (d, which) -> {
            if (which == 0) type("unity-setup\n");
            else Ui.ask(this, text("File or folder", "الملف أو المجلد"), "/sdcard/Download/",
                path -> type("unity-info " + Ui.quote(path) + "\n"));
        }).show();
    }

    /** Separate apps: opened if installed, otherwise their official download page. */
    private void emulatorsMenu() {
        String[] items = {"PS4: Bachata S4", "PS3: RPCSX", "PS3: aPS3e"};
        String[] packages = {"com.bachatas4.android", null, null};
        String[] pages = {
            "https://github.com/JICA98/Bachata-S4/releases",
            "https://github.com/RPCSX/rpcsx-ui-android-build/releases",
            "https://play.google.com/store/search?q=aPS3e&c=apps"
        };
        new AlertDialog.Builder(this).setItems(items, (d, which) -> {
            Intent launch = packages[which] == null ? null
                : getPackageManager().getLaunchIntentForPackage(packages[which]);
            try {
                startActivity(launch != null ? launch : new Intent(Intent.ACTION_VIEW, Uri.parse(pages[which])));
            } catch (Exception e) {
                Ui.toast(this, String.valueOf(e.getMessage()));
            }
        }).show();
    }

    private void phoneStatus() {
        ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
        ((ActivityManager) getSystemService(Context.ACTIVITY_SERVICE)).getMemoryInfo(memory);
        StatFs disk = new StatFs(getFilesDir().getPath());
        boolean awake = settings.getBoolean("keepAwake", true);
        String report = text("Free memory: ", "الرام المتاحة: ") + gigabytes(memory.availMem) + " / " + gigabytes(memory.totalMem)
            + "\n" + text("Free storage: ", "المساحة المتاحة: ") + gigabytes(disk.getAvailableBytes()) + " / "
            + gigabytes(disk.getTotalBytes());
        new AlertDialog.Builder(this).setMessage(report).setPositiveButton("OK", null)
            .setNeutralButton(awake ? text("Wake lock: on", "إبقاء الاستيقاظ: مفعّل")
                : text("Wake lock: off", "إبقاء الاستيقاظ: متوقف"), (d, w) -> {
                settings.edit().putBoolean("keepAwake", !awake).apply();
                if (session != null && session.isRunning()) KeepAliveService.start(this);
            }).show();
    }

    private static String gigabytes(long bytes) {
        return String.format(Locale.US, "%.1f GB", bytes / 1073741824.0);
    }

    private void newProject() {
        String[] names = {text("Website", "موقع"), text("Game", "لعبة"), "Python", "C", "Node.js", "C++"};
        String[] kinds = {"web", "game", "python", "c", "node", "cpp"};
        new AlertDialog.Builder(this).setItems(names, (d, which) ->
            Ui.ask(this, text("Project name", "اسم المشروع"), "my-" + kinds[which],
                name -> type("cd ~ && newproject " + kinds[which] + " " + Ui.quote(name) + "\n"))).show();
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
        return Ui.arabic(this);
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
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            ctrl = true;
            showModifiers();
            return true;
        }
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

    @Override
    public void onEmulatorSet() {
        if (pendingInput != null && session != null) {
            session.write(pendingInput);
            pendingInput = null;
        }
    }

    // ---- TerminalSessionClient ----

    @Override public void onTextChanged(TerminalSession changed) { if (changed == session) terminal.onScreenUpdated(); }
    @Override public void onTitleChanged(TerminalSession changed) {}
    @Override
    public void onSessionFinished(TerminalSession finished) {
        if (finished == session) terminal.onScreenUpdated();
        for (TerminalSession each : sessions) if (each.isRunning()) return;
        if (sessions.contains(finished)) KeepAliveService.stop(this);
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
