package io.github.termuxtwo;

import android.content.Context;
import android.system.Os;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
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

        File resolv = new File(root, "etc/resolv.conf");
        resolv.delete();
        try (OutputStream out = new FileOutputStream(resolv)) {
            out.write("nameserver 1.1.1.1\nnameserver 8.8.8.8\n".getBytes("UTF-8"));
        }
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
