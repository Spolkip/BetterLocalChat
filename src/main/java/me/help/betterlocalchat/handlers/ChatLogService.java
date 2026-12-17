package me.help.betterlocalchat.handlers;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.logging.Logger;

class ChatLogService implements AutoCloseable {
    private static final DateTimeFormatter TIMESTAMP =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());
    private final Path directory;
    private final BackgroundWork worker;
    private final Logger logger;

    ChatLogService(Path directory, Logger logger) {
        this.directory = directory;
        this.logger = logger;
        worker = new BackgroundWork("chat-log", 512, logger);
    }

    void append(ChatModes channel, String sender, String text) {
        String line = "[" + TIMESTAMP.format(Instant.now()) + "] " + sender + ": "
                + text.replace('\r', ' ').replace('\n', ' ') + System.lineSeparator();
        worker.submit(() -> {
            try {
                Files.createDirectories(directory);
                Files.writeString(directory.resolve(channel.id() + ".log"), line,
                        StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (IOException error) {
                logger.warning("Unable to write the " + channel.id() + " chat log.");
            }
        });
    }

    @Override
    public void close() {
        worker.close();
    }
}
