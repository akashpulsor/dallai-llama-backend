package com.dalai.llama.postprod.service.cardvideo;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Records a web page in headless Chrome as timed JPEG frames, through the DevTools protocol's
 * screencast (a frame each time the page paints). The page tells us where the video starts and
 * when it is over through {@code window.__cardVideo} ({startEpochMs, totalMs, done}), set by the
 * card's autoplay on dalaillama.in (cardAutoplay.js).
 *
 * <p>The viewport is a phone (360 x 640 CSS px at 2x), so frames are 720 x 1280.
 */
@Slf4j
public class ChromeRecorder {

    static final int WIDTH = 360;
    static final int HEIGHT = 640;
    static final int SCALE = 2;

    /** One painted frame and when (epoch ms). */
    public record Frame(Path file, long epochMs) {}

    /** The frames, and the moment the card's own clock started. */
    public record Recording(List<Frame> frames, long startEpochMs) {}

    private final String chromePath;
    private final ObjectMapper json = new ObjectMapper();

    public ChromeRecorder(String chromePath) {
        this.chromePath = chromePath;
    }

    public Recording record(String pageUrl, Path workDir, Duration max) throws Exception {
        Path profile = Files.createDirectories(workDir.resolve("chrome"));
        Path frameDir = Files.createDirectories(workDir.resolve("frames"));
        Process chrome = new ProcessBuilder(chromePath, "--headless=new", "--no-sandbox", "--disable-gpu",
                "--disable-dev-shm-usage", "--hide-scrollbars", "--mute-audio", "--no-first-run",
                "--remote-debugging-port=0", "--user-data-dir=" + profile, "--window-size=" + WIDTH + "," + HEIGHT,
                "about:blank").redirectErrorStream(true).redirectOutput(workDir.resolve("chrome.log").toFile()).start();
        try (Cdp cdp = Cdp.connect(pageSocket(profile), json)) {
            List<Frame> frames = new ArrayList<>();
            AtomicInteger n = new AtomicInteger();
            cdp.onEvent("Page.screencastFrame", params -> {
                int i = n.incrementAndGet();
                Path file = frameDir.resolve("f%05d.jpg".formatted(i));
                try {
                    Files.write(file, Base64.getDecoder().decode(params.path("data").asText()));
                    long at = Math.round(params.path("metadata").path("timestamp").asDouble() * 1000);
                    synchronized (frames) {
                        frames.add(new Frame(file, at));
                    }
                } catch (IOException e) {
                    log.warn("card_video.frame_write_failed {}", file, e);
                }
                cdp.send("Page.screencastFrameAck", Map.of("sessionId", params.path("sessionId").asInt()));
            });
            cdp.call("Page.enable", Map.of());
            cdp.call("Emulation.setDeviceMetricsOverride", Map.of("width", WIDTH, "height", HEIGHT,
                    "deviceScaleFactor", SCALE, "mobile", true));
            cdp.call("Page.startScreencast", Map.of("format", "jpeg", "quality", 82,
                    "maxWidth", WIDTH * SCALE, "maxHeight", HEIGHT * SCALE, "everyNthFrame", 1));
            cdp.call("Page.navigate", Map.of("url", pageUrl));

            long deadline = System.currentTimeMillis() + max.toMillis();
            long start = 0;
            String last = "";
            while (System.currentTimeMillis() < deadline) {
                Thread.sleep(500);
                JsonNode reply = cdp.call("Runtime.evaluate", Map.of("expression",
                        "JSON.stringify({v: window.__cardVideo || null, at: location.href, ready: document.readyState})", "returnByValue", true));
                last = reply.toString();
                JsonNode page = json.readTree(reply.path("result").path("value").asText("{}"));
                JsonNode state = page.path("v");
                if (state.isNull() || state.isMissingNode()) continue;
                JsonNode s = state;
                start = s.path("startEpochMs").asLong();
                if (s.path("done").asBoolean()) break;
            }
            cdp.call("Page.stopScreencast", Map.of());
            if (start == 0) throw new IllegalStateException("The card page never started playing; last seen " + last.substring(0, Math.min(400, last.length())));
            if (System.currentTimeMillis() >= deadline) throw new IllegalStateException("The card did not finish playing in " + max.toSeconds() + "s");
            synchronized (frames) {
                return new Recording(List.copyOf(frames), start);
            }
        } finally {
            chrome.destroy();
            if (!chrome.waitFor(5, TimeUnit.SECONDS)) chrome.destroyForcibly();
        }
    }

    /** Chrome writes its DevTools port to DevToolsActivePort in the profile; the page target's socket is listed on it. */
    private String pageSocket(Path profile) throws Exception {
        Path portFile = profile.resolve("DevToolsActivePort");
        for (int i = 0; i < 100 && !Files.exists(portFile); i++) Thread.sleep(100);
        if (!Files.exists(portFile)) throw new IllegalStateException("Chrome did not start");
        String port = Files.readAllLines(portFile).get(0).trim();
        HttpClient http = HttpClient.newHttpClient();
        for (int i = 0; i < 50; i++) {
            String body = http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/json/list")).build(),
                    HttpResponse.BodyHandlers.ofString()).body();
            for (JsonNode t : json.readTree(body)) {
                if ("page".equals(t.path("type").asText())) return t.path("webSocketDebuggerUrl").asText();
            }
            Thread.sleep(100);
        }
        throw new IllegalStateException("Chrome has no page to record");
    }

    /** Just enough of the DevTools protocol: calls with replies, and events by name. */
    static final class Cdp implements WebSocket.Listener, AutoCloseable {
        private final ObjectMapper json;
        private final Map<Integer, CompletableFuture<JsonNode>> pending = new ConcurrentHashMap<>();
        private final Map<String, java.util.function.Consumer<JsonNode>> handlers = new ConcurrentHashMap<>();
        private final AtomicInteger ids = new AtomicInteger();
        private final StringBuilder partial = new StringBuilder();
        private WebSocket socket;
        private CompletableFuture<WebSocket> lastSend = CompletableFuture.completedFuture(null);

        private Cdp(ObjectMapper json) {
            this.json = json;
        }

        static Cdp connect(String url, ObjectMapper json) {
            Cdp cdp = new Cdp(json);
            cdp.socket = HttpClient.newHttpClient().newWebSocketBuilder().buildAsync(URI.create(url), cdp).join();
            return cdp;
        }

        void onEvent(String method, java.util.function.Consumer<JsonNode> handler) {
            handlers.put(method, handler);
        }

        JsonNode call(String method, Map<String, Object> params) throws Exception {
            return send(method, params).get(30, TimeUnit.SECONDS);
        }

        CompletableFuture<JsonNode> send(String method, Map<String, Object> params) {
            int id = ids.incrementAndGet();
            CompletableFuture<JsonNode> reply = new CompletableFuture<>();
            pending.put(id, reply);
            ObjectNode msg = json.createObjectNode().put("id", id).put("method", method);
            msg.set("params", json.valueToTree(params));
            String text = msg.toString();
            synchronized (this) { // one send at a time, as java.net.http requires
                lastSend = lastSend.thenCompose(ignored -> socket.sendText(text, true)).exceptionally(e -> {
                    reply.completeExceptionally(e);
                    return socket;
                });
            }
            return reply;
        }

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            partial.append(data);
            if (last) {
                String text = partial.toString();
                partial.setLength(0);
                try {
                    JsonNode msg = json.readTree(text);
                    if (msg.has("id")) {
                        CompletableFuture<JsonNode> reply = pending.remove(msg.get("id").asInt());
                        if (reply != null) reply.complete(msg.path("result"));
                    } else {
                        var handler = handlers.get(msg.path("method").asText());
                        if (handler != null) handler.accept(msg.path("params"));
                    }
                } catch (Exception e) {
                    log.warn("card_video.cdp_message_unreadable", e);
                }
            }
            webSocket.request(1);
            return null;
        }

        @Override
        public void close() {
            try {
                socket.sendClose(WebSocket.NORMAL_CLOSURE, "").get(2, TimeUnit.SECONDS);
            } catch (Exception ignored) {
                socket.abort();
            }
        }
    }
}
