package me.help.betterlocalchat.handlers;

import java.util.Collection;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import org.bukkit.Location;
import org.bukkit.entity.Player;

public final class ChannelService {
    private final PlayerStateService players;
    private final Map<ChatModes, String> quickPrefixes = new EnumMap<>(ChatModes.class);
    private final Set<String> disabledLocalWorlds;
    private final Set<String> disabledGlobalWorlds;
    private final int radius;
    private final long globalCooldownMillis;

    ChannelService(PlayerStateService players, Map<ChatModes, String> quickPrefixes,
                   Set<String> disabledLocalWorlds, Set<String> disabledGlobalWorlds, int radius, int globalCooldownSeconds) {
        this.players = players;
        this.quickPrefixes.putAll(quickPrefixes);
        this.disabledLocalWorlds = Set.copyOf(disabledLocalWorlds);
        this.disabledGlobalWorlds = Set.copyOf(disabledGlobalWorlds);
        this.radius = Math.max(0, radius);
        globalCooldownMillis = Math.max(0, globalCooldownSeconds) * 1000L;
    }

    record Message(ChatModes channel, String text) {}

    Message resolve(ChatModes current, String input) {
        ChatModes channel = current;
        String matched = "";
        for (ChatModes candidate : ChatModes.values()) {
            String prefix = quickPrefixes.getOrDefault(candidate, "");
            if (prefix.length() > matched.length() && input.length() > prefix.length() && input.startsWith(prefix)) {
                channel = candidate;
                matched = prefix;
            }
        }
        return new Message(channel, matched.isEmpty() ? input : input.substring(matched.length()).strip());
    }

    String rejection(Player sender, Message message, long now) {
        ChatModes channel = message.channel();
        if (!PermissionService.canUse(sender, channel)) {
            return "You do not have permission to use " + channel.displayName() + " chat.";
        }
        if (message.text().isBlank()) {
            return "Enter a chat message after the channel prefix.";
        }
        if ((channel == ChatModes.LOCAL && disabledLocalWorlds.contains(sender.getWorld().getName()))
                || (channel == ChatModes.GLOBAL && disabledGlobalWorlds.contains(sender.getWorld().getName()))) {
            return channel.displayName() + " chat is disabled in this world.";
        }
        if (channel == ChatModes.GLOBAL && globalCooldownMillis > 0 && !sender.hasPermission("chat.cooldown.bypass")) {
            long remaining = players.forPlayer(sender.getUniqueId()).nextGlobalMessageAt - now;
            if (remaining > 0) {
                return "Please wait " + ((remaining + 999) / 1000) + "s before chatting globally!";
            }
        }
        return null;
    }

    void recordAccepted(Player sender, ChatModes channel, long now) {
        if (channel == ChatModes.GLOBAL && globalCooldownMillis > 0 && !sender.hasPermission("chat.cooldown.bypass")) {
            players.forPlayer(sender.getUniqueId()).nextGlobalMessageAt = now + globalCooldownMillis;
        }
    }

    Set<Player> recipients(Player sender, ChatModes channel, Collection<Player> candidates) {
        Set<Player> recipients = new LinkedHashSet<>();
        Location origin = channel == ChatModes.LOCAL ? sender.getLocation() : null;
        for (Player recipient : candidates) {
            var state = players.forPlayer(recipient.getUniqueId());
            boolean spy = state.spy && recipient.hasPermission("chat.spy");
            boolean allowed = switch (channel) {
                case GLOBAL -> state.globalVisible && PermissionService.canUse(recipient, channel);
                case STAFF, DEVELOPER, GLOBALPLUS -> spy || PermissionService.canUse(recipient, channel);
                case LOCAL -> spy || (PermissionService.canUse(recipient, channel) &&
                        ((state.seeAllLocal && recipient.hasPermission("chat.seealllocal"))
                                || (origin.getWorld().equals(recipient.getWorld())
                                    && origin.distanceSquared(recipient.getLocation()) <= (double) radius * radius)));
            };
            if (allowed) {
                recipients.add(recipient);
            }
        }
        return recipients;
    }

    int radius() { return radius; }
}
