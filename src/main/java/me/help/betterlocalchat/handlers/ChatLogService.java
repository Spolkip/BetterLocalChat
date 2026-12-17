package me.help.betterlocalchat.handlers;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.EnumMap;
import java.util.Map;
import java.util.logging.Logger;
import java.util.regex.Pattern;

class ChatLogService implements AutoCloseable {
    private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final Pattern DATED_LOG = Pattern.compile(
            "(local|global|staff|developer|globalplus)-(\\d{4}-\\d{2}-\\d{2})-\\d+\\.log");
    private static final int RETENTION_DAYS = 14;
    private static final long FILE_LIMIT = 8 * 1024 * 1024;
    private final Path directory;
    private final BackgroundWork worker;
    private final Logger logger;
    private final Clock clock;
    private final long fileLimit;
    private final Map<ChatModes, Integer> segments = new EnumMap<>(ChatModes.class);
    private LocalDate currentDay;

    ChatLogService(Path directory, Logger logger) {
        this(directory, logger, Clock.systemDefaultZone(), FILE_LIMIT);
    }

    ChatLogService(Path directory, Logger logger, Clock clock, long fileLimit) {
        this.directory = directory;
        this.logger = logger;
        this.clock = clock;
        this.fileLimit = fileLimit;
        worker = new BackgroundWork("chat-log", 512, 5, logger);
    }

    void append(ChatModes channel, String sender, String text) {
        ZonedDateTime now = ZonedDateTime.now(clock);
        String line = "[" + TIMESTAMP.format(now) + "] " + sender + ": "
                + text.replace('\r', ' ').replace('\n', ' ') + System.lineSeparator();
        byte[] bytes = line.getBytes(StandardCharsets.UTF_8);
        worker.submit(() -> write(channel, now.toLocalDate(), bytes));
    }

    private void write(ChatModes channel, LocalDate day, byte[] bytes) {
        try {
            Files.createDirectories(directory);
            if (!day.equals(currentDay)) {
                prune(day);
                currentDay = day;
                segments.clear();
            }
            int segment = segments.getOrDefault(channel, 1);
            Path file = segmentPath(channel, day, segment);
            while (Files.exists(file) && (Files.exists(segmentPath(channel, day, segment + 1))
                    || (Files.size(file) > 0 && Files.size(file) + bytes.length > fileLimit))) {
                file = segmentPath(channel, day, ++segment);
            }
            Files.write(file, bytes, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            segments.put(channel, segment);
        } catch (IOException error) {
            logger.warning("Unable to write the " + channel.id() + " chat log.");
        }
    }

    private Path segmentPath(ChatModes channel, LocalDate day, int segment) {
        return directory.resolve(channel.id() + "-" + day + "-" + segment + ".log");
    }

    private void prune(LocalDate day) {
        String oldest = day.minusDays(RETENTION_DAYS - 1L).toString();
        try (var files = Files.newDirectoryStream(directory, "*.log")) {
            for (Path file : files) {
                var name = DATED_LOG.matcher(file.getFileName().toString());
                if (name.matches() && name.group(2).compareTo(oldest) < 0 && Files.isRegularFile(file)) {
                    Files.deleteIfExists(file);
                }
            }
        } catch (IOException error) {
            logger.warning("Unable to prune expired chat logs.");
        }
    }

    @Override
    public void close() {
        worker.close();
    }
}
