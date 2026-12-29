package com.neckcrack.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

public final class OpenCodeClient {
    public static final String DEFAULT_BASE = "https://opencode.ai/zen/v1";

    public interface StreamListener {
        void onReasoning(String delta);
        void onContent(String delta);
        void onDone(String reason);
        void onError(int code, String retryAfter, String type, String message);
    }

    public static class ModelInfo {
        public String id = "";
        public String name = "";
        public boolean free = false;
        public int context = 200000;
    }

    public static class ModelsResult {
        public List<ModelInfo> models = new ArrayList<>();
        public int code = 0;
        public String error = null;
        public String retryAfter = null;
    }

    private OpenCodeClient() {}

    public static String normalizeBase(String base) {
        if (base == null || base.trim().isEmpty()) return DEFAULT_BASE;
        String b = base.trim();
        while (b.endsWith("/")) b = b.substring(0, b.length() - 1);
        if (b.endsWith("/chat/completions")) {
            b = b.substring(0, b.length() - "/chat/completions".length());
        } else if (b.endsWith("/models")) {
            b = b.substring(0, b.length() - "/models".length());
        } else if (b.endsWith("/chat")) {
            b = b.substring(0, b.length() - "/chat".length());
        }
        while (b.endsWith("/")) b = b.substring(0, b.length() - 1);
        return b.isEmpty() ? DEFAULT_BASE : b;
    }

    private static String trimBase(String base) {
        return normalizeBase(base);
    }

    private static HttpURLConnection connect(String url, String method, String apiKey, String body, int readTimeoutMs) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(15000);
        c.setReadTimeout(readTimeoutMs);
        c.setRequestProperty("Accept", "application/json");
        c.setRequestProperty("User-Agent", "NeckCrack/1.0 (Android)");
        if (apiKey != null && !apiKey.trim().isEmpty()) {
            c.setRequestProperty("Authorization", "Bearer " + apiKey.trim());
        }
        if (body != null) {
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            try (OutputStream os = c.getOutputStream()) {
                os.write(bytes);
            }
        }
        return c;
    }

    private static String readAll(InputStream is) throws Exception {
        if (is == null) return "";
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) sb.append(line).append('\n');
        }
        return sb.toString();
    }

    public static ModelsResult listModels(String base, String apiKey) {
        ModelsResult r = new ModelsResult();
        HttpURLConnection c = null;
        try {
            c = connect(trimBase(base) + "/models", "GET", apiKey, null, 20000);
            r.code = c.getResponseCode();
            r.retryAfter = c.getHeaderField("retry-after");
            InputStream is = r.code >= 400 ? c.getErrorStream() : c.getInputStream();
            String body = readAll(is);
            if (r.code != 200) {
                r.error = parseErrorMessage(body);
                return r;
            }
            JSONObject root = new JSONObject(body);
            JSONArray data = root.optJSONArray("data");
            if (data == null) return r;
            for (int i = 0; i < data.length(); i++) {
                JSONObject o = data.optJSONObject(i);
                if (o == null) continue;
                String type = o.optString("type", "chat");
                if (!type.equals("chat")) continue;
                ModelInfo m = new ModelInfo();
                m.id = o.optString("id", "");
                m.name = o.optString("name", m.id);

                if (o.has("isFree")) {
                    m.free = o.optBoolean("isFree", false);
                } else {
                    boolean hasCost = false;
                    double pin = 1.0;
                    double pout = 1.0;
                    JSONObject cost = o.optJSONObject("cost");
                    JSONObject text = cost != null ? cost.optJSONObject("text") : null;
                    JSONObject in = text != null ? text.optJSONObject("input") : null;
                    JSONObject out = text != null ? text.optJSONObject("output") : null;
                    if (in != null) { pin = in.optDouble("price", 1.0); hasCost = true; }
                    if (out != null) { pout = out.optDouble("price", 1.0); hasCost = true; }
                    if (hasCost) {
                        m.free = pin == 0.0 && pout == 0.0;
                    } else {
                        JSONObject pricing = o.optJSONObject("pricing");
                        if (pricing != null && (pricing.has("prompt") || pricing.has("completion"))) {
                            String pp = String.valueOf(pricing.opt("prompt"));
                            String pc = String.valueOf(pricing.opt("completion"));
                            m.free = ("0".equals(pp) || "0.0".equals(pp)) && ("0".equals(pc) || "0.0".equals(pc));
                        } else {
                            String access = o.optString("access_mode", "");
                            m.free = access.isEmpty() || access.contains("free");
                        }
                    }
                }

                JSONObject limit = o.optJSONObject("limit");
                if (limit != null && limit.has("context")) m.context = limit.optInt("context", 200000);
                else if (o.has("context_length")) m.context = o.optInt("context_length", 200000);
                JSONObject top = o.optJSONObject("top_provider");
                if (m.context <= 0 && top != null && top.has("context_length")) m.context = top.optInt("context_length", 200000);
                if (m.context <= 0) m.context = 200000;
                r.models.add(m);
            }
            return r;
        } catch (Exception e) {
            r.error = e.getClass().getSimpleName() + ": " + e.getMessage();
            return r;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static String parseErrorMessage(String body) {
        try {
            JSONObject o = new JSONObject(body);
            JSONObject e = o.optJSONObject("error");
            if (e != null) {
                String type = e.optString("type", "");
                String msg = e.optString("message", "");
                return type.isEmpty() ? msg : type + ": " + msg;
            }
            return o.optString("message", body);
        } catch (Exception ignored) {
            return body == null ? "" : body.trim();
        }
    }

    public static void streamChat(String base, String model, JSONArray messages, String apiKey,
                                  AtomicBoolean cancelled, AtomicReference<HttpURLConnection> connRef,
                                  StreamListener listener) {
        HttpURLConnection c = null;
        try {
            JSONObject req = new JSONObject();
            req.put("model", model);
            req.put("stream", true);
            req.put("messages", messages);
            c = connect(trimBase(base) + "/chat/completions", "POST", apiKey, req.toString(), 180000);
            if (connRef != null) connRef.set(c);
            int code = c.getResponseCode();
            if (code != 200) {
                String retryAfter = c.getHeaderField("retry-after");
                String body = readAll(c.getErrorStream());
                String type = "";
                String msg = body;
                try {
                    JSONObject o = new JSONObject(body);
                    JSONObject e = o.optJSONObject("error");
                    if (e != null) {
                        type = e.optString("type", "");
                        msg = e.optString("message", body);
                        if (retryAfter == null || retryAfter.trim().isEmpty()) {
                            int ra = e.optInt("retry_after", -1);
                            if (ra > 0) retryAfter = String.valueOf(ra);
                        }
                    }
                } catch (Exception ignored) {}
                if (cancelled == null || !cancelled.get()) listener.onError(code, retryAfter, type, msg);
                return;
            }
            try (BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                String doneReason = "eof";
                while ((line = br.readLine()) != null) {
                    if (cancelled != null && cancelled.get()) {
                        doneReason = "cancelled";
                        break;
                    }
                    if (!line.startsWith("data:")) continue;
                    String payload = line.substring(5).trim();
                    if (payload.isEmpty()) continue;
                    if (payload.equals("[DONE]")) {
                        doneReason = "stop";
                        break;
                    }
                    try {
                        JSONObject obj = new JSONObject(payload);
                        JSONArray choices = obj.optJSONArray("choices");
                        if (choices == null || choices.length() == 0) continue;
                        JSONObject ch = choices.optJSONObject(0);
                        if (ch == null) continue;
                        JSONObject delta = ch.optJSONObject("delta");
                        if (delta != null) {
                            String reasoning = delta.optString("reasoning_content", "");
                            if (reasoning.isEmpty()) reasoning = delta.optString("reasoning", "");
                            String content = delta.optString("content", "");
                            if (!reasoning.isEmpty()) listener.onReasoning(reasoning);
                            if (!content.isEmpty()) listener.onContent(content);
                        }
                        String fr = ch.optString("finish_reason", "");
                        if (fr != null && !fr.isEmpty() && !fr.equals("null")) doneReason = fr;
                    } catch (Exception ignored) {}
                }
                if (cancelled == null || !cancelled.get()) listener.onDone(doneReason);
            }
        } catch (Exception e) {
            if (cancelled == null || !cancelled.get()) {
                listener.onError(0, null, "network", e.getClass().getSimpleName() + ": " + e.getMessage());
            }
        } finally {
            if (c != null) c.disconnect();
            if (connRef != null) connRef.set(null);
        }
    }

    public static String checkEgress() {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL("https://www.cloudflare.com/cdn-cgi/trace").openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(10000);
            if (c.getResponseCode() != 200) return null;
            String body = readAll(c.getInputStream());
            String ip = "";
            String colo = "";
            for (String line : body.split("\n")) {
                if (line.startsWith("ip=")) ip = line.substring(3).trim();
                if (line.startsWith("colo=")) colo = line.substring(5).trim();
            }
            if (ip.isEmpty()) return null;
            return ip + " · " + colo;
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }
}
