package io.github.termuxtwo;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.Typeface;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;
import android.graphics.pdf.PdfRenderer;
import android.os.Build;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.text.Editable;
import android.text.InputType;
import android.text.Spannable;
import android.text.TextWatcher;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.MediaController;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.VideoView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Opens a file inside the app: picture, video, sound, PDF, archive, code or raw bytes. */
public class ViewerActivity extends Activity {

    private static final int TEXT_LIMIT = 512 * 1024;
    private static final Pattern WORDS = Pattern.compile(
        "\\b(if|else|elif|fi|for|while|do|done|return|function|def|class|import|from|const|let|var|int|char|void|float|double|public|private|static|new|try|catch|except|finally|then|case|esac|switch|break|continue|struct|fn|func|package|echo|export|local|async|await|true|false|null|None|True|False)\\b");
    private static final Pattern STRINGS = Pattern.compile("\"(\\\\.|[^\"\\\\\n])*\"|'(\\\\.|[^'\\\\\n])*'");
    private static final Pattern COMMENTS = Pattern.compile("(?m)(^|\\s)(//|#(?!include|define)).*$|/\\*[\\s\\S]*?\\*/|<!--[\\s\\S]*?-->");

    private File file;
    private EditText editor;
    private boolean changed;
    private String baseline = "";
    private PdfRenderer pdf;

    static void open(Context context, File file) {
        context.startActivity(new Intent(context, ViewerActivity.class)
            .putExtra("path", file.getAbsolutePath()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Ui.localized(base));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        file = new File(getIntent().getStringExtra("path"));
        String name = file.getName().toLowerCase(Locale.ROOT);
        String type = name.substring(name.lastIndexOf('.') + 1);
        try {
            if (!file.isFile()) throw new IOException(Ui.t(this, "File not found", "الملف غير موجود"));
            if (type.matches("png|jpg|jpeg|gif|webp|bmp|heic")) image();
            else if (type.matches("mp4|mkv|webm|3gp|mov|mp3|m4a|ogg|wav|flac|aac")) media();
            else if (type.equals("pdf")) pdf();
            else if (type.matches("pkg|sfo")) ps4();
            else if (type.matches("zip|apk|jar|aar|docx|xlsx|epub")) archive();
            else if (type.matches("html|htm|svg")) {
                if (getIntent().getBooleanExtra("source", false)) text();
                else {
                    WebActivity.open(this, "file://" + file.getAbsolutePath(), file.getAbsolutePath());
                    finish();
                }
            } else text();
        } catch (Throwable e) {
            screen(plain(String.valueOf(e.getMessage())));
        }
    }

    private LinearLayout screen(View content, View... buttons) {
        LinearLayout screen = Ui.column(this);
        LinearLayout bar = new LinearLayout(this);
        TextView title = Ui.button(this, file.getName(), null);
        title.setSingleLine(true);
        title.setGravity(Gravity.START);
        bar.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        for (View button : buttons) bar.addView(button);
        bar.addView(Ui.button(this, "⤴", v -> FileShare.send(this, file, false)));
        bar.addView(Ui.button(this, "⧉", v -> FileShare.send(this, file, true)));
        screen.addView(bar);
        screen.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(screen);
        return screen;
    }

    private View plain(String value) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextColor(Color.WHITE);
        view.setTypeface(Typeface.MONOSPACE);
        view.setTextSize(12);
        view.setTextIsSelectable(true);
        view.setPadding(24, 24, 24, 24);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(view);
        return scroll;
    }

    private void image() throws IOException {
        ImageView view = new ImageView(this);
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getPath(), options);
        int sample = 1;
        while (Math.max(options.outWidth, options.outHeight) / sample > 4096) sample *= 2;
        if (Build.VERSION.SDK_INT >= 28) {
            final int shrink = sample;
            Drawable drawable = ImageDecoder.decodeDrawable(ImageDecoder.createSource(file),
                (decoder, info, source) -> decoder.setTargetSampleSize(shrink));
            view.setImageDrawable(drawable);
            if (drawable instanceof Animatable) ((Animatable) drawable).start();
        } else {
            options.inJustDecodeBounds = false;
            options.inSampleSize = sample;
            Bitmap bitmap = BitmapFactory.decodeFile(file.getPath(), options);
            view.setImageBitmap(bitmap);
        }
        // Pinch to zoom, drag to move.
        ScaleGestureDetector zoom = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector detector) {
                float scale = Math.max(0.5f, Math.min(10f, view.getScaleX() * detector.getScaleFactor()));
                view.setScaleX(scale);
                view.setScaleY(scale);
                return true;
            }
        });
        final float[] last = new float[2];
        FrameLayout frame = new FrameLayout(this);
        frame.addView(view);
        frame.setOnTouchListener((v, event) -> {
            zoom.onTouchEvent(event);
            if (event.getPointerCount() == 1 && event.getActionMasked() == MotionEvent.ACTION_MOVE && !zoom.isInProgress()) {
                view.setTranslationX(view.getTranslationX() + event.getX() - last[0]);
                view.setTranslationY(view.getTranslationY() + event.getY() - last[1]);
            }
            last[0] = event.getX();
            last[1] = event.getY();
            return true;
        });
        screen(frame, Ui.button(this, Ui.t(this, "Convert", "تحويل"), x -> convert()));
    }

    /** Pictures in the sizes console homebrew expects, or as raw RGBA pixels. */
    private void convert() {
        String[] items = {
            "PS3 ICON0.PNG (320×176)", "PS4 icon0.png (512×512)", "PS4 pic1.png (1920×1080)", "Raw RGBA"
        };
        int[][] sizes = {{320, 176}, {512, 512}, {1920, 1080}};
        String[] names = {"ICON0.PNG", "icon0.png", "pic1.png"};
        new android.app.AlertDialog.Builder(this).setItems(items, (d, which) -> {
            try {
                Bitmap source = BitmapFactory.decodeFile(file.getPath());
                if (source == null) throw new IOException(Ui.t(this, "Cannot read this picture", "تعذر قراءة الصورة"));
                Bitmap result = which < 3
                    ? Bitmap.createScaledBitmap(source, sizes[which][0], sizes[which][1], true) : source;
                String name = which < 3 ? names[which]
                    : file.getName() + "." + result.getWidth() + "x" + result.getHeight() + ".rgba";
                File target = new File(file.getParentFile(), name);
                for (int n = 2; target.exists(); n++) target = new File(file.getParentFile(), n + "-" + name);
                try (FileOutputStream out = new FileOutputStream(target)) {
                    if (which < 3) result.compress(Bitmap.CompressFormat.PNG, 100, out);
                    else {
                        // Rows of R,G,B,A bytes.
                        int[] row = new int[result.getWidth()];
                        byte[] bytes = new byte[row.length * 4];
                        for (int y = 0; y < result.getHeight(); y++) {
                            result.getPixels(row, 0, row.length, 0, y, row.length, 1);
                            for (int x = 0; x < row.length; x++) {
                                bytes[4 * x] = (byte) (row[x] >> 16);
                                bytes[4 * x + 1] = (byte) (row[x] >> 8);
                                bytes[4 * x + 2] = (byte) row[x];
                                bytes[4 * x + 3] = (byte) (row[x] >>> 24);
                            }
                            out.write(bytes);
                        }
                    }
                }
                Ui.toast(this, target.getName());
            } catch (IOException | OutOfMemoryError e) {
                Ui.toast(this, String.valueOf(e.getMessage()));
            }
        }).show();
    }

    private void media() {
        VideoView video = new VideoView(this);
        MediaController controls = new MediaController(this);
        FrameLayout frame = new FrameLayout(this);
        frame.addView(video, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
        screen(frame);
        controls.setAnchorView(video);
        video.setMediaController(controls);
        video.setVideoPath(file.getPath());
        video.setOnPreparedListener(player -> { video.start(); controls.show(); });
    }

    private void pdf() throws IOException {
        pdf = new PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY));
        ImageView page = new ImageView(this);
        page.setAdjustViewBounds(true);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(page);
        final int[] index = {0};
        TextView number = Ui.button(this, "", null);
        Runnable draw = () -> {
            PdfRenderer.Page current = pdf.openPage(index[0]);
            int width = getResources().getDisplayMetrics().widthPixels;
            Bitmap bitmap = Bitmap.createBitmap(width, Math.max(1, width * current.getHeight() / current.getWidth()),
                Bitmap.Config.ARGB_8888);
            bitmap.eraseColor(Color.WHITE);
            current.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
            current.close();
            page.setImageBitmap(bitmap);
            scroll.scrollTo(0, 0);
            number.setText((index[0] + 1) + "/" + pdf.getPageCount());
        };
        screen(scroll,
            Ui.button(this, "‹", v -> { if (index[0] > 0) { index[0]--; draw.run(); } }),
            number,
            Ui.button(this, "›", v -> { if (index[0] + 1 < pdf.getPageCount()) { index[0]++; draw.run(); } }));
        draw.run();
    }

    private void ps4() throws IOException {
        Ps4 info = Ps4.read(file);
        LinearLayout content = Ui.column(this);
        if (info.icon != null) {
            ImageView icon = new ImageView(this);
            icon.setImageBitmap(BitmapFactory.decodeByteArray(info.icon, 0, info.icon.length));
            icon.setAdjustViewBounds(true);
            content.addView(icon, new LinearLayout.LayoutParams(Ui.dp(this, 200), Ui.dp(this, 200)));
        }
        content.addView(plain(info.text.isEmpty()
            ? Ui.t(this, "No readable information", "لا توجد معلومات مقروءة") : info.text));
        screen(content);
    }

    private void archive() throws IOException {
        StringBuilder names = new StringBuilder();
        try (ZipFile zip = new ZipFile(file)) {
            int count = 0;
            for (ZipEntry entry : Collections.list(zip.entries())) {
                if (++count > 3000) { names.append("…\n"); break; }
                names.append(entry.getName()).append("   ").append(Math.max(0, entry.getSize())).append('\n');
            }
        }
        screen(plain(names.toString()));
    }

    private void text() throws IOException {
        byte[] data = read(TEXT_LIMIT + 1);
        boolean binary = false;
        for (int i = 0; i < Math.min(data.length, 4096); i++) if (data[i] == 0) binary = true;
        if (binary || data.length > TEXT_LIMIT) {
            screen(plain(hex(data)));
            return;
        }
        editor = new EditText(this);
        editor.setTextColor(Color.WHITE);
        editor.setBackgroundColor(Color.BLACK);
        editor.setTypeface(Typeface.MONOSPACE);
        editor.setTextSize(13);
        editor.setGravity(Gravity.TOP | Gravity.START);
        editor.setTextDirection(View.TEXT_DIRECTION_LTR);
        editor.setHorizontallyScrolling(false);
        editor.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
            | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        baseline = new String(data, StandardCharsets.UTF_8);
        editor.setText(baseline);
        compareWithGit();
        highlight(editor.getText());
        Runnable recolor = () -> highlight(editor.getText());
        editor.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                changed = true;
                editor.removeCallbacks(recolor);
                editor.postDelayed(recolor, 600);
            }
        });
        screen(editor,
            Ui.button(this, "🔍", v -> Ui.ask(this, Ui.t(this, "Find", "بحث"), "", this::find)),
            Ui.button(this, "💾", v -> save()),
            Ui.button(this, "▶", v -> run()));
    }

    private void find(String what) {
        String all = editor.getText().toString();
        int at = all.indexOf(what, editor.getSelectionEnd());
        if (at < 0) at = all.indexOf(what);
        if (at < 0) Ui.toast(this, Ui.t(this, "Not found", "غير موجود"));
        else {
            editor.requestFocus();
            editor.setSelection(at, at + what.length());
        }
    }

    private boolean save() {
        String content = editor.getText().toString();
        // Linux line endings, except for Windows scripts.
        if (!file.getName().toLowerCase(Locale.ROOT).matches(".*\\.(bat|cmd)"))
            content = content.replace("\r\n", "\n");
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(content.getBytes(StandardCharsets.UTF_8));
            changed = false;
            Ui.toast(this, Ui.t(this, "Saved", "تم الحفظ"));
            return true;
        } catch (IOException e) {
            Ui.toast(this, e.getMessage());
            return false;
        }
    }

    /** Saves, then runs the file in the terminal according to its type. */
    private void run() {
        if (!save()) return;
        String path = new Linux(this).name(file);
        String name = file.getName().toLowerCase(Locale.ROOT);
        String type = name.substring(name.lastIndexOf('.') + 1);
        String quoted = Ui.quote(path);
        String command;
        switch (type) {
            case "py": command = "python3 " + quoted; break;
            case "js": command = "node " + quoted; break;
            case "c": command = "gcc " + quoted + " -o /tmp/a.out && /tmp/a.out"; break;
            case "cpp": case "cc": command = "g++ " + quoted + " -o /tmp/a.out && /tmp/a.out"; break;
            case "go": command = "go run " + quoted; break;
            case "rs": command = "rustc " + quoted + " -o /tmp/a.out && /tmp/a.out"; break;
            case "lua": command = "lua5.4 " + quoted; break;
            case "php": command = "php " + quoted; break;
            case "rb": command = "ruby " + quoted; break;
            case "html": case "htm": case "svg":
                WebActivity.open(this, "file://" + file.getAbsolutePath(), file.getAbsolutePath());
                return;
            default: command = "sh " + quoted;
        }
        MainActivity.type(command + "\n");
        startActivity(new Intent(this, MainActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
    }

    private void highlight(Editable text) {
        if (text.length() > 40000) return;
        for (ForegroundColorSpan span : text.getSpans(0, text.length(), ForegroundColorSpan.class))
            text.removeSpan(span);
        color(text, WORDS, 0xFFFFB86C);
        color(text, STRINGS, 0xFF8BE98B);
        color(text, COMMENTS, 0xFF8A8A8A);
        markNewLines(text);
    }

    /** In a git project, compare with the last commit; otherwise with the file as opened. */
    private void compareWithGit() {
        Linux linux = new Linux(this);
        String path = linux.name(file);
        int slash = path.lastIndexOf('/');
        new Thread(() -> {
            String committed = linux.capture("git", "-c", "safe.directory=*", "-C",
                slash > 0 ? path.substring(0, slash) : "/", "show", "HEAD:./" + path.substring(slash + 1));
            if (committed == null) return;
            runOnUiThread(() -> {
                baseline = committed;
                highlight(editor.getText());
            });
        }).start();
    }

    /** New or edited lines get a green background. */
    private void markNewLines(Editable text) {
        for (BackgroundColorSpan span : text.getSpans(0, text.length(), BackgroundColorSpan.class))
            text.removeSpan(span);
        Map<String, Integer> old = new HashMap<>();
        for (String line : baseline.split("\n", -1)) old.merge(line, 1, Integer::sum);
        int start = 0;
        for (String line : text.toString().split("\n", -1)) {
            Integer left = old.get(line);
            if (left != null && left > 0) old.put(line, left - 1);
            else if (!line.isEmpty())
                text.setSpan(new BackgroundColorSpan(0xFF17522A), start, start + line.length(),
                    Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            start += line.length() + 1;
        }
    }

    private static void color(Editable text, Pattern pattern, int color) {
        Matcher match = pattern.matcher(text);
        while (match.find())
            text.setSpan(new ForegroundColorSpan(color), match.start(), match.end(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private byte[] read(int limit) throws IOException {
        try (InputStream in = new FileInputStream(file)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int n;
            while (out.size() < limit && (n = in.read(buffer, 0, Math.min(buffer.length, limit - out.size()))) > 0)
                out.write(buffer, 0, n);
            return out.toByteArray();
        }
    }

    private static String hex(byte[] data) {
        StringBuilder out = new StringBuilder();
        for (int row = 0; row < Math.min(data.length, 8192); row += 8) {
            out.append(String.format(Locale.US, "%06x ", row));
            StringBuilder chars = new StringBuilder();
            for (int i = row; i < row + 8; i++) {
                if (i < data.length) {
                    out.append(String.format(Locale.US, " %02x", data[i] & 0xff));
                    chars.append(data[i] >= 32 && data[i] < 127 ? (char) data[i] : '.');
                } else out.append("   ");
            }
            out.append("  ").append(chars).append('\n');
        }
        return out.toString();
    }

    @Override
    public void onBackPressed() {
        if (!changed) { super.onBackPressed(); return; }
        new android.app.AlertDialog.Builder(this)
            .setMessage(Ui.t(this, "Save changes?", "حفظ التغييرات؟"))
            .setPositiveButton(Ui.t(this, "Save", "حفظ"), (d, w) -> { if (save()) finish(); })
            .setNegativeButton(Ui.t(this, "Discard", "تجاهل"), (d, w) -> finish())
            .show();
    }

    @Override
    protected void onDestroy() {
        if (pdf != null) pdf.close();
        super.onDestroy();
    }
}
