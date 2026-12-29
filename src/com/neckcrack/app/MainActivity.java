package com.neckcrack.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.WallpaperManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Color;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.shapes.OvalShape;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognizerIntent;
import android.text.Editable;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Array;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends Activity {
    static final String PREFS = "neck_prefs";
    static final String K_BASE = "base_url";
    static final String K_MODEL = "model_id";
    static final String K_MODEL_NAME = "model_name";
    static final String K_KEY = "api_key";
    static final String K_PROMPT = "system_prompt";
    static final String K_WALLPAPER_ALPHA = "wallpaper_alpha";
    static final String K_CONTEXT = "model_context";
    static final int REQ_FILE = 41;
    static final int REQ_MIC_PERM = 42;
    static final int REQ_MIC_SPEECH = 43;

    static final String DEFAULT_PROMPT = "You are NECK CRACK, the assistant inside the NECK CRACK Android app. Be direct, precise, and answer in the user's language.";

    static final String[] FALLBACK_FREE = {
            "hy4-flash-free", "deepseek-v4.1-flash-free", "big-pickle", "mimo-v2.6-flash-free",
            "iceman-free", "muse-ember-1.1-free", "flint-v1.1-free",
            "nemotron-3.5-lightning-free", "nemotron-3.5-super-vl-free"
    };

    SharedPreferences prefs;
    String baseUrl = OpenCodeClient.DEFAULT_BASE;
    String modelId = "hy4-flash-free";
    String modelName = "Hy4.1 flash Free";
    String apiKey = "";
    String systemPrompt = DEFAULT_PROMPT;
    int contextLimit = 200000;
    float wallpaperAlpha = 0.16f;

    ImageView bgImage;
    TextView modelPill, warpChip, banner;
    RingView ring;
    ScrollView chatScroll;
    LinearLayout chatContainer;
    EditText input;
    ImageButton btnSend, btnPlus, btnMic, btnMenu, btnMore;

    final List<Msg> msgs = new ArrayList<>();
    final Handler ui = new Handler(Looper.getMainLooper());
    final AtomicBoolean streaming = new AtomicBoolean(false);
    final AtomicBoolean cancelled = new AtomicBoolean(false);
    final AtomicReference<HttpURLConnection> connRef = new AtomicReference<>();
    Msg liveMsg;
    int runnableTick = 0;
    String egress = null;

    static class Msg {
        boolean user;
        boolean hasReasoning;
        boolean thoughtsOpen = true;
        String content = "";
        String reasoning = "";
        LinearLayout root;
        LinearLayout thoughtsRow;
        TextView thoughtsHeader;
        TextView reasonView;
        TextView contentView;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        baseUrl = prefs.getString(K_BASE, OpenCodeClient.DEFAULT_BASE);
        modelId = prefs.getString(K_MODEL, "hy4-flash-free");
        modelName = prefs.getString(K_MODEL_NAME, "Hy4.1 flash Free");
        apiKey = prefs.getString(K_KEY, "");
        systemPrompt = prefs.getString(K_PROMPT, DEFAULT_PROMPT);
        contextLimit = prefs.getInt(K_CONTEXT, 200000);
        wallpaperAlpha = prefs.getFloat(K_WALLPAPER_ALPHA, 0.16f);

        setContentView(R.layout.activity_main);

        bgImage = findViewById(R.id.bgImage);
        modelPill = findViewById(R.id.modelPill);
        warpChip = findViewById(R.id.warpChip);
        ring = findViewById(R.id.ring);
        banner = findViewById(R.id.banner);
        chatScroll = findViewById(R.id.chatScroll);
        chatContainer = findViewById(R.id.chatContainer);
        input = findViewById(R.id.input);
        btnSend = findViewById(R.id.btnSend);
        btnPlus = findViewById(R.id.btnPlus);
        btnMic = findViewById(R.id.btnMic);
        btnMenu = findViewById(R.id.btnMenu);
        btnMore = findViewById(R.id.btnMore);

        bgImage.setAlpha(wallpaperAlpha);
        modelPill.setText(friendlyName(modelId));
        ring.setPercent(0f);

        btnMenu.setOnClickListener(v -> showMenu());
        btnMore.setOnClickListener(v -> showMenu());
        modelPill.setOnClickListener(v -> showModelPicker());
        btnSend.setOnClickListener(v -> {
            if (streaming.get()) stopStreaming(); else sendFromInput();
        });
        btnPlus.setOnClickListener(v -> pickFile());
        btnMic.setOnClickListener(v -> startSpeech());
        banner.setOnClickListener(v -> {
            if (banner.getTag() != null && banner.getTag().equals("key")) {
                showSettings();
            } else {
                checkEgressAndShow();
            }
        });

        welcomeMessage();
        refreshModels(true);
        checkEgressAndShow();
    }

    String friendlyName(String id) {
        if (id == null) return "";
        if (id.equals("hy4-flash-free")) return "Hy4.1 flash Free";
        if (id.equals("deepseek-v4.1-flash-free")) return "DeepSeek V4.1 Flash Free";
        if (id.equals("mimo-v2.6-flash-free")) return "MiMo-V2.6-Flash Free";
        if (id.equals("big-pickle")) return "Big Pickle";
        if (id.equals("iceman-free")) return "Iceman Free";
        if (id.equals("muse-ember-1.1-free")) return "Muse Ember 1.1 Free";
        if (id.equals("flint-v1.1-free")) return "Flint 1.1 Free";
        if (id.equals("nemotron-3.5-lightning-free")) return "Nemotron 3.5 Lightning Free";
        if (id.equals("nemotron-3.5-super-vl-free")) return "Nemotron 3.5 Super VL Free";
        return id;
    }

    int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    void welcomeMessage() {
        Msg m = new Msg();
        m.user = false;
        m.content = "Prêt. `" + baseUrl + "` sans clé — modèles free (`" + modelId + "`). Tape un message ou ouvre le terminal Ubuntu via le menu ☰.";
        addAssistantView(m);
        msgs.add(m);
    }

    // ---------------- UI rendering ----------------

    void addUserMessage(String text) {
        Msg m = new Msg();
        m.user = true;
        m.content = text;

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.END);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.bottomMargin = dp(12);
        row.setLayoutParams(rowLp);

        TextView bubble = new TextView(this);
        bubble.setText(text);
        bubble.setTextColor(Color.parseColor("#E8EEF7"));
        bubble.setTextSize(15);
        bubble.setLineSpacing(dp(2), 1f);
        bubble.setBackgroundResource(R.drawable.bg_bubble_user);
        bubble.setPadding(dp(16), dp(12), dp(16), dp(12));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        blp.leftMargin = dp(36);
        bubble.setLayoutParams(blp);

        ImageView avatar = new ImageView(this);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(dp(34), dp(34));
        alp.leftMargin = dp(8);
        alp.topMargin = dp(2);
        avatar.setLayoutParams(alp);
        avatar.setImageDrawable(circleWallpaper(dp(34)));

        row.addView(bubble);
        row.addView(avatar);
        chatContainer.addView(row);
        m.root = row;
        msgs.add(m);
        scrollBottom();
    }

    void addAssistantView(Msg m) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(14);
        root.setLayoutParams(lp);

        TextView header = new TextView(this);
        header.setText("Thoughts  ▾");
        header.setTextColor(Color.parseColor("#93A5BE"));
        header.setTextSize(13);
        header.setPadding(0, dp(2), 0, dp(6));
        header.setVisibility(View.GONE);
        header.setOnClickListener(v -> {
            m.thoughtsOpen = !m.thoughtsOpen;
            m.thoughtsRow.setVisibility(m.thoughtsOpen ? View.VISIBLE : View.GONE);
            header.setText(m.thoughtsOpen ? "Thoughts  ▾" : "Thoughts  ▸");
        });
        root.addView(header);
        m.thoughtsHeader = header;

        LinearLayout thoughtsRow = new LinearLayout(this);
        thoughtsRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams trp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        trp.bottomMargin = dp(10);
        thoughtsRow.setLayoutParams(trp);
        thoughtsRow.setVisibility(View.GONE);

        View bar = new View(this);
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(dp(3), ViewGroup.LayoutParams.MATCH_PARENT);
        barLp.rightMargin = dp(10);
        bar.setLayoutParams(barLp);
        bar.setBackgroundColor(Color.parseColor("#2F6BFF"));

        TextView reason = new TextView(this);
        reason.setTextColor(Color.parseColor("#C7D2E0"));
        reason.setTextSize(14);
        reason.setLineSpacing(dp(3), 1f);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        reason.setLayoutParams(rlp);

        thoughtsRow.addView(bar);
        thoughtsRow.addView(reason);
        root.addView(thoughtsRow);
        m.thoughtsRow = thoughtsRow;
        m.reasonView = reason;

        TextView content = new TextView(this);
        content.setTextColor(Color.parseColor("#E8EEF7"));
        content.setTextSize(15);
        content.setLineSpacing(dp(3), 1f);
        content.setPadding(0, 0, 0, dp(2));
        root.addView(content);
        m.contentView = content;

        chatContainer.addView(root);
        m.root = root;
        scrollBottom();
    }

    void scrollBottom() {
        chatScroll.post(() -> chatScroll.fullScroll(ScrollView.FOCUS_DOWN));
    }

    void updateMessageViews(Msg m) {
        if (m.hasReasoning) {
            m.thoughtsHeader.setVisibility(View.VISIBLE);
            m.thoughtsRow.setVisibility(m.thoughtsOpen ? View.VISIBLE : View.GONE);
            m.reasonView.setText(m.reasoning);
        }
        if (!m.content.isEmpty()) {
            m.contentView.setText(markdown(m.content));
        }
    }

    SpannableStringBuilder markdown(String s) {
        SpannableStringBuilder out = new SpannableStringBuilder();
        int i = 0;
        while (i < s.length()) {
            int fence = s.indexOf("```", i);
            if (fence < 0) {
                appendInline(out, s.substring(i));
                break;
            }
            appendInline(out, s.substring(i, fence));
            int end = s.indexOf("```", fence + 3);
            String code = end < 0 ? s.substring(fence + 3) : s.substring(fence + 3, end);
            int nl = code.indexOf('\n');
            if (nl >= 0) code = code.substring(nl + 1);
            if (out.length() > 0 && out.charAt(out.length() - 1) != '\n') out.append('\n');
            int st = out.length();
            out.append(code.trim());
            if (out.length() > st) {
                out.setSpan(new TypefaceSpan("monospace"), st, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new BackgroundColorSpan(Color.parseColor("#0E1A2C")), st, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new ForegroundColorSpan(Color.parseColor("#9FE8C8")), st, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            out.append('\n');
            i = end < 0 ? s.length() : end + 3;
        }
        return out;
    }

    void appendInline(SpannableStringBuilder out, String text) {
        Pattern p = Pattern.compile("\\*\\*([^*]+)\\*\\*|`([^`]+)`");
        Matcher m = p.matcher(text);
        int last = 0;
        while (m.find()) {
            out.append(text, last, m.start());
            if (m.group(1) != null) {
                int st = out.length();
                out.append(m.group(1));
                out.setSpan(new StyleSpan(Typeface.BOLD), st, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else {
                int st = out.length();
                out.append(m.group(2));
                out.setSpan(new TypefaceSpan("monospace"), st, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new BackgroundColorSpan(Color.parseColor("#12203A")), st, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new ForegroundColorSpan(Color.parseColor("#9FE8C8")), st, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            last = m.end();
        }
        out.append(text, last, text.length());
    }

    android.graphics.drawable.Drawable circleWallpaper(int sizePx) {
        Bitmap src = BitmapFactory.decodeResource(getResources(), R.drawable.wallpaper);
        int min = Math.min(src.getWidth(), src.getHeight());
        Bitmap crop = Bitmap.createBitmap(src, (src.getWidth() - min) / 2, (src.getHeight() - min) / 2, min, min);
        Bitmap scaled = Bitmap.createScaledBitmap(crop, sizePx, sizePx, true);
        BitmapShader shader = new BitmapShader(scaled, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        ShapeDrawable d = new ShapeDrawable(new OvalShape());
        d.getPaint().setShader(shader);
        return d;
    }

    // ---------------- chat flow ----------------

    void sendFromInput() {
        String text = input.getText().toString().trim();
        if (text.isEmpty() || streaming.get()) return;
        input.setText("");
        addUserMessage(text);
        startStream();
    }

    JSONArray buildRequestMessages() {
        JSONArray arr = new JSONArray();
        try {
            if (systemPrompt != null && !systemPrompt.trim().isEmpty()) {
                JSONObject sys = new JSONObject();
                sys.put("role", "system");
                sys.put("content", systemPrompt.trim());
                arr.put(sys);
            }
            int start = Math.max(0, msgs.size() - 24);
            for (int i = start; i < msgs.size(); i++) {
                Msg m = msgs.get(i);
                if (m == null) continue;
                String c = m.content == null ? "" : m.content.trim();
                if (c.isEmpty()) continue;
                JSONObject o = new JSONObject();
                o.put("role", m.user ? "user" : "assistant");
                o.put("content", c);
                arr.put(o);
            }
        } catch (Exception ignored) {}
        return arr;
    }

    void startStream() {
        if (streaming.get()) return;
        streaming.set(true);
        cancelled.set(false);
        btnSend.setImageResource(R.drawable.ic_stop);
        hideBanner();

        Msg m = new Msg();
        m.user = false;
        addAssistantView(m);
        msgs.add(m);
        liveMsg = m;

        JSONArray req = buildRequestMessages();
        AtomicBoolean cancel = cancelled;
        AtomicReference<HttpURLConnection> ref = connRef;
        runnableTick = 0;
        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!streaming.get() || liveMsg == null) return;
                updateMessageViews(liveMsg);
                updateRing();
                scrollBottom();
                ui.postDelayed(this, 70);
            }
        }, 70);

        new Thread(() -> OpenCodeClient.streamChat(baseUrl, modelId, req, apiKey, cancel, ref, new OpenCodeClient.StreamListener() {
            @Override
            public void onReasoning(String delta) {
                liveMsg.reasoning += delta;
                liveMsg.hasReasoning = true;
            }

            @Override
            public void onContent(String delta) {
                liveMsg.content += delta;
            }

            @Override
            public void onDone(String reason) {
                ui.post(() -> finishStream(null));
            }

            @Override
            public void onError(int code, String retryAfter, String type, String message) {
                ui.post(() -> finishStream(new StreamErr(code, retryAfter, type, message)));
            }
        })).start();
    }

    static class StreamErr {
        final int code; final String retryAfter; final String type; final String message;
        StreamErr(int code, String retryAfter, String type, String message) {
            this.code = code; this.retryAfter = retryAfter; this.type = type; this.message = message;
        }
    }

    void finishStream(StreamErr err) {
        streaming.set(false);
        cancelled.set(false);
        btnSend.setImageResource(R.drawable.ic_send);
        if (liveMsg != null) {
            updateMessageViews(liveMsg);
            updateRing();
        }
        if (err != null) {
            if (err.code == 429) {
                setWarp(false);
                String wait = err.retryAfter != null ? " retry-after " + err.retryAfter + "s" : "";
                showBanner("Limite free atteinte" + wait + " — active WARP et retape. (touche pour tester l'egress)", "warp");
            } else if (err.code == 401) {
                showBanner("Clé API manquante ou invalide — touche pour ouvrir les réglages (clé Console).", "key");
            } else {
                String detail = err.message == null ? "" : err.message;
                if (detail.length() > 120) detail = detail.substring(0, 120) + "…";
                showBanner("Erreur " + err.code + " : " + detail, "err");
            }
        }
        scrollBottom();
    }

    void stopStreaming() {
        if (!streaming.get()) return;
        cancelled.set(true);
        HttpURLConnection c = connRef.getAndSet(null);
        if (c != null) {
            try { c.disconnect(); } catch (Exception ignored) {}
        }
        finishStream(null);
    }

    void updateRing() {
        long chars = 0;
        for (Msg m : msgs) {
            if (m == null) continue;
            chars += (m.content == null ? 0 : m.content.length());
            chars += (m.reasoning == null ? 0 : m.reasoning.length());
        }
        long tokens = chars / 4;
        float pct = contextLimit <= 0 ? 0f : (tokens * 100f / contextLimit);
        ring.setPercent(pct);
    }

    void showBanner(String text, String tag) {
        banner.setText(text);
        banner.setTag(tag);
        banner.setVisibility(View.VISIBLE);
    }

    void hideBanner() {
        banner.setVisibility(View.GONE);
    }

    // ---------------- top bar actions ----------------

    void refreshModels(boolean silent) {
        new Thread(() -> {
            OpenCodeClient.ModelsResult r = OpenCodeClient.listModels(baseUrl, apiKey);
            runOnUiThread(() -> {
                if (r.code == 200 && !r.models.isEmpty()) {
                    for (OpenCodeClient.ModelInfo mi : r.models) {
                        if (mi.id.equals(modelId)) {
                            if (!mi.free) {
                                toast("Modèle payant : clé Console requise pour " + mi.id);
                            }
                            updateContextLimit(mi.context);
                        }
                    }
                    if (!silent) toast(r.models.size() + " modèles chargés");
                } else if (!silent) {
                    toast("Modèles indisponibles: " + (r.error == null ? ("HTTP " + r.code) : r.error));
                }
            });
        }).start();
    }

    void updateContextLimit(int ctx) {
        if (ctx > 0) {
            contextLimit = ctx;
            prefs.edit().putInt(K_CONTEXT, ctx).apply();
            updateRing();
        }
    }

    void showModelPicker() {
        new Thread(() -> {
            OpenCodeClient.ModelsResult r = OpenCodeClient.listModels(baseUrl, apiKey);
            List<OpenCodeClient.ModelInfo> list = new ArrayList<>();
            if (r.code == 200 && !r.models.isEmpty()) {
                for (OpenCodeClient.ModelInfo m : r.models) if (m.free) list.add(m);
            }
            if (list.isEmpty()) {
                for (String id : FALLBACK_FREE) {
                    OpenCodeClient.ModelInfo m = new OpenCodeClient.ModelInfo();
                    m.id = id; m.name = friendlyName(id); m.free = true;
                    list.add(m);
                }
            }
            final String[] labels = new String[list.size()];
            for (int i = 0; i < list.size(); i++) {
                OpenCodeClient.ModelInfo m = list.get(i);
                labels[i] = (m.id.equals(modelId) ? "✓ " : "") + m.name + "\n" + m.id;
            }
            runOnUiThread(() -> new AlertDialog.Builder(this)
                    .setTitle("Modèle free")
                    .setItems(labels, (d, which) -> {
                        OpenCodeClient.ModelInfo m = list.get(which);
                        modelId = m.id;
                        modelName = m.name;
                        prefs.edit().putString(K_MODEL, modelId).putString(K_MODEL_NAME, modelName).apply();
                        modelPill.setText(m.name);
                        updateContextLimit(m.context);
                        hideBanner();
                    })
                    .setNegativeButton("Fermer", null)
                    .show());
        }).start();
    }

    void checkEgressAndShow() {
        new Thread(() -> {
            String e = OpenCodeClient.checkEgress();
            runOnUiThread(() -> {
                egress = e;
                if (e != null) {
                    setWarp(true);
                    toast("egress: " + e);
                    hideBanner();
                } else {
                    setWarp(false);
                    toast("egress indisponible — réseau/WARP à vérifier");
                }
            });
        }).start();
    }

    void setWarp(boolean ok) {
        warpChip.setText(ok ? "● WARP ok" : "● WARP off");
        warpChip.setTextColor(Color.parseColor(ok ? "#34D399" : "#F59E0B"));
    }

    void showMenu() {
        String[] items = {
                "Réglages (endpoint, clé, prompt)",
                "Choisir un modèle free",
                "Vérifier egress / WARP",
                "Définir le wallpaper du téléphone",
                "Terminal Ubuntu",
                "Effacer la conversation",
                "À propos"
        };
        new AlertDialog.Builder(this)
                .setItems(items, (d, w) -> {
                    switch (w) {
                        case 0: showSettings(); break;
                        case 1: showModelPicker(); break;
                        case 2: checkEgressAndShow(); break;
                        case 3: setDeviceWallpaper(); break;
                        case 4: startActivity(new Intent(this, TerminalActivity.class)); break;
                        case 5: clearChat(); break;
                        default: showAbout(); break;
                    }
                })
                .show();
    }

    void clearChat() {
        msgs.clear();
        chatContainer.removeAllViews();
        liveMsg = null;
        updateRing();
        welcomeMessage();
    }

    void setDeviceWallpaper() {
        new Thread(() -> {
            try {
                Bitmap b = BitmapFactory.decodeResource(getResources(), R.drawable.wallpaper);
                WallpaperManager wm = WallpaperManager.getInstance(this);
                wm.setBitmap(b);
                runOnUiThread(() -> toast("Wallpaper appliqué"));
            } catch (Exception e) {
                runOnUiThread(() -> toast("Wallpaper: " + e.getClass().getSimpleName()));
            }
        }).start();
    }

    void showAbout() {
        new AlertDialog.Builder(this)
                .setTitle("NECK CRACK v1.0")
                .setMessage("Client OpenCode Zen keyless (" + OpenCodeClient.DEFAULT_BASE + ")\n"
                        + "Modèles free · streaming SSE · Thoughts repliables\n"
                        + "Terminal Ubuntu 24.04 (proot) intégré\n"
                        + "Wallpaper PixAI embarqué\n\n"
                        + "egress actuel : " + (egress == null ? "inconnu" : egress))
                .setPositiveButton("OK", null)
                .show();
    }

    void showSettings() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), dp(8));

        TextView lbase = new TextView(this); lbase.setText("Endpoint"); box.addView(lbase);
        EditText eBase = new EditText(this);
        eBase.setSingleLine(true);
        eBase.setText(baseUrl);
        eBase.setTextSize(13);
        box.addView(eBase);

        TextView lkey = new TextView(this); lkey.setText("Clé API (optionnelle, vide = gratuit)");
        lkey.setPadding(0, dp(10), 0, 0); box.addView(lkey);
        EditText eKey = new EditText(this);
        eKey.setSingleLine(true);
        eKey.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        eKey.setText(apiKey);
        eKey.setTextSize(13);
        box.addView(eKey);

        TextView lprompt = new TextView(this); lprompt.setText("System prompt");
        lprompt.setPadding(0, dp(10), 0, 0); box.addView(lprompt);
        EditText ePrompt = new EditText(this);
        ePrompt.setText(systemPrompt);
        ePrompt.setTextSize(13);
        ePrompt.setMinLines(2);
        ePrompt.setMaxLines(5);
        box.addView(ePrompt);

        TextView lalpha = new TextView(this); lalpha.setText("Opacité wallpaper (0–100)");
        lalpha.setPadding(0, dp(10), 0, 0); box.addView(lalpha);
        EditText eAlpha = new EditText(this);
        eAlpha.setSingleLine(true);
        eAlpha.setInputType(InputType.TYPE_CLASS_NUMBER);
        eAlpha.setText(String.valueOf(Math.round(wallpaperAlpha * 100)));
        eAlpha.setTextSize(13);
        box.addView(eAlpha);

        new AlertDialog.Builder(this)
                .setTitle("Réglages")
                .setView(box)
                .setPositiveButton("Enregistrer", (d, w) -> {
                    baseUrl = eBase.getText().toString().trim();
                    if (baseUrl.isEmpty()) baseUrl = OpenCodeClient.DEFAULT_BASE;
                    apiKey = eKey.getText().toString().trim();
                    systemPrompt = ePrompt.getText().toString();
                    try {
                        int a = Integer.parseInt(eAlpha.getText().toString().trim());
                        wallpaperAlpha = Math.max(0, Math.min(100, a)) / 100f;
                    } catch (Exception ignored) {}
                    prefs.edit()
                            .putString(K_BASE, baseUrl)
                            .putString(K_KEY, apiKey)
                            .putString(K_PROMPT, systemPrompt)
                            .putFloat(K_WALLPAPER_ALPHA, wallpaperAlpha)
                            .apply();
                    bgImage.setAlpha(wallpaperAlpha);
                    hideBanner();
                    toast("Réglages enregistrés");
                })
                .setNegativeButton("Annuler", null)
                .show();
    }

    // ---------------- attachments & mic ----------------

    void pickFile() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        try {
            startActivityForResult(i, REQ_FILE);
        } catch (Exception e) {
            toast("Pas de sélecteur de fichiers");
        }
    }

    void startSpeech() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC_PERM);
            return;
        }
        launchSpeech();
    }

    void launchSpeech() {
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toString());
        i.putExtra(RecognizerIntent.EXTRA_PROMPT, "Parle…");
        try {
            startActivityForResult(i, REQ_MIC_SPEECH);
        } catch (Exception e) {
            toast("Reconnaissance vocale indisponible");
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_MIC_PERM && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            launchSpeech();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null) return;
        if (requestCode == REQ_FILE) {
            Uri uri = data.getData();
            if (uri == null) return;
            new Thread(() -> {
                String name = "fichier";
                String content = null;
                try {
                    android.database.Cursor cur = getContentResolver().query(uri, null, null, null, null);
                    if (cur != null) {
                        if (cur.moveToFirst()) {
                            int idx = cur.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                            if (idx >= 0) name = cur.getString(idx);
                        }
                        cur.close();
                    }
                    InputStream is = getContentResolver().openInputStream(uri);
                    if (is != null) {
                        byte[] buf = new byte[65536];
                        int n = 0, r;
                        while (n < buf.length && (r = is.read(buf, n, buf.length - n)) > 0) n += r;
                        is.close();
                        boolean binary = false;
                        for (int i = 0; i < n; i++) { if (buf[i] == 0) { binary = true; break; } }
                        if (!binary) content = new String(buf, 0, n, StandardCharsets.UTF_8);
                    }
                } catch (Exception ignored) {}
                final String fname = name;
                final String fcontent = content;
                runOnUiThread(() -> {
                    if (fcontent != null) {
                        String cur = input.getText().toString();
                        input.setText((cur.isEmpty() ? "" : cur + "\n") + "[fichier: " + fname + "]\n" + fcontent);
                        input.setSelection(input.getText().length());
                    } else {
                        toast("Fichier binaire ou illisible : " + fname);
                    }
                });
            }).start();
        } else if (requestCode == REQ_MIC_SPEECH) {
            ArrayList<String> res = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (res != null && !res.isEmpty()) {
                String cur = input.getText().toString();
                input.setText(cur.isEmpty() ? res.get(0) : cur + " " + res.get(0));
                input.setSelection(input.getText().length());
            }
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (streaming.get()) {
            cancelled.set(true);
            HttpURLConnection c = connRef.get();
            if (c != null) try { c.disconnect(); } catch (Exception ignored) {}
        }
    }
}
