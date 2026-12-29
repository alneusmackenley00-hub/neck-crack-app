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
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;

public class TerminalSession {
    public static final String ROOTFS_URL = "https://github.com/termux/proot-distro/releases/download/v4.11.0/ubuntu-noble-aarch64-pd-v4.11.0.tar.xz";

    public interface Listener {
        void onOutput(String text);
        void onExit(int code);
    }

    private final Context ctx;
    private final Listener listener;
    private final File dir;
    private volatile Process proc;
    private volatile OutputStream stdin;
    private volatile boolean stopped;

    public TerminalSession(Context ctx, Listener listener) {
        this.ctx = ctx.getApplicationContext();
        this.listener = listener;
        this.dir = this.ctx.getFilesDir();
    }

    public File prootDir() { return new File(dir, "proot"); }
    public File prootBin() { return new File(prootDir(), "bin/proot"); }
    public File rootfsDir() { return new File(dir, "rootfs"); }
    public File marker() { return new File(rootfsDir(), ".bootstrapped"); }
    public boolean isRunning() { return proc != null && proc.isAlive(); }

    public void begin() {
        stopped = false;
        new Thread(this::runBoot, "term-boot").start();
    }

    private void emit(String s) {
        if (s == null || s.isEmpty()) return;
        listener.onOutput(s);
    }

    private void runBoot() {
        try {
            emit("\u001b[36m[neck] preparing proot…\u001b[0m\n");
            installProotBundle();
            if (!marker().exists()) {
                emit("[neck] first run: downloading Ubuntu 24.04 (aarch64) rootfs…\n");
                downloadRootfs();
                extractRootfs();
            }
            if (stopped) return;
            launchUbuntu();
        } catch (Exception e) {
            emit("\n[neck] boot error: " + e.getClass().getSimpleName() + ": " + e.getMessage() + "\n");
        }
    }

    private void copyAsset(String asset, File dst, boolean exec) throws IOException {
        File parent = dst.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        try (InputStream in = ctx.getAssets().open(asset);
             FileOutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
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
        tmp.mkdirs();

        if (!bin.exists() || bin.length() == 0 || !loader.exists() || loader.length() == 0
                || !loader32.exists() || loader32.length() == 0
                || !libTalloc.exists() || libTalloc.length() == 0
                || !libShmem.exists() || libShmem.length() == 0
                || !libExec.exists() || libExec.length() == 0) {
            copyAsset("bundle/bin/proot", bin, true);
            copyAsset("bundle/libexec/proot/loader", loader, true);
            copyAsset("bundle/libexec/proot/loader32", loader32, true);
            copyAsset("bundle/lib/libtalloc.so.2", libTalloc, false);
            copyAsset("bundle/lib/libandroid-shmem.so", libShmem, false);
            copyAsset("bundle/lib/libtermux-exec.so", libExec, false);
        }
    }

    private void downloadRootfs() throws IOException {
        File tar = new File(dir, "ubuntu-rootfs.tar.xz");
        File part = new File(dir, "ubuntu-rootfs.tar.xz.part");
        if (tar.exists() && tar.length() > 20_000_000L) {
            emit("[neck] rootfs archive already present (" + (tar.length() / 1048576) + " MB)\n");
            return;
        }
        HttpURLConnection c = (HttpURLConnection) new URL(ROOTFS_URL).openConnection();
        c.setInstanceFollowRedirects(true);
        c.setConnectTimeout(20000);
        c.setReadTimeout(60000);
        c.setRequestProperty("User-Agent", "NeckCrack/1.0");
        int code = c.getResponseCode();
        if (code != 200) throw new IOException("rootfs HTTP " + code);
        long total = c.getContentLengthLong();
        emit("[neck] HTTP " + code + (total > 0 ? " · " + (total / 1048576) + " MB" : "") + "\n");
        long done = 0;
        long next = 0;
        try (InputStream in = c.getInputStream(); FileOutputStream out = new FileOutputStream(part)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) {
                if (stopped) throw new IOException("stopped");
                out.write(buf, 0, n);
                done += n;
                if (done >= next) {
                    emit("[neck] " + (done / 1048576) + " MB" + (total > 0 ? " / " + (total / 1048576) + " MB" : "") + "\n");
                    next = done + 4L * 1048576L;
                }
            }
        } finally {
            c.disconnect();
        }
        if (!part.renameTo(tar)) throw new IOException("cannot finalize rootfs archive");
    }

    private int runShell(List<String> cmd, boolean mergeErr) throws Exception {
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectErrorStream(mergeErr);
        Process p = pb.start();
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append('\n');
                emit(line + "\n");
            }
        }
        return p.waitFor();
    }

    private void extractRootfs() throws Exception {
        File tar = new File(dir, "ubuntu-rootfs.tar.xz");
        File root = rootfsDir();
        if (!root.exists()) root.mkdirs();
        emit("[neck] extracting rootfs (tar -xJf)…\n");
        int rc = runShell(java.util.Arrays.asList("/system/bin/sh", "-c",
                "TAR=" + tar.getAbsolutePath() + " ROOT=" + root.getAbsolutePath() + "; " +
                        "(/system/bin/tar -xJf \"$TAR\" -C \"$ROOT\" 2>/dev/null || (command -v xz >/dev/null 2>&1 && xz -dc \"$TAR\" | /system/bin/tar -xf - -C \"$ROOT\")) " +
                        "&& touch \"$ROOT/.bootstrapped\" && echo OK"), true);
        if (rc != 0 || !new File(root, "bin/bash").exists() && !new File(root, "usr/bin/bash").exists()) {
            emit("[neck] extraction failed rc=" + rc + " — retrying with toybox xz…\n");
            rc = runShell(java.util.Arrays.asList("/system/bin/sh", "-c",
                    "TAR=" + tar.getAbsolutePath() + " ROOT=" + root.getAbsolutePath() + "; " +
                            "toybox xz -dc \"$TAR\" | toybox tar -xf - -C \"$ROOT\" && touch \"$ROOT/.bootstrapped\" && echo OK"), true);
            if (rc != 0) throw new IOException("tar extract rc=" + rc);
        }
        tar.delete();
        // strip any leftover marker check
        if (!marker().exists()) marker().createNewFile();
        emit("[neck] rootfs ready.\n");
    }

    private void launchUbuntu() throws Exception {
        File base = prootDir();
        String proot = prootBin().getAbsolutePath();
        String loader = new File(base, "libexec/proot/loader").getAbsolutePath();
        String loader32 = new File(base, "libexec/proot/loader32").getAbsolutePath();
        String libDir = new File(base, "lib").getAbsolutePath();
        String tmpDir = new File(base, "tmp").getAbsolutePath();
        File root = rootfsDir();

        List<String> cmd = new ArrayList<>();
        cmd.add(proot);
        cmd.add("--link2symlink");
        cmd.add("-0");
        cmd.add("-r");
        cmd.add(root.getAbsolutePath());
        cmd.add("-b");
        cmd.add("/dev");
        cmd.add("-b");
        cmd.add("/proc");
        cmd.add("-b");
        cmd.add("/sys");
        cmd.add("-b");
        cmd.add("/sdcard:/sdcard");
        cmd.add("-b");
        cmd.add("/storage/emulated/0:/storage/emulated/0");
        cmd.add("-w");
        cmd.add("/root");
        cmd.add("/usr/bin/env");
        cmd.add("-i");
        cmd.add("HOME=/root");
        cmd.add("TERM=xterm-256color");
        cmd.add("LANG=C.UTF-8");
        cmd.add("PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin");
        cmd.add("PS1=\\u@neckcrack:\\w\\$ ");
        cmd.add("/bin/bash");
        cmd.add("-l");

        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.environment().put("PROOT_LOADER", loader);
        pb.environment().put("PROOT_LOADER_32", loader32);
        pb.environment().put("PROOT_TMP_DIR", tmpDir);
        pb.environment().put("PROOT_NO_SECCOMP", "1");
        pb.environment().put("LD_LIBRARY_PATH", libDir);
        pb.environment().put("LD_PRELOAD", "");
        pb.environment().put("HOME", dir.getAbsolutePath());
        pb.environment().put("TMPDIR", tmpDir);
        pb.redirectErrorStream(true);
        emit("[neck] starting Ubuntu 24.04 via proot…\n");
        Process p = pb.start();
        proc = p;
        stdin = p.getOutputStream();
        new Thread(() -> {
            StringBuilder buf = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                char[] c = new char[2048];
                int n;
                while ((n = br.read(c)) > 0) {
                    buf.append(c, 0, n);
                    emit(buf.toString());
                    buf.setLength(0);
                }
            } catch (Exception ignored) {
            }
            int code = 0;
            try { code = p.waitFor(); } catch (Exception ignored) {}
            proc = null;
            stdin = null;
            listener.onExit(code);
        }, "term-reader").start();
    }

    public void sendLine(String line) {
        sendRaw(line + "\n");
    }

    public void sendRaw(String raw) {
        OutputStream out = stdin;
        if (out == null) return;
        try {
            out.write(raw.getBytes(StandardCharsets.UTF_8));
            out.flush();
        } catch (Exception ignored) {}
    }

    public void stop() {
        stopped = true;
        Process p = proc;
        if (p != null) {
            try { p.destroy(); } catch (Exception ignored) {}
        }
        proc = null;
        stdin = null;
    }
}
