package me.help.betterlocalchat.handlers;

import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import me.clip.placeholderapi.PlaceholderAPI;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.chat.hover.content.Text;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

final class ChatFormatter {
    private static final Pattern HEX = Pattern.compile("&#([A-Fa-f0-9]{6})");
    private final Plugin plugin;

    ChatFormatter(Plugin plugin) {
        this.plugin = plugin;
    }

    private static String legacyHex(MatchResult match) {
        StringBuilder code = new StringBuilder("§x");
        for (char digit : match.group(1).toCharArray()) {
            code.append('§').append(digit);
        }
        return code.toString();
    }

    static String colors(String text) {
        return ChatColor.translateAlternateColorCodes('&', HEX.matcher(text).replaceAll(ChatFormatter::legacyHex));
    }

    String format(Player player, String text) {
        if (text.indexOf('%') >= 0 && plugin.getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            text = PlaceholderAPI.setPlaceholders(player, text);
        }
        return colors(text);
    }

    void send(Player sender, Set<Player> recipients, String prefix, String text,
              String hover, String command, ChatModes channel, int radius) {
        TextComponent player = new TextComponent(sender.getName());
        player.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                new Text(TextComponent.fromLegacyText(format(sender, hover.replace("%player%", sender.getName()))))));
        player.setClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, command.replace("%player%", sender.getName())));
        Location origin = channel == ChatModes.LOCAL ? sender.getLocation() : null;
        for (Player recipient : recipients) {
            String tint = "§f";
            if (origin != null) {
                if (!origin.getWorld().equals(recipient.getWorld())) {
                    tint = "§7";
                } else {
                    double distance = origin.distance(recipient.getLocation());
                    tint = distance <= radius / 3.0 ? "§f" : distance <= radius * 2.0 / 3.0 ? "§7" : "§8";
                }
            }

            TextComponent line = new TextComponent();
            for (var component : TextComponent.fromLegacyText(prefix)) {
                line.addExtra(component);
            }
            line.addExtra(player.duplicate());
            line.addExtra(new TextComponent(": "));
            for (var component : TextComponent.fromLegacyText(tint + text)) {
                line.addExtra(component);
            }
            recipient.spigot().sendMessage(line);
        }
    }
}
