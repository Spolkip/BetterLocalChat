package me.help.betterlocalchat.handlers;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.OutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.logging.Logger;
import javax.net.ssl.HttpsURLConnection;

class DiscordWebhookService implements AutoCloseable {
    private record AllowedMentions(List<String> parse) {}
    private record Payload(String username, String content, AllowedMentions allowed_mentions) {}

    private static final long MAX_RETRY_WAIT_MILLIS = 2_000;
    private static final Gson JSON = new Gson();
    private final BackgroundWork worker;
    private final Logger logger;

    DiscordWebhookService(Logger logger) {
        this.logger = logger;
        worker = new BackgroundWork("discord", 128, 5, logger);
    }

    static String jsonPayload(String sender, String text) {
        return JSON.toJson(new Payload(sender, text, new AllowedMentions(List.of())));
    }

    static URI endpoint(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        URI uri = URI.create(value.strip());
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null) {
            throw new IllegalArgumentException("Expected an HTTPS webhook URL");
        }
        return uri;
    }

    void send(URI endpoint, String sender, String text) {
        if (endpoint != null) {
            worker.submit(() -> post(endpoint, jsonPayload(sender, text)));
        }
    }

    private void post(URI endpoint, String payload) {
        long retryDelay = postOnce(endpoint, payload, true);
        if (retryDelay < 0) {
            return;
        }
        try {
            Thread.sleep(retryDelay);
            postOnce(endpoint, payload, false);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            logger.warning("Discord webhook retry interrupted during shutdown.");
        }
    }

    private long postOnce(URI endpoint, String payload, boolean canRetry) {
        HttpsURLConnection connection = null;
        try {
            connection = (HttpsURLConnection) endpoint.toURL().openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(4000);
            connection.setReadTimeout(5000);
            connection.setRequestMethod("POST");
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            connection.setRequestProperty("User-Agent", "BetterLocalChat (https://github.com/Spolkip/BetterLocalChat)");
            connection.setDoOutput(true);
            byte[] data = payload.getBytes(StandardCharsets.UTF_8);
            connection.setFixedLengthStreamingMode(data.length);
            try (OutputStream body = connection.getOutputStream()) {
                body.write(data);
            }
            int status = connection.getResponseCode();
            if (status == 429 && canRetry) {
                String retryAfter = connection.getHeaderField("Retry-After");
                long delay = retryMillis(retryAfter);
                if (delay < 0 && connection.getErrorStream() != null) {
                    try (var response = connection.getErrorStream()) {
                        var json = JsonParser.parseString(new String(response.readNBytes(2048), StandardCharsets.UTF_8));
                        if (json.isJsonObject() && json.getAsJsonObject().has("retry_after")) {
                            var value = json.getAsJsonObject().get("retry_after");
                            if (value.isJsonPrimitive()) {
                                delay = retryMillis(value.getAsString());
                            }
                        }
                    } catch (JsonParseException ignored) {
                        // An invalid response does not warrant a retry.
                    }
                }
                if (delay >= 0 && delay <= MAX_RETRY_WAIT_MILLIS) {
                    return delay;
                }
            }
            if (status < 200 || status >= 300) {
                logger.warning("Discord webhook returned HTTP " + status + ".");
            }
        } catch (IOException error) {
            // Exception messages can contain the webhook URL and its secret token.
            logger.warning("Discord webhook request failed (" + error.getClass().getSimpleName() + ").");
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
        return -1;
    }

    static long retryMillis(String value) {
        if (value != null) {
            try {
                double seconds = Double.parseDouble(value);
                if (Double.isFinite(seconds) && seconds >= 0) {
                    return (long) Math.ceil(seconds * 1000);
                }
            } catch (NumberFormatException ignored) {
                // Discord sends the wait as seconds, optionally with a fractional part.
            }
        }
        return -1;
    }

    @Override
    public void close() {
        worker.close();
    }
}
