package io.github.termuxtwo;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.system.Os;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.io.OutputStream;

/** The Linux system inside the app: unpacking it, and the command that enters it with proot. */
final class Linux {

    private final Context context;
    private final File root;
    private final File tools;

    Linux(Context context) {
        this.context = context.getApplicationContext();
        root = new File(context.getFilesDir(), "rootfs");
        tools = new File(context.getFilesDir(), "proot");
    }

    boolean isInstalled() {
        return new File(root, "etc/profile").exists();
    }

    /** Copies proot (every start, so app updates reach it) and unpacks the system once. */
    void prepare() throws Exception {
        synchronized (Linux.class) {
            unpack();
        }
    }

    private void unpack() throws Exception {
        if (!tools.isDirectory() && !tools.mkdirs()) throw new IOException("cannot create " + tools);
        String[] names = context.getAssets().list("proot");
        if (names == null || names.length == 0) throw new IOException("proot is missing from the app");
        for (String name : names) {
            File target = new File(tools, name);
            copyAsset("proot/" + name, target);
            Os.chmod(target.getPath(), 0700);
        }

        if (!isInstalled()) {
            File archive = new File(context.getCacheDir(), "rootfs.tar.gz");
            File temp = new File(context.getFilesDir(), "rootfs.new");
            copyAsset("rootfs.bin", archive);
            run("/system/bin/rm", "-rf", temp.getPath(), root.getPath());
            if (!temp.mkdirs()) throw new IOException("cannot create " + temp);
            run("/system/bin/tar", "-xzf", archive.getPath(), "-C", temp.getPath());
            if (!temp.renameTo(root)) throw new IOException("cannot move the system into place");
            archive.delete();
        }

        // The app's own commands, refreshed so that updates reach existing installs.
        File bin = new File(root, "usr/local/bin");
        if (!bin.isDirectory() && !bin.mkdirs()) throw new IOException("cannot create " + bin);
        String[] commands = context.getAssets().list("bin");
        if (commands != null) {
            for (String name : commands) {
                File target = new File(bin, name);
                copyAsset("bin/" + name, target);
                Os.chmod(target.getPath(), 0755);
            }
        }

        File resolv = new File(root, "etc/resolv.conf");
        resolv.delete();
        try (OutputStream out = new FileOutputStream(resolv)) {
            out.write(nameservers().getBytes("UTF-8"));
        }
    }

    /** The phone's own DNS servers first, then public ones. */
    private String nameservers() {
        StringBuilder out = new StringBuilder();
        try {
            ConnectivityManager manager = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            LinkProperties link = manager.getLinkProperties(manager.getActiveNetwork());
            for (InetAddress server : link.getDnsServers()) {
                String address = server.getHostAddress();
                if (!address.contains("%") && out.length() < 40) out.append("nameserver ").append(address).append('\n');
            }
        } catch (Exception ignored) {
        }
        return out + "nameserver 1.1.1.1\nnameserver 8.8.8.8\n";
    }

    /** A path inside Linux as a real file. */
    File file(String path) {
        if (path.equals("/sdcard") || path.startsWith("/sdcard/") || path.startsWith("/storage/")) return new File(path);
        return path.equals("/") ? root : new File(root, path);
    }

    /** A real file as a path inside Linux. */
    String name(File file) {
        String path = file.getAbsolutePath();
        if (path.equals(root.getPath())) return "/";
        return path.startsWith(root.getPath() + "/") ? path.substring(root.getPath().length()) : path;
    }

    /** Follows links the way Linux sees them (an absolute target starts at the Linux root). */
    File follow(File file) {
        for (int depth = 0; depth < 8; depth++) {
            try {
                String target = Os.readlink(file.getPath());
                file = target.startsWith("/")
                    ? (target.startsWith(root.getPath()) ? new File(target) : file(target))
                    : new File(file.getParentFile(), target);
            } catch (Exception notALink) {
                return file;
            }
        }
        return file;
    }

    File temp() {
        return new File(root, "tmp");
    }

    String program() {
        return new File(tools, "proot").getPath();
    }

    String[] arguments(boolean arabic, boolean checkUpdates) {
        return new String[]{
            "proot", "--kill-on-exit", "--link2symlink", "-0",
            "-r", root.getPath(),
            "-b", "/dev", "-b", "/proc", "-b", "/sys", "-b", "/sdcard",
            "-w", "/root",
            "/usr/bin/env", "-i",
            "HOME=/root", "TERM=xterm-256color", "LANG=C.UTF-8",
            "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin",
            "TERMUX_LANG=" + (arabic ? "ar" : "en"),
            "TERMUX_UPDATE_CHECK=" + (checkUpdates ? "1" : "0"),
            "/bin/sh", "-l"
        };
    }

    /** Runs a command inside Linux and returns what it printed, or null if it failed. */
    String capture(String... command) {
        try {
            String[] shell = arguments(false, false);
            List<String> full = new ArrayList<>();
            full.add(program());
            // Same proot setup as a session, without its trailing "/bin/sh -l".
            for (int i = 1; i < shell.length - 2; i++) full.add(shell[i]);
            full.addAll(Arrays.asList(command));
            ProcessBuilder builder = new ProcessBuilder(full);
            for (String pair : environment()) {
                int at = pair.indexOf('=');
                builder.environment().put(pair.substring(0, at), pair.substring(at + 1));
            }
            builder.redirectError(new File("/dev/null"));
            Process process = builder.start();
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            try (InputStream in = process.getInputStream()) {
                byte[] buffer = new byte[8192];
                int n;
                while ((n = in.read(buffer)) != -1) {
                    if (output.size() < 600000) output.write(buffer, 0, n);
                }
            }
            return process.waitFor() == 0 ? output.toString("UTF-8") : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** Files and folders (as Linux paths) that git reports as changed around this folder. */
    Set<String> changed(String folder) {
        Set<String> result = new HashSet<>();
        String top = capture("git", "-c", "safe.directory=*", "-C", folder, "rev-parse", "--show-toplevel");
        if (top == null) return result;
        top = top.trim();
        String status = capture("git", "-c", "safe.directory=*", "-C", top, "status", "--porcelain", "-z",
            "--untracked-files=all");
        if (status == null) return result;
        String[] entries = status.split("\0");
        for (int i = 0; i < entries.length; i++) {
            if (entries[i].length() < 4) continue;
            String path = top + "/" + entries[i].substring(3);
            if (entries[i].charAt(0) == 'R') i++; // the old name follows; skip it
            while (path.length() > top.length()) {
                result.add(path);
                path = path.substring(0, path.lastIndexOf('/'));
            }
        }
        return result;
    }

    String[] environment() {
        return new String[]{
            "LD_LIBRARY_PATH=" + tools.getPath(),
            "PROOT_LOADER=" + new File(tools, "loader").getPath(),
            "PROOT_TMP_DIR=" + context.getCacheDir().getPath(),
            "TERM=xterm-256color"
        };
    }

    String directory() {
        return context.getFilesDir().getPath();
    }

    private void copyAsset(String asset, File target) throws IOException {
        target.delete();
        try (InputStream in = context.getAssets().open(asset);
             OutputStream out = new FileOutputStream(target)) {
            byte[] buffer = new byte[65536];
            int n;
            while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
        }
    }

    private static void run(String... command) throws Exception {
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (InputStream in = process.getInputStream()) {
            byte[] buffer = new byte[4096];
            int n;
            while ((n = in.read(buffer)) != -1) {
                if (output.size() < 2000) output.write(buffer, 0, n);
            }
        }
        if (process.waitFor() != 0)
            throw new IOException(command[0] + " failed: " + output.toString("UTF-8"));
    }
}
