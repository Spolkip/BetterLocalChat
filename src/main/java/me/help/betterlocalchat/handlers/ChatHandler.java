package me.help.betterlocalchat.handlers;

import java.net.URI;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.logging.Level;
import me.help.betterlocalchat.BetterLocalChat;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;

public final class ChatHandler implements Listener, AutoCloseable {
    private static final long CHAT_TIMEOUT_SECONDS = 5;
    private final BetterLocalChat plugin;
    private final PlayerStateService players = new PlayerStateService();
    private final ChatFormatter formatter;
    private final SoundCatalog sounds;
    private final MentionService mentions;
    private final ChatLogService logs;
    private final DiscordWebhookService webhooks;
    private final Map<ChatModes, String> chatPrefixes = new EnumMap<>(ChatModes.class);
    private final Map<ChatModes, URI> webhookEndpoints = new EnumMap<>(ChatModes.class);

    private ChannelService channels;
    private boolean handleGlobalPrefix;
    private boolean returnToGlobalOnLeave;
    private boolean loggingEnabled;
    private String hover;
    private String clickCommand;
    private String mentionSound;
    private float mentionVolume;
    private float mentionPitch;

    public ChatHandler(BetterLocalChat plugin) {
        this(plugin, new SoundCatalog(), new ChatFormatter(plugin),
                new ChatLogService(plugin.getDataFolder().toPath().resolve("logs"), plugin.getLogger()),
                new DiscordWebhookService(plugin.getLogger()));
    }

    ChatHandler(BetterLocalChat plugin, SoundCatalog sounds, ChatFormatter formatter,
                ChatLogService logs, DiscordWebhookService webhooks) {
        this.plugin = plugin;
        this.sounds = sounds;
        this.formatter = formatter;
        this.logs = logs;
        this.webhooks = webhooks;
        mentions = new MentionService(plugin, sounds);
    }

    public void loadConfig() {
        var config = plugin.getConfig();
        Map<ChatModes, String> quickPrefixes = new EnumMap<>(ChatModes.class);
        webhookEndpoints.clear();
        for (ChatModes channel : ChatModes.values()) {
            String id = channel.id();
            String quickDefault = channel == ChatModes.GLOBAL
                    ? config.getString("quick-chat-prefix", channel.defaultQuickPrefix()) : channel.defaultQuickPrefix();
            quickPrefixes.put(channel, config.getString("quick-prefixes." + id, quickDefault));
            chatPrefixes.put(channel, config.getString(id + "-chat-prefix", channel.defaultChatPrefix()));
            if (channel != ChatModes.LOCAL) {
                try {
                    URI endpoint = DiscordWebhookService.endpoint(config.getString("discord-webhooks." + id));
                    if (endpoint != null) {
                        webhookEndpoints.put(channel, endpoint);
                    }
                } catch (IllegalArgumentException error) {
                    plugin.getLogger().warning("Ignoring invalid HTTPS webhook for " + id + " chat.");
                }
            }
        }
        channels = new ChannelService(players, quickPrefixes,
                Set.copyOf(config.getStringList("disabled-local-chat-worlds")),
                Set.copyOf(config.getStringList("disabled-global-chat-worlds")),
                config.getInt("local-chat-radius", 100), config.getInt("global-chat-cooldown", 3));
        handleGlobalPrefix = config.getBoolean("handle-global-chat-prefix", false);
        returnToGlobalOnLeave = config.getBoolean("return-to-global-on-leave-staffchat", true);
        loggingEnabled = config.getBoolean("log-chat", true);
        hover = config.getString("hover-text", "&6Click to message %player%!");
        clickCommand = config.getString("click-command", "/msg %player% ");
        mentionSound = sounds.resolve(config.getString("mention-sound", "ENTITY_EXPERIENCE_ORB_PICKUP"));
        mentionVolume = (float) Math.max(0, config.getDouble("mention-volume", 1.0));
        mentionPitch = (float) Math.clamp(config.getDouble("mention-pitch", 1.0), 0.0, 2.0);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerChat(AsyncPlayerChatEvent event) {
        if (Bukkit.isPrimaryThread()) {
            handleChat(event);
            return;
        }

        // Wait for the routing decision before the server may broadcast the original event.
        ChatDecision decision = new ChatDecision(event, TimeUnit.SECONDS.toNanos(CHAT_TIMEOUT_SECONDS));
        Future<Void> task = null;
        try {
            task = plugin.getServer().getScheduler().callSyncMethod(plugin, () -> {
                handleChat(decision);
                return null;
            });
            task.get(CHAT_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException error) {
            decision.cancel();
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException | RuntimeException error) {
            decision.cancel();
            plugin.getLogger().log(Level.WARNING, "Could not safely route a chat message.", error);
        } finally {
            if (task != null && !task.isDone()) {
                task.cancel(false);
            }
        }
    }

    void handleChat(AsyncPlayerChatEvent event) {
        handleChat(new ChatDecision(event, 0));
    }

    private void handleChat(ChatDecision decision) {
        if (decision.finished()) {
            return;
        }
        AsyncPlayerChatEvent event = decision.event;
        Player sender = event.getPlayer();
        if (!sender.isOnline()) {
            decision.cancel();
            return;
        }
        long now = System.currentTimeMillis();
        ChannelService.Message message = channels.resolve(state(sender).channel, decision.input);
        String rejection = channels.rejection(sender, message, now);
        if (rejection != null) {
            if (decision.claimManaged()) {
                sender.sendMessage(ChatColor.RED + rejection);
            }
            return;
        }

        ChatModes channel = message.channel();
        Set<Player> candidates = decision.recipients();
        if (candidates == null) {
            return;
        }
        Set<Player> recipients = channels.recipients(sender, channel, candidates);
        String deliveredText;
        if (channel == ChatModes.GLOBAL && !handleGlobalPrefix) {
            try {
                if (!decision.allowNative(message.text(), candidates.size(), recipients)) {
                    return;
                }
            } catch (UnsupportedOperationException error) {
                sender.sendMessage(ChatColor.RED + "The server chat formatter did not allow safe recipient filtering.");
                return;
            }
            deliveredText = message.text();
        } else {
            deliveredText = ChatFormatter.messageText(channel, message.text());
            String prefix = formatter.formatTemplate(sender, chatPrefixes.get(channel));
            String hoverText = formatter.formatTemplate(sender, hover.replace("%player%", sender.getName()));
            Runnable deliver = formatter.prepareDelivery(
                    sender, recipients, prefix, deliveredText, hoverText, clickCommand, channel, channels.radius());
            if (!decision.claimManaged()) {
                return;
            }
            deliver.run();
        }
        channels.recordAccepted(sender, channel, System.currentTimeMillis());
        mentions.notifyRecipients(recipients, deliveredText, mentionSound, mentionVolume, mentionPitch);

        String plain = ChatColor.stripColor(deliveredText);
        if (loggingEnabled) {
            logs.append(channel, sender.getName(), plain);
        }
        URI webhook = webhookEndpoints.get(channel);
        if (webhook != null) {
            webhooks.send(webhook, sender.getName(), plain);
        }
    }

    // Only the event decision is synchronized. No formatter hooks or delivery run under this lock.
    private static final class ChatDecision {
        private final AsyncPlayerChatEvent event;
        private final String input;
        private final long started = System.nanoTime();
        private final long timeoutNanos;
        private boolean decided;

        private ChatDecision(AsyncPlayerChatEvent event, long timeoutNanos) {
            this.event = event;
            this.input = event.getMessage();
            this.timeoutNanos = timeoutNanos;
            decided = event.isCancelled();
        }

        synchronized boolean finished() {
            if (timeoutNanos > 0 && System.nanoTime() - started >= timeoutNanos) {
                cancel();
            }
            return decided;
        }

        synchronized Set<Player> recipients() {
            return finished() ? null : new LinkedHashSet<>(event.getRecipients());
        }

        synchronized boolean cancel() {
            if (decided) {
                return false;
            }
            decided = true;
            event.setCancelled(true);
            return true;
        }

        synchronized boolean claimManaged() {
            return !finished() && cancel();
        }

        synchronized boolean allowNative(String message, int candidateCount, Set<Player> recipients) {
            if (finished()) {
                return false;
            }
            try {
                if (candidateCount != recipients.size()) {
                    event.getRecipients().retainAll(recipients);
                }
                if (!message.equals(input)) {
                    event.setMessage(message);
                }
                decided = true;
                return true;
            } catch (UnsupportedOperationException error) {
                cancel();
                throw error;
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        players.remove(event.getPlayer().getUniqueId(), System.currentTimeMillis());
    }

    PlayerStateService.State state(Player player) {
        return players.forPlayer(player.getUniqueId());
    }

    ChatModes fallback(Player player) {
        ChatModes preferred = returnToGlobalOnLeave ? ChatModes.GLOBAL : ChatModes.LOCAL;
        if (PermissionService.canUse(player, preferred)) {
            return preferred;
        }
        ChatModes other = preferred == ChatModes.GLOBAL ? ChatModes.LOCAL : ChatModes.GLOBAL;
        return PermissionService.canUse(player, other) ? other : null;
    }

    boolean isHandlingGlobalPrefix() {
        return handleGlobalPrefix;
    }

    void setHandleGlobalPrefix(boolean enabled) {
        handleGlobalPrefix = enabled;
        plugin.getConfig().set("handle-global-chat-prefix", enabled);
        plugin.saveConfig();
    }

    boolean setMentionSound(Player player, String argument) {
        String sound = sounds.resolve(argument);
        if (sound == null) {
            return false;
        }
        mentions.saveSound(player, sound);
        player.playSound(player.getLocation(), sound, 1.0f, 1.0f);
        return true;
    }

    public SoundCatalog sounds() {
        return sounds;
    }

    @Override
    public void close() {
        logs.close();
        webhooks.close();
    }
}
