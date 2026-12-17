package me.help.betterlocalchat.handlers;

import java.util.Locale;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.bukkit.ChatColor;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

final class MentionService {
    private static final Pattern USERNAME = Pattern.compile("[a-zA-Z0-9_]+");
    private final NamespacedKey soundKey;
    private final SoundCatalog sounds;

    MentionService(Plugin plugin, SoundCatalog sounds) {
        soundKey = new NamespacedKey(plugin, "mention_sound");
        this.sounds = sounds;
    }

    static Set<String> namesIn(String message) {
        return USERNAME.matcher(ChatColor.stripColor(message)).results().map(MatchResult::group)
                .map(name -> name.toLowerCase(Locale.ROOT)).collect(Collectors.toSet());
    }

    void notifyRecipients(Set<Player> recipients, String text, String defaultSound, float volume, float pitch) {
        if (defaultSound == null || recipients.isEmpty()) {
            return;
        }
        Set<String> names = namesIn(text);
        for (Player recipient : recipients) {
            if (names.contains(recipient.getName().toLowerCase(Locale.ROOT))) {
                String stored = recipient.getPersistentDataContainer().get(soundKey, PersistentDataType.STRING);
                String custom = sounds.resolve(stored);
                recipient.playSound(recipient.getLocation(), custom == null ? defaultSound : custom, volume, pitch);
            }
        }
    }

    void saveSound(Player player, String sound) {
        player.getPersistentDataContainer().set(soundKey, PersistentDataType.STRING, sound);
    }
}
