package io.github.termuxtwo;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Environment;
import android.system.Os;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Browse the Linux system and the phone's files. */
public class FilesActivity extends Activity {

    private Linux linux;
    private File folder;
    private TextView title;
    private ListView list;
    private TextView emulator;
    private final List<File> files = new ArrayList<>();
    private Set<String> changed = new HashSet<>();

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Ui.localized(base));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        linux = new Linux(this);
        LinearLayout screen = Ui.column(this);
        LinearLayout bar = new LinearLayout(this);
        bar.addView(Ui.button(this, "⬆", v -> up()));
        bar.addView(Ui.button(this, "🏠", v -> show(linux.file("/root"))));
        bar.addView(Ui.button(this, "📱", v -> show(Environment.getExternalStorageDirectory())));
        bar.addView(Ui.button(this, Ui.t(this, "+ File", "+ ملف"), v -> create(false)));
        bar.addView(Ui.button(this, Ui.t(this, "+ Folder", "+ مجلد"), v -> create(true)));
        // Shown only inside a homebrew folder (one that holds eboot.bin).
        emulator = Ui.button(this, "▶ PS4", v -> testInEmulator(folder));
        bar.addView(emulator);
        screen.addView(bar);
        title = new TextView(this);
        title.setTextColor(0xFF9AD1FF);
        title.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), Ui.dp(this, 6));
        screen.addView(title);
        list = new ListView(this);
        list.setOnItemClickListener((p, v, i, id) -> {
            File file = linux.follow(files.get(i));
            if (file.isDirectory()) show(file);
            else ViewerActivity.open(this, file);
        });
        list.setOnItemLongClickListener((p, v, i, id) -> { actions(files.get(i)); return true; });
        screen.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(screen);
        show(linux.file("/root"));
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (folder != null) show(folder);
    }

    @Override
    public void onBackPressed() {
        if (folder.equals(linux.file("/root")) || folder.equals(Environment.getExternalStorageDirectory())) finish();
        else up();
    }

    private void up() {
        File parent = folder.getParentFile();
        if (folder.equals(linux.file("/")) || folder.equals(Environment.getExternalStorageDirectory()) || parent == null)
            return;
        show(parent);
    }

    private void show(File next) {
        folder = next;
        title.setText(linux.name(next));
        emulator.setVisibility(new File(next, "eboot.bin").isFile()
            ? android.view.View.VISIBLE : android.view.View.GONE);
        File[] found = next.listFiles();
        files.clear();
        if (found != null) files.addAll(Arrays.asList(found));
        files.sort((a, b) -> {
            boolean x = linux.follow(a).isDirectory(), y = linux.follow(b).isDirectory();
            return x != y ? (x ? -1 : 1) : a.getName().compareToIgnoreCase(b.getName());
        });
        List<String> names = new ArrayList<>();
        for (File file : files) {
            File target = linux.follow(file);
            names.add(target.isDirectory() ? "📁 " + file.getName()
                : "📄 " + file.getName() + "   " + size(target.length()));
        }
        list.setAdapter(new ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, names) {
            @Override
            public android.view.View getView(int position, android.view.View reuse, ViewGroup parent) {
                TextView view = (TextView) super.getView(position, reuse, parent);
                // Green: edited since the last git commit.
                view.setTextColor(changed.contains(linux.name(files.get(position))) ? 0xFF5CE65C : Color.WHITE);
                return view;
            }
        });
        markChanges(next);
        if (found == null) Ui.toast(this, Ui.t(this, "Cannot read this folder. Allow storage from the menu.",
            "لا يمكن قراءة المجلد. اسمح بملفات الهاتف من القائمة."));
    }

    private void markChanges(File shown) {
        new Thread(() -> {
            Set<String> found = linux.changed(linux.name(shown));
            runOnUiThread(() -> {
                if (!shown.equals(folder)) return;
                changed = found;
                ((ArrayAdapter<?>) list.getAdapter()).notifyDataSetChanged();
            });
        }).start();
    }

    private static final String EMULATOR = "com.bachatas4.android";

    /** The emulator cannot read this app's private files, so the game is copied to shared storage. */
    private void testInEmulator(File game) {
        if (checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE,
                Manifest.permission.WRITE_EXTERNAL_STORAGE}, 1);
            Ui.toast(this, Ui.t(this, "Allow storage, then press again", "اسمح بالملفات ثم اضغط مرة أخرى"));
            return;
        }
        Ui.toast(this, Ui.t(this, "Preparing the game…", "جارٍ تجهيز اللعبة…"));
        new Thread(() -> {
            try {
                File shared = Environment.getExternalStorageDirectory().getCanonicalFile();
                File source = game.getCanonicalFile();
                File target = source;
                // Already on shared storage: nothing to copy.
                if (!source.getPath().startsWith(shared.getPath() + "/")) {
                    target = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                        "Termux2/PS4/" + source.getName());
                    copy(source, target, 0);
                }
                String ready = target.getPath();
                runOnUiThread(() -> openEmulator(ready));
            } catch (Exception e) {
                runOnUiThread(() -> Ui.toast(this, String.valueOf(e.getMessage())));
            }
        }).start();
    }

    private void copy(File source, File target, int depth) throws java.io.IOException {
        File real = linux.follow(source);
        if (real.isDirectory()) {
            if (depth > 16) return;
            if (!target.isDirectory() && !target.mkdirs()) throw new java.io.IOException("cannot create " + target);
            File[] children = real.listFiles();
            if (children != null)
                for (File child : children) copy(child, new File(target, child.getName()), depth + 1);
            return;
        }
        try (java.io.InputStream in = new java.io.FileInputStream(real);
             FileOutputStream out = new FileOutputStream(target)) {
            byte[] buffer = new byte[65536];
            int n;
            while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
        }
    }

    private void openEmulator(String path) {
        if (isFinishing() || isDestroyed()) return;
        Intent launch = getPackageManager().getLaunchIntentForPackage(EMULATOR);
        AlertDialog.Builder dialog = new AlertDialog.Builder(this)
            .setMessage(Ui.t(this, "In the emulator, add this folder:\n\n", "في المحاكي أضف هذا المجلد:\n\n") + path)
            .setNegativeButton(Ui.t(this, "Close", "إغلاق"), null);
        dialog.setPositiveButton(launch != null ? Ui.t(this, "Open emulator", "فتح المحاكي")
            : Ui.t(this, "Download emulator", "تحميل المحاكي"), (d, w) -> {
            try {
                startActivity(launch != null ? launch : new Intent(Intent.ACTION_VIEW,
                    android.net.Uri.parse("https://github.com/JICA98/Bachata-S4/releases")));
            } catch (Exception e) {
                Ui.toast(this, String.valueOf(e.getMessage()));
            }
        });
        dialog.show();
    }

    private static String size(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1048576) return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        return String.format(Locale.US, "%.1f MB", bytes / 1048576.0);
    }

    private void create(boolean directory) {
        Ui.ask(this, Ui.t(this, "Name", "الاسم"), "", name -> {
            File file = new File(folder, name);
            try {
                if (directory) {
                    if (!file.mkdirs()) Ui.toast(this, "✗");
                } else if (!file.createNewFile()) {
                    Ui.toast(this, Ui.t(this, "Already exists", "موجود بالفعل"));
                }
            } catch (Exception e) {
                Ui.toast(this, e.getMessage());
            }
            show(folder);
        });
    }

    private void actions(File file) {
        String[] items = {
            Ui.t(this, "Share", "مشاركة"), Ui.t(this, "Open with another app", "فتح بتطبيق آخر"),
            Ui.t(this, "Copy path", "نسخ المسار"), Ui.t(this, "Rename", "إعادة تسمية"),
            Ui.t(this, "Copy to Downloads", "نسخ إلى التنزيلات"), Ui.t(this, "Delete", "حذف"),
            Ui.t(this, "Put path in terminal", "وضع المسار في الطرفية"),
            Ui.t(this, "Send to console (FTP)", "إرسال إلى الجهاز (FTP)"),
            Ui.t(this, "Convert to Linux lines (LF)", "تحويل الأسطر إلى LF")
        };
        File target = linux.follow(file);
        new AlertDialog.Builder(this).setTitle(file.getName()).setItems(items, (d, which) -> {
            if (which == 0 && target.isFile()) FileShare.send(this, target, false);
            if (which == 1 && target.isFile()) FileShare.send(this, target, true);
            if (which == 2) ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE))
                .setPrimaryClip(ClipData.newPlainText("path", linux.name(file)));
            if (which == 3) Ui.ask(this, items[3], file.getName(), name -> {
                if (!file.renameTo(new File(folder, name))) Ui.toast(this, "✗");
                show(folder);
            });
            if (which == 4 && target.isFile()) download(target);
            if (which == 5) new AlertDialog.Builder(this)
                .setMessage(Ui.t(this, "Delete ", "حذف ") + file.getName() + "?")
                .setNegativeButton(Ui.t(this, "Cancel", "إلغاء"), null)
                .setPositiveButton(items[5], (x, y) -> { delete(file); show(folder); }).show();
            if (which == 6) toTerminal(Ui.quote(linux.name(file)) + " ");
            if (which == 8) toTerminal("lf " + Ui.quote(linux.name(file)) + "\n");
            if (which == 7 && target.isFile()) toTerminal("console put " + Ui.quote(linux.name(file)) + "\n");
        }).show();
    }

    private void toTerminal(String input) {
        MainActivity.type(input);
        startActivity(new Intent(this, MainActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        finish();
    }

    private void download(File source) {
        File target = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), source.getName());
        try (java.io.InputStream in = new java.io.FileInputStream(source)) {
            if (target.exists()) throw new java.io.IOException(Ui.t(this, "Already exists", "موجود بالفعل"));
            try (FileOutputStream out = new FileOutputStream(target)) {
                byte[] buffer = new byte[65536];
                int n;
                while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
            }
            Ui.toast(this, target.getPath());
        } catch (Exception e) {
            Ui.toast(this, e.getMessage());
        }
    }

    /** Links are removed themselves, never followed. */
    private void delete(File file) {
        boolean link;
        try {
            link = android.system.OsConstants.S_ISLNK(Os.lstat(file.getPath()).st_mode);
        } catch (Exception e) {
            return;
        }
        if (!link && file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) for (File child : children) delete(child);
        }
        if (!file.delete()) Ui.toast(this, "✗ " + file.getName());
    }
}
