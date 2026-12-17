package me.help.betterlocalchat.handlers;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.logging.Logger;
import org.bukkit.plugin.PluginDescriptionFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ChatOutputTest {
    @TempDir Path directory;

    @Test
    void descriptorDeclaresPermissionsAndOptionalDependencyWithResolvedVersion() throws Exception {
        try (var source = getClass().getResourceAsStream("/plugin.yml")) {
            assertNotNull(source);
            var plugin = new PluginDescriptionFile(source);
            assertEquals("0.3.0", plugin.getVersion());
            assertEquals(List.of("PlaceholderAPI"), plugin.getSoftDepend());
            var permissions = plugin.getPermissions().stream().map(permission -> permission.getName()).toList();
            for (ChatModes channel : ChatModes.values()) {
                assertTrue(permissions.contains(channel.permission()), channel.name());
            }
            assertTrue(permissions.containsAll(List.of("chat.reload", "chat.custommention", "chat.spy")));
        }
    }

    @Test
    void webhookJsonEscapesFieldsAndDisablesDiscordPings() {
        String sender = "Player\"One";
        String message = "Line 1\nLine 2\\ @everyone";
        var parsed = JsonParser.parseString(DiscordWebhookService.jsonPayload(sender, message)).getAsJsonObject();
        assertEquals(sender, parsed.get("username").getAsString());
        assertEquals(message, parsed.get("content").getAsString());
        assertTrue(parsed.getAsJsonObject("allowed_mentions").getAsJsonArray("parse").isEmpty());
        assertThrows(IllegalArgumentException.class, () -> DiscordWebhookService.endpoint("http://example.invalid"));
        assertNull(DiscordWebhookService.endpoint(""));
    }

    @Test
    void asynchronousLogPreservesOrderAndWritesOneLinePerMessage() throws Exception {
        try (var log = new ChatLogService(directory, Logger.getAnonymousLogger())) {
            log.append(ChatModes.STAFF, "One", "first\ncontinued");
            log.append(ChatModes.STAFF, "Two", "second");
        }
        var lines = Files.readAllLines(directory.resolve("staff.log"));
        assertEquals(2, lines.size());
        assertTrue(lines.get(0).endsWith("One: first continued"));
        assertTrue(lines.get(1).endsWith("Two: second"));
    }

    @Test
    void mentionsMatchCompletePlayerNameTokens() {
        assertEquals(Set.of("hello", "alex", "alexander", "bob_2"), MentionService.namesIn("Hello @Alex, Alexander, Bob_2."));
        assertFalse(MentionService.namesIn("Alexander").contains("alex"));
    }
}
