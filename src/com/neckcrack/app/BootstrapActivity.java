package com.neckcrack.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.Locale;

public class BootstrapActivity extends Activity {
    private TextView status;
    private TextView detail;
    private TextView retry;
    private ProgressBar progress;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private volatile boolean running = false;
    private Sandbox sandbox;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        sandbox = new Sandbox(this);
        if (sandbox.isInstalled()) {
            openChat();
            return;
        }
        setContentView(R.layout.activity_bootstrap);
        status = findViewById(R.id.bootStatus);
        detail = findViewById(R.id.bootDetail);
        retry = findViewById(R.id.bootRetry);
        progress = findViewById(R.id.bootProgress);
        retry.setOnClickListener(v -> startInstall());
        startInstall();
    }

    private void startInstall() {
        if (running) return;
        running = true;
        retry.setVisibility(View.GONE);
        progress.setIndeterminate(true);
        progress.setProgress(0);
        detail.setText("");
        status.setText("préparation du sandbox…");

        new Thread(() -> sandbox.ensureInstalled(new Sandbox.Listener() {
            @Override
            public void onStatus(String text) {
                ui.post(() -> status.setText(text));
            }

            @Override
            public void onProgress(long done, long total) {
                ui.post(() -> {
                    if (total > 0) {
                        progress.setIndeterminate(false);
                        int p = (int) Math.max(0, Math.min(1000, (done * 1000L) / total));
                        progress.setProgress(p);
                        detail.setText(String.format(Locale.US, "%d / %d Mo", done / 1048576L, total / 1048576L));
                    } else {
                        progress.setIndeterminate(true);
                        detail.setText(String.format(Locale.US, "%d Mo", done / 1048576L));
                    }
                });
            }

            @Override
            public void onDone() {
                ui.post(() -> {
                    running = false;
                    progress.setIndeterminate(false);
                    progress.setProgress(1000);
                    detail.setText("");
                    status.setText("sandbox prêt");
                    openChat();
                });
            }

            @Override
            public void onError(String message) {
                ui.post(() -> {
                    running = false;
                    progress.setIndeterminate(false);
                    status.setText("installation impossible");
                    detail.setText(message == null ? "erreur inconnue" : message);
                    retry.setVisibility(View.VISIBLE);
                });
            }
        })).start();
    }

    private void openChat() {
        Intent i = new Intent(this, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(i);
        finish();
    }
}
