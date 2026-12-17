package me.help.betterlocalchat.handlers;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import net.md_5.bungee.api.ChatColor;
import net.md_5.bungee.api.chat.BaseComponent;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.mockito.ArgumentCaptor;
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
            assertEquals("0.3.1", plugin.getVersion());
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
        Clock clock = Clock.fixed(Instant.parse("2026-01-15T12:00:00Z"), ZoneOffset.UTC);
        try (var log = new ChatLogService(directory, Logger.getAnonymousLogger(), clock, 1024)) {
            log.append(ChatModes.STAFF, "One", "first\ncontinued");
            log.append(ChatModes.STAFF, "Two", "second");
        }
        var lines = Files.readAllLines(directory.resolve("staff-2026-01-15-1.log"));
        assertEquals(2, lines.size());
        assertTrue(lines.get(0).endsWith("One: first continued"));
        assertTrue(lines.get(1).endsWith("Two: second"));
    }

    @Test
    void logRotatesBySizeAndKeepsOnlyRecentDatedFiles() throws Exception {
        Files.writeString(directory.resolve("staff-2026-01-01-1.log"), "expired");
        Files.writeString(directory.resolve("staff-2026-01-02-1.log"), "retained");
        Files.writeString(directory.resolve("staff.log"), "legacy");
        Clock clock = Clock.fixed(Instant.parse("2026-01-15T12:00:00Z"), ZoneOffset.UTC);
        try (var log = new ChatLogService(directory, Logger.getAnonymousLogger(), clock, 35)) {
            log.append(ChatModes.STAFF, "One", "first");
            log.append(ChatModes.STAFF, "Two", "second");
        }
        assertFalse(Files.exists(directory.resolve("staff-2026-01-01-1.log")));
        assertEquals("retained", Files.readString(directory.resolve("staff-2026-01-02-1.log")));
        assertEquals("legacy", Files.readString(directory.resolve("staff.log")));
        assertTrue(Files.readString(directory.resolve("staff-2026-01-15-1.log")).contains("One: first"));
        assertTrue(Files.readString(directory.resolve("staff-2026-01-15-2.log")).contains("Two: second"));
    }

    @Test
    void localMessageFormattingCannotOverrideTheDistanceTint() {
        World world = mock(World.class);
        Player sender = mock(Player.class);
        Player recipient = mock(Player.class);
        Player.Spigot delivery = mock(Player.Spigot.class);
        when(sender.getName()).thenReturn("Sender");
        when(sender.getLocation()).thenReturn(new Location(world, 0, 0, 0));
        when(recipient.getWorld()).thenReturn(world);
        when(recipient.getLocation()).thenReturn(new Location(world, 90, 0, 0));
        when(recipient.spigot()).thenReturn(delivery);
        var formatter = new ChatFormatter(mock(Plugin.class));
        String text = ChatFormatter.messageText(ChatModes.LOCAL, "&c&#ff0000\u00a7fhello");
        formatter.prepareDelivery(sender, Set.of(recipient), "", text, "Hover", "/msg %player%", ChatModes.LOCAL, 100).run();

        var captured = ArgumentCaptor.forClass(BaseComponent.class);
        verify(delivery).sendMessage(captured.capture());
        var body = captured.getValue().getExtra().getLast();
        assertEquals("&c&#ff0000hello", body.toPlainText());
        assertEquals(ChatColor.DARK_GRAY, body.getColor());
    }

    @Test
    void discordRetryDelayUsesFractionalSeconds() {
        assertEquals(1251, DiscordWebhookService.retryMillis("1.2501"));
        assertEquals(-1, DiscordWebhookService.retryMillis("invalid"));
        assertEquals(-1, DiscordWebhookService.retryMillis("-1"));
    }

    @Test
    void mentionsMatchCompletePlayerNameTokens() {
        assertEquals(Set.of("hello", "alex", "alexander", "bob_2"), MentionService.namesIn("Hello @Alex, Alexander, Bob_2."));
        assertFalse(MentionService.namesIn("Alexander").contains("alex"));
    }
}
