package me.help.betterlocalchat.handlers;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.logging.Logger;
import me.help.betterlocalchat.BetterLocalChat;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.scheduler.BukkitScheduler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ChatHandlerTest {
    private final BetterLocalChat plugin = mock(BetterLocalChat.class);
    private final SoundCatalog sounds = mock(SoundCatalog.class);
    private final ChatFormatter formatter = mock(ChatFormatter.class);
    private final ChatLogService logs = mock(ChatLogService.class);
    private final DiscordWebhookService webhooks = mock(DiscordWebhookService.class);
    private final YamlConfiguration config = new YamlConfiguration();
    private final World world = mock(World.class);
    private ChatHandler chat;

    @BeforeEach
    void configure() {
        when(plugin.getName()).thenReturn("BetterLocalChat");
        when(plugin.getConfig()).thenReturn(config);
        when(world.getName()).thenReturn("example");
        when(formatter.formatTemplate(any(Player.class), anyString())).thenAnswer(call -> call.getArgument(1));
        when(formatter.prepareDelivery(any(), anySet(), anyString(), anyString(),
                anyString(), anyString(), any(), anyInt())).thenReturn(() -> {});
        when(sounds.resolve("ENTITY_EXPERIENCE_ORB_PICKUP")).thenReturn("minecraft:entity.experience_orb.pickup");
        config.set("discord-webhooks.staff", "https://example.invalid/staff");
        config.set("discord-webhooks.developer", "https://example.invalid/developer");
        config.set("discord-webhooks.globalplus", "https://example.invalid/premium");
        config.set("discord-webhooks.global", "https://example.invalid/global");
        config.set("local-chat-radius", 10);
        chat = new ChatHandler(plugin, sounds, formatter, logs, webhooks);
        chat.loadConfig();
    }

    private Player player(String name, double x, ChatModes... permissions) {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.getName()).thenReturn(name);
        when(player.getWorld()).thenReturn(world);
        when(player.getLocation()).thenReturn(new Location(world, x, 0, 0));
        when(player.isOnline()).thenReturn(true);
        when(player.getPersistentDataContainer()).thenReturn(mock(PersistentDataContainer.class));
        for (ChatModes permission : permissions) {
            when(player.hasPermission(permission.permission())).thenReturn(true);
        }
        return player;
    }

    @Test
    void quickPrefixesAndStaleRestrictedModesCannotBypassSenderPermission() {
        Player sender = player("Sender", 0, ChatModes.LOCAL, ChatModes.GLOBAL);
        Player staff = player("Staff", 0, ChatModes.STAFF, ChatModes.DEVELOPER, ChatModes.GLOBALPLUS);
        for (String message : List.of("@secret", "#secret", "$secret")) {
            var event = new AsyncPlayerChatEvent(true, sender, message, Set.of(staff));
            chat.handleChat(event);
            assertTrue(event.isCancelled());
        }
        for (ChatModes channel : List.of(ChatModes.STAFF, ChatModes.DEVELOPER, ChatModes.GLOBALPLUS)) {
            chat.state(sender).channel = channel;
            var event = new AsyncPlayerChatEvent(true, sender, "Staff", Set.of(staff));
            chat.handleChat(event);
            assertTrue(event.isCancelled());
        }
        verifyNoInteractions(formatter, logs, webhooks);
        verify(staff, never()).playSound(any(Location.class), anyString(), anyFloat(), anyFloat());
    }

    @Test
    void previouslyCancelledEventsHaveNoSideEffects() {
        Player sender = player("Staff", 0, ChatModes.STAFF);
        var event = new AsyncPlayerChatEvent(true, sender, "@secret", Set.of(sender));
        event.setCancelled(true);
        chat.handleChat(event);
        assertTrue(event.isCancelled());
        verifyNoInteractions(logs, webhooks, formatter);
    }

    @Test
    void nativeGlobalKeepsFormatAndOnlyRetainsAuthorizedOriginalRecipients() {
        Player sender = player("Sender", 0, ChatModes.GLOBAL);
        Player visible = player("Visible", 0, ChatModes.GLOBAL);
        Player hidden = player("Hidden", 0, ChatModes.GLOBAL);
        Player forbidden = player("Forbidden", 0);
        chat.state(hidden).globalVisible = false;
        var event = new AsyncPlayerChatEvent(true, sender, "!Hello Visible Hidden Forbidden",
                new LinkedHashSet<>(List.of(visible, hidden, forbidden)));
        event.setFormat("[Other] %s: %s");
        chat.handleChat(event);
        assertFalse(event.isCancelled());
        assertEquals("[Other] %s: %s", event.getFormat());
        assertEquals("Hello Visible Hidden Forbidden", event.getMessage());
        assertEquals(Set.of(visible), event.getRecipients());
        verifyNoInteractions(formatter);
        verify(visible).playSound(any(Location.class), eq("minecraft:entity.experience_orb.pickup"), eq(1f), eq(1f));
        verify(hidden, never()).playSound(any(Location.class), anyString(), anyFloat(), anyFloat());
        verify(forbidden, never()).playSound(any(Location.class), anyString(), anyFloat(), anyFloat());
        verify(logs).append(ChatModes.GLOBAL, "Sender", event.getMessage());
        verify(webhooks).send(any(), eq("Sender"), eq(event.getMessage()));
    }

    @Test
    void enabledGlobalFormattingDeliversOnceThroughThePlugin() {
        config.set("handle-global-chat-prefix", true);
        chat.loadConfig();
        Player sender = player("Sender", 0, ChatModes.GLOBAL);
        var event = new AsyncPlayerChatEvent(true, sender, "!formatted", Set.of(sender));
        chat.handleChat(event);
        assertTrue(event.isCancelled());
        verify(formatter).prepareDelivery(eq(sender), eq(Set.of(sender)), anyString(), eq("formatted"),
                anyString(), anyString(), eq(ChatModes.GLOBAL), eq(10));
        verify(logs).append(ChatModes.GLOBAL, "Sender", "formatted");
    }

    @Test
    void nativeGlobalFailsClosedWhenRecipientRestrictionsCannotBeApplied() {
        Player sender = player("Sender", 0, ChatModes.GLOBAL);
        Player hidden = player("Hidden", 0, ChatModes.GLOBAL);
        chat.state(hidden).globalVisible = false;
        var event = new AsyncPlayerChatEvent(true, sender, "!Hello", Set.of(hidden));
        chat.handleChat(event);
        assertTrue(event.isCancelled());
        verifyNoInteractions(formatter, logs, webhooks);
    }

    @Test
    void localMentionsAreOnlyPlayedForNearbyAuthorizedOriginalRecipients() {
        Player sender = player("Sender", 0, ChatModes.LOCAL);
        Player near = player("Near", 3, ChatModes.LOCAL);
        Player far = player("Far", 30, ChatModes.LOCAL);
        Player denied = player("Denied", 3);
        Player removedEarlier = player("RemovedEarlier", 3, ChatModes.LOCAL);
        var event = new AsyncPlayerChatEvent(true, sender, "Near Far Denied RemovedEarlier", Set.of(near, far, denied));
        chat.handleChat(event);
        assertTrue(event.isCancelled());
        verify(formatter).prepareDelivery(eq(sender), eq(Set.of(near)), anyString(), eq(event.getMessage()),
                anyString(), anyString(), eq(ChatModes.LOCAL), eq(10));
        verify(near).playSound(any(Location.class), eq("minecraft:entity.experience_orb.pickup"), eq(1f), eq(1f));
        for (Player excluded : List.of(far, denied, removedEarlier)) {
            verify(excluded, never()).playSound(any(Location.class), anyString(), anyFloat(), anyFloat());
        }
        verifyNoInteractions(webhooks);
    }

    @Test
    void globalWorldRestrictionSkipsAllDeliveryAndLogging() {
        config.set("disabled-global-chat-worlds", List.of("example"));
        chat.loadConfig();
        Player sender = player("Sender", 0, ChatModes.GLOBAL);
        var event = new AsyncPlayerChatEvent(true, sender, "!secret", Set.of(sender));
        chat.handleChat(event);
        assertTrue(event.isCancelled());
        verifyNoInteractions(formatter, logs, webhooks);
    }

    @Test
    void expiredCooldownIsDiscardedOnQuit() {
        var players = new PlayerStateService();
        UUID uuid = UUID.randomUUID();
        players.forPlayer(uuid).nextGlobalMessageAt = 100;
        players.remove(uuid, 100);
        assertEquals(0, players.forPlayer(uuid).nextGlobalMessageAt);
    }

    @Test
    void playerTextIsNotPassedToTheTemplateFormatter() {
        Player sender = player("Sender", 0, ChatModes.STAFF);
        var event = new AsyncPlayerChatEvent(true, sender, "@%example_secret%", Set.of(sender));
        chat.handleChat(event);
        verify(formatter, never()).formatTemplate(sender, "%example_secret%");
        verify(formatter).prepareDelivery(eq(sender), eq(Set.of(sender)), anyString(), eq("%example_secret%"),
                anyString(), anyString(), eq(ChatModes.STAFF), eq(10));
        verify(logs).append(ChatModes.STAFF, "Sender", "%example_secret%");
        verify(webhooks).send(any(), eq("Sender"), eq("%example_secret%"));
    }

    @Test
    void runningTaskCannotDeliverAfterTheAsyncWaitTimesOut() throws Exception {
        Player sender = player("Sender", 0, ChatModes.GLOBAL);
        config.set("handle-global-chat-prefix", true);
        chat.loadConfig();
        var event = new AsyncPlayerChatEvent(true, sender, "!message", Set.of(sender));
        var formattingStarted = new CountDownLatch(1);
        var resumeFormatting = new CountDownLatch(1);
        var formattingEnded = new CountDownLatch(1);
        Runnable deliver = mock(Runnable.class);
        when(formatter.prepareDelivery(eq(sender), anySet(), anyString(), anyString(),
                anyString(), anyString(), any(), anyInt())).thenAnswer(call -> {
            formattingStarted.countDown();
            assertTrue(resumeFormatting.await(3, TimeUnit.SECONDS));
            return deliver;
        });

        Server server = mock(Server.class);
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        when(plugin.getServer()).thenReturn(server);
        when(plugin.getLogger()).thenReturn(mock(Logger.class));
        when(server.getScheduler()).thenReturn(scheduler);
        when(scheduler.callSyncMethod(eq(plugin), org.mockito.ArgumentMatchers.<Callable<Void>>any())).thenAnswer(call -> {
            Callable<Void> route = call.getArgument(1);
            var task = new FutureTask<Void>(route) {
                @Override
                public Void get(long timeout, TimeUnit unit) throws InterruptedException, TimeoutException {
                    assertTrue(formattingStarted.await(3, TimeUnit.SECONDS));
                    throw new TimeoutException("Simulated async deadline");
                }
            };
            Thread.startVirtualThread(() -> {
                try {
                    task.run();
                } finally {
                    formattingEnded.countDown();
                }
            });
            return task;
        });

        try (var bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::isPrimaryThread).thenReturn(false);
            chat.onPlayerChat(event);
            assertTrue(event.isCancelled());
        } finally {
            resumeFormatting.countDown();
        }
        assertTrue(formattingEnded.await(3, TimeUnit.SECONDS));
        verifyNoInteractions(deliver);
        verifyNoInteractions(logs, webhooks);
        verify(sender, never()).playSound(any(Location.class), anyString(), anyFloat(), anyFloat());
        assertEquals(0, chat.state(sender).nextGlobalMessageAt);
    }

    @Test
    void quitClearsSessionState() {
        Player player = player("Staff", 0, ChatModes.STAFF);
        var state = chat.state(player);
        state.channel = ChatModes.STAFF;
        state.spy = true;
        state.globalVisible = false;
        state.seeAllLocal = true;
        state.nextGlobalMessageAt = Long.MAX_VALUE;
        chat.onQuit(new PlayerQuitEvent(player, ""));
        var cleared = chat.state(player);
        assertEquals(ChatModes.LOCAL, cleared.channel);
        assertFalse(cleared.spy);
        assertFalse(cleared.seeAllLocal);
        assertTrue(cleared.globalVisible);
        assertEquals(Long.MAX_VALUE, cleared.nextGlobalMessageAt);
    }
}
