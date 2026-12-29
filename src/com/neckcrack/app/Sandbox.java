package com.neckcrack.app;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public class Sandbox {
    public static final String ROOTFS_URL =
            "https://github.com/termux/proot-distro/releases/download/v4.0.2/debian-aarch64-pd-v4.0.2.tar.xz";
    public static final String ROOTFS_NAME = "debian-bookworm-aarch64";
    public static final long ROOTFS_BYTES = 42662296L;

    public interface Listener {
        void onStatus(String text);
        void onProgress(long done, long total);
        void onDone();
        void onError(String message);
    }

    private final Context ctx;
    private final File dir;
    private volatile boolean cancelled;

    public Sandbox(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        this.dir = this.ctx.getFilesDir();
    }

    public File prootDir() { return new File(dir, "proot"); }
    public File rootfsDir() { return new File(dir, "rootfs"); }
    public File marker() { return new File(rootfsDir(), ".bootstrapped"); }

    public boolean isInstalled() {
        File root = rootfsDir();
        return marker().exists() && (new File(root, "bin/sh").exists() || new File(root, "usr/bin/env").exists());
    }

    public void cancel() { cancelled = true; }

    public void ensureInstalled(Listener l) {
        cancelled = false;
        try {
            if (isInstalled()) {
                l.onStatus("sandbox prêt");
                l.onDone();
                return;
            }
            l.onStatus("préparation du bundle proot…");
            installProotBundle();
            if (cancelled) throw new IOException("annulé");
            l.onStatus("téléchargement de debian (" + ROOTFS_NAME + ")…");
            downloadRootfs(l);
            if (cancelled) throw new IOException("annulé");
            l.onStatus("extraction du rootfs…");
            extractRootfs(l);
            if (cancelled) throw new IOException("annulé");
            l.onStatus("sandbox prêt");
            l.onDone();
        } catch (Exception e) {
            String msg = e.getMessage();
            if (msg == null || msg.trim().isEmpty()) msg = e.getClass().getSimpleName();
            l.onError(msg);
        }
    }

    private void copyAsset(String asset, File dst, boolean exec) throws IOException {
        File parent = dst.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        try (InputStream in = ctx.getAssets().open(asset);
             FileOutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) {
                if (cancelled) throw new IOException("annulé");
                out.write(buf, 0, n);
            }
        }
        dst.setReadable(true, false);
        dst.setExecutable(exec, false);
    }

    private void installProotBundle() throws IOException {
        File base = prootDir();
        File bin = new File(base, "bin/proot");
        File loader = new File(base, "libexec/proot/loader");
        File loader32 = new File(base, "libexec/proot/loader32");
        File libTalloc = new File(base, "lib/libtalloc.so.2");
        File libShmem = new File(base, "lib/libandroid-shmem.so");
        File libExec = new File(base, "lib/libtermux-exec.so");
        File tmp = new File(base, "tmp");
        if (!tmp.exists()) tmp.mkdirs();

        if (!bin.exists() || bin.length() == 0) copyAsset("bundle/bin/proot", bin, true);
        if (!loader.exists() || loader.length() == 0) copyAsset("bundle/libexec/proot/loader", loader, true);
        if (!loader32.exists() || loader32.length() == 0) copyAsset("bundle/libexec/proot/loader32", loader32, true);
        if (!libTalloc.exists() || libTalloc.length() == 0) copyAsset("bundle/lib/libtalloc.so.2", libTalloc, false);
        if (!libShmem.exists() || libShmem.length() == 0) copyAsset("bundle/lib/libandroid-shmem.so", libShmem, false);
        if (!libExec.exists() || libExec.length() == 0) copyAsset("bundle/lib/libtermux-exec.so", libExec, false);
    }

    private void downloadRootfs(Listener l) throws IOException {
        File tar = new File(dir, "debian-rootfs.tar.xz");
        File part = new File(dir, "debian-rootfs.tar.xz.part");
        if (tar.exists() && tar.length() > 20_000_000L) {
            l.onProgress(tar.length(), tar.length());
            return;
        }
        HttpURLConnection c = (HttpURLConnection) new URL(ROOTFS_URL).openConnection();
        c.setInstanceFollowRedirects(true);
        c.setConnectTimeout(20000);
        c.setReadTimeout(60000);
        c.setRequestProperty("User-Agent", "NeckCrack/1.3");
        int code = c.getResponseCode();
        if (code != 200) throw new IOException("http " + code + " sur le rootfs");
        long total = c.getContentLengthLong();
        if (total <= 0) total = ROOTFS_BYTES;
        long done = 0;
        try (InputStream in = c.getInputStream(); FileOutputStream out = new FileOutputStream(part)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) {
                if (cancelled) throw new IOException("annulé");
                out.write(buf, 0, n);
                done += n;
                l.onProgress(done, total);
            }
        } finally {
            c.disconnect();
        }
        if (!part.renameTo(tar)) throw new IOException("impossible de finaliser l'archive");
        l.onProgress(tar.length(), tar.length());
    }

    private int runShell(String cmd) throws Exception {
        ProcessBuilder pb = new ProcessBuilder(Arrays.asList("/system/bin/sh", "-c", cmd));
        pb.redirectErrorStream(true);
        Process p = pb.start();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            while (br.readLine() != null) {
                if (cancelled) { p.destroy(); break; }
            }
        }
        return p.waitFor();
    }

    private void extractRootfs(Listener l) throws Exception {
        File tar = new File(dir, "debian-rootfs.tar.xz");
        File root = rootfsDir();
        if (root.exists()) deleteRec(root);
        if (!root.mkdirs() && !root.exists()) throw new IOException("impossible de créer le rootfs");
        String cmd =
                "TAR=" + shQuote(tar.getAbsolutePath()) + " ROOT=" + shQuote(root.getAbsolutePath()) + "; " +
                "(/system/bin/tar -xJf \"$TAR\" -C \"$ROOT\" 2>/dev/null || " +
                "(command -v xz >/dev/null 2>&1 && xz -dc \"$TAR\" | /system/bin/tar -xf - -C \"$ROOT\") || " +
                "(toybox xz -dc \"$TAR\" | toybox tar -xf - -C \"$ROOT\")) " +
                "&& touch \"$ROOT/.bootstrapped\"";
        int rc = runShell(cmd);
        if (rc != 0 || !marker().exists()) {
            throw new IOException("extraction échouée (rc=" + rc + ")");
        }
        try { tar.delete(); } catch (Exception ignored) {}
    }

    private static void deleteRec(File f) {
        if (f == null || !f.exists()) return;
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids != null) for (File k : kids) deleteRec(k);
        }
        f.delete();
    }

    private static String shQuote(String s) {
        if (s == null) return "''";
        return "'" + s.replace("'", "'\\''") + "'";
    }
}
