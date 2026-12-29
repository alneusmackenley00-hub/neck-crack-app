package com.neckcrack.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;

public class TerminalActivity extends Activity implements TerminalSession.Listener {
    TextView termOut, termStatus, btnExit, btnNewTab, tabShell;
    ScrollView termScroll;
    EditText termIn;
    ImageButton btnEnter;
    LinearLayout keyRow;
    TerminalSession session;
    final StringBuilder buffer = new StringBuilder(16384);
    final StringBuilder pending = new StringBuilder();
    volatile boolean uiScheduled = false;
    static final int MAX_BUF = 160000;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_terminal);

        termOut = findViewById(R.id.termOut);
        termScroll = findViewById(R.id.termScroll);
        termStatus = findViewById(R.id.termStatus);
        btnExit = findViewById(R.id.btnExit);
        btnNewTab = findViewById(R.id.btnNewTab);
        tabShell = findViewById(R.id.tabShell);
        termIn = findViewById(R.id.termIn);
        btnEnter = findViewById(R.id.btnEnter);
        keyRow = findViewById(R.id.keyRow);

        btnExit.setOnClickListener(v -> finish());
        btnNewTab.setOnClickListener(v -> startSession(true));
        tabShell.setOnClickListener(v -> termIn.requestFocus());

        btnEnter.setOnClickListener(v -> submitInput());
        termIn.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                submitInput();
                return true;
            }
            return false;
        });

        buildKeys();
        findViewById(R.id.chipNova).setOnClickListener(v -> startSession(true));
        findViewById(R.id.chipSess).setOnClickListener(v -> showSessionInfo());
        findViewById(R.id.chipStop).setOnClickListener(v -> {
            if (session != null) {
                session.stop();
                appendOut("\n[neck] session arrêtée.\n");
                termStatus.setText("● STOP");
                termStatus.setTextColor(0xFFF59E0B);
            }
        });
        findViewById(R.id.chipPrompt).setOnClickListener(v -> {
            if (session != null) session.sendLine("clear");
        });
        findViewById(R.id.chipMore).setOnClickListener(v -> showMore());

        if (Build.VERSION.SDK_INT <= 32 && checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}, 7);
        }

        startSession(false);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (session != null) session.stop();
    }

    void startSession(boolean forceRestart) {
        if (session != null && session.isRunning() && !forceRestart) return;
        if (session != null) session.stop();
        if (forceRestart) {
            appendOut("\n[neck] nouvelle session…\n\n");
        }
        termStatus.setText("● UBUNTU");
        termStatus.setTextColor(0xFF34D399);
        session = new TerminalSession(this, this);
        session.begin();
    }

    void submitInput() {
        String line = termIn.getText().toString();
        termIn.setText("");
        if (session == null || !session.isRunning()) {
            appendOut("\n[neck] pas de session active — touche + NOVA\n");
            return;
        }
        appendOut(line + "\n");
        session.sendLine(line);
    }

    void buildKeys() {
        String[] labels = {"~", "↑", "↓", "←", "→", "ESC", "TAB", "CTRL", "⌨"};
        for (String label : labels) {
            TextView k = new TextView(this);
            k.setText(label);
            k.setTextColor(0xFFE8EEF7);
            k.setTextSize(13);
            k.setGravity(Gravity.CENTER);
            k.setTypeface(android.graphics.Typeface.MONOSPACE);
            k.setBackgroundResource(R.drawable.bg_term_btn);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(36));
            lp.rightMargin = dp(6);
            k.setLayoutParams(lp);
            k.setPadding(dp(12), 0, dp(12), 0);
            k.setClickable(true);
            k.setOnClickListener(v -> onKey(label));
            keyRow.addView(k);
        }
    }

    int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    void onKey(String label) {
        switch (label) {
            case "~": insertText("~"); break;
            case "↑": sendRaw("\u001b[A"); break;
            case "↓": sendRaw("\u001b[B"); break;
            case "→": sendRaw("\u001b[C"); break;
            case "←": sendRaw("\u001b[D"); break;
            case "ESC": sendRaw("\u001b"); break;
            case "TAB": sendRaw("\t"); break;
            case "CTRL": sendRaw("\u0003"); appendOut("^C\n"); break;
            case "⌨": toggleKeyboard(); break;
        }
    }

    void insertText(String s) {
        int start = Math.max(termIn.getSelectionStart(), 0);
        termIn.getText().insert(start, s);
    }

    void sendRaw(String s) {
        if (session != null && session.isRunning()) session.sendRaw(s);
    }

    void toggleKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            if (imm.isAcceptingText()) imm.hideSoftInputFromWindow(termIn.getWindowToken(), 0);
            else imm.showSoftInput(termIn, InputMethodManager.SHOW_IMPLICIT);
        }
        termIn.requestFocus();
    }

    static String stripAnsi(String s) {
        String out = s.replaceAll("\u001b\\[[0-9;?]*[ -/]*[@-~]", "");
        out = out.replaceAll("\u001b\\][^\u0007]*\u0007", "");
        out = out.replaceAll("\u001b[@-_]", "");
        out = out.replace("\r\n", "\n");
        return out;
    }

    @Override
    public void onOutput(String text) {
        synchronized (pending) {
            pending.append(text);
            if (uiScheduled) return;
            uiScheduled = true;
        }
        runOnUiThread(this::flushOutput);
    }

    void flushOutput() {
        String chunk;
        synchronized (pending) {
            uiScheduled = false;
            chunk = pending.toString();
            pending.setLength(0);
        }
        appendOut(stripAnsi(chunk));
    }

    void appendOut(String s) {
        runOnUiThread(() -> {
            buffer.append(s);
            if (buffer.length() > MAX_BUF) buffer.delete(0, buffer.length() - MAX_BUF);
            termOut.setText(buffer.toString());
            termScroll.post(() -> termScroll.fullScroll(ScrollView.FOCUS_DOWN));
        });
    }

    @Override
    public void onExit(int code) {
        runOnUiThread(() -> {
            termStatus.setText("● EXIT " + code);
            termStatus.setTextColor(0xFF93A5BE);
            appendOut("\n[neck] session terminée (code " + code + "). + NOVA pour relancer.\n");
        });
    }

    void showSessionInfo() {
        File rootfs = session != null ? session.rootfsDir() : new File(getFilesDir(), "rootfs");
        File proot = session != null ? session.prootBin() : new File(getFilesDir(), "proot/bin/proot");
        String status = session != null && session.isRunning() ? "running" : "idle";
        String msg = "session: " + status
                + "\nproot: " + proot.getAbsolutePath() + (proot.exists() ? " (" + proot.length() / 1024 + " KB)" : " (absent)")
                + "\nrootfs: " + rootfs.getAbsolutePath() + (rootfs.exists() ? " (~" + dirSizeMb(rootfs) + " MB)" : " (absent)")
                + "\nrootfs url: " + TerminalSession.ROOTFS_URL;
        new AlertDialog.Builder(this)
                .setTitle("Session")
                .setMessage(msg)
                .setPositiveButton("OK", null)
                .show();
    }

    static long dirSizeMb(File f) {
        long total = 0;
        File[] list = f.listFiles();
        if (list != null) {
            for (File c : list) total += c.isDirectory() ? dirSizeMb(c) : c.length();
        }
        return total / 1048576L;
    }

    void showMore() {
        String[] items = {"Tester le réseau (opencode /models)", "Réinitialiser Ubuntu (supprime le rootfs)", "Vider l'écran"};
        new AlertDialog.Builder(this)
                .setItems(items, (d, w) -> {
                    if (w == 0) {
                        if (session != null && session.isRunning()) {
                            session.sendLine("curl -sS -o /dev/null -w 'opencode /models -> HTTP %{http_code}\\n' https://opencode.ai/zen/v1/models || echo 'curl absent: apt update && apt install -y curl'");
                        } else {
                            Toast.makeText(this, "Lance + NOVA d'abord", Toast.LENGTH_SHORT).show();
                        }
                    } else if (w == 1) {
                        new AlertDialog.Builder(this)
                                .setTitle("Réinitialiser Ubuntu ?")
                                .setMessage("Supprime le rootfs local (le prochain lancement le retélécharge).")
                                .setPositiveButton("Supprimer", (dd, ww) -> {
                                    if (session != null) session.stop();
                                    new Thread(() -> {
                                        deleteRec(new File(getFilesDir(), "rootfs"));
                                        new File(getFilesDir(), "ubuntu-rootfs.tar.xz").delete();
                                        runOnUiThread(() -> startSession(true));
                                    }).start();
                                })
                                .setNegativeButton("Annuler", null)
                                .show();
                    } else {
                        buffer.setLength(0);
                        termOut.setText("");
                    }
                })
                .show();
    }

    static void deleteRec(File f) {
        if (f == null || !f.exists()) return;
        File[] list = f.listFiles();
        if (list != null) for (File c : list) deleteRec(c);
        f.delete();
    }
}
