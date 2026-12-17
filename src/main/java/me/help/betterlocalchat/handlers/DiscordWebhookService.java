package me.help.betterlocalchat.handlers;

import com.google.gson.Gson;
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

    private static final Gson JSON = new Gson();
    private final BackgroundWork worker;
    private final Logger logger;

    DiscordWebhookService(Logger logger) {
        this.logger = logger;
        worker = new BackgroundWork("discord", 128, logger);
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
    }

    @Override
    public void close() {
        worker.close();
    }
}
