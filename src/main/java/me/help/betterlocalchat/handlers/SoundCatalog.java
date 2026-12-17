package me.help.betterlocalchat.handlers;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.bukkit.Bukkit;
import org.bukkit.Keyed;
import org.bukkit.Registry;
import org.bukkit.Sound;

public final class SoundCatalog {
    private final Map<String, String> aliases = new LinkedHashMap<>();
    private final List<String> keys;

    public SoundCatalog() {
        Registry<Sound> registry = Bukkit.getRegistry(Sound.class);
        // Spigot's older registry lookup can return null for sounds.
        Iterable<Sound> sounds = registry == null ? legacySounds() : registry;
        for (Sound sound : sounds) {
            // Keyed's invocation is stable across the change from an enum to an interface.
            var key = ((Keyed) sound).getKey();
            String canonical = key.toString();
            aliases.put(canonical, canonical);
            if ("minecraft".equals(key.getNamespace())) {
                aliases.put(key.getKey(), canonical);
                aliases.put(key.getKey().replace('.', '_'), canonical);
            }
        }
        keys = aliases.values().stream().distinct().sorted().toList();
    }

    private static List<Sound> legacySounds() {
        try {
            return List.of((Sound[]) Sound.class.getMethod("values").invoke(null));
        } catch (ReflectiveOperationException error) {
            return List.of();
        }
    }

    public String resolve(String raw) {
        return raw == null ? null : aliases.get(raw.strip().toLowerCase(Locale.ROOT));
    }

    public List<String> complete(String raw) {
        String prefix = raw.toLowerCase(Locale.ROOT);
        return keys.stream().filter(key -> key.startsWith(prefix) || key.substring(key.indexOf(':') + 1).startsWith(prefix))
                .limit(40).toList();
    }
}
