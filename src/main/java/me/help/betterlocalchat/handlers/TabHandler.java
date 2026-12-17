package me.help.betterlocalchat.handlers;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

public final class TabHandler implements TabCompleter {
    private final SoundCatalog sounds;

    public TabHandler(SoundCatalog sounds) {
        this.sounds = sounds;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!command.getName().equals("betterlocalchat")) {
            return List.of();
        }
        boolean canSetSound = sender instanceof Player && sender.hasPermission("chat.custommention");
        if (args.length == 1) {
            List<String> options = new ArrayList<>(List.of("help"));
            if (sender.hasPermission("chat.reload")) options.add("reload");
            if (canSetSound) options.add("mentionsound");
            String prefix = args[0].toLowerCase(Locale.ROOT);
            return options.stream().filter(option -> option.startsWith(prefix)).toList();
        }
        if (canSetSound && args.length == 2 && args[0].equalsIgnoreCase("mentionsound")) {
            return sounds.complete(args[1]);
        }
        return List.of();
    }
}
