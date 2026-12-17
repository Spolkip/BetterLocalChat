package me.help.betterlocalchat.handlers;

import java.util.Locale;
import me.help.betterlocalchat.BetterLocalChat;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public final class CommandHandler implements CommandExecutor {
    private final BetterLocalChat plugin;
    private final ChatHandler chat;

    public CommandHandler(BetterLocalChat plugin, ChatHandler chat) {
        this.plugin = plugin;
        this.chat = chat;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String name = command.getName().toLowerCase(Locale.ROOT);
        if (name.equals("betterlocalchat")) {
            return manage(sender, args);
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Only players can use this command.");
            return true;
        }

        for (ChatModes channel : ChatModes.values()) {
            if (name.equals(channel.command())) {
                changeChannel(player, channel);
                return true;
            }
        }
        var state = chat.state(player);
        switch (name) {
            case "channels" -> {
                player.sendMessage(ChatColor.AQUA + "Available chat channels:");
                for (ChatModes channel : ChatModes.values()) {
                    if (PermissionService.canUse(player, channel)) {
                        player.sendMessage(ChatColor.GOLD + channel.displayName() + " (" + channel.alias() + ")");
                    }
                }
            }
            case "chatspy" -> {
                if (allowed(player, "chat.spy")) {
                    state.spy = !state.spy;
                    player.sendMessage(toggleMessage("Social Spy", state.spy));
                }
            }
            case "toggleglobalchat" -> {
                if (allowed(player, "chat.togglevisibility")) {
                    state.globalVisible = !state.globalVisible;
                    player.sendMessage(toggleMessage("Global chat visibility", state.globalVisible));
                }
            }
            case "togglelocalview" -> {
                if (allowed(player, "chat.seealllocal")) {
                    state.seeAllLocal = !state.seeAllLocal;
                    player.sendMessage(toggleMessage("All local chats", state.seeAllLocal));
                }
            }
            case "toggleglobalprefix" -> {
                if (allowed(player, "chat.toggleglobalprefix")) {
                    boolean enabled = !chat.isHandlingGlobalPrefix();
                    chat.setHandleGlobalPrefix(enabled);
                    player.sendMessage(toggleMessage("Global chat formatting", enabled));
                }
            }
            default -> { return false; }
        }
        return true;
    }

    private boolean manage(CommandSender sender, String[] args) {
        if (args.length == 0 || (args.length == 1 && args[0].equalsIgnoreCase("help"))) {
            sender.sendMessage(ChatColor.GOLD + "/channels");
            sender.sendMessage(ChatColor.YELLOW + "/l, /g, /sc, /dc, /gp");
            if (sender instanceof Player && sender.hasPermission("chat.custommention")) {
                sender.sendMessage(ChatColor.YELLOW + "/blc mentionsound <sound>");
            }
            if (sender.hasPermission("chat.reload")) {
                sender.sendMessage(ChatColor.YELLOW + "/blc reload");
            }
        } else if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            if (allowed(sender, "chat.reload")) {
                plugin.loadConfig();
                sender.sendMessage(ChatColor.GREEN + "BetterLocalChat configuration reloaded.");
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("mentionsound") && sender instanceof Player player) {
            if (allowed(player, "chat.custommention")) {
                if (chat.setMentionSound(player, args[1])) {
                    player.sendMessage(ChatColor.GREEN + "Mention sound updated.");
                } else {
                    player.sendMessage(ChatColor.RED + "Unknown sound. Try minecraft:entity.experience_orb.pickup.");
                }
            }
        } else {
            sender.sendMessage(ChatColor.RED + "Usage: /blc <help|reload|mentionsound <sound>>");
        }
        return true;
    }

    private void changeChannel(Player player, ChatModes channel) {
        if (!PermissionService.canUse(player, channel)) {
            player.sendMessage(ChatColor.RED + "You do not have permission to use " + channel.displayName() + " chat.");
            return;
        }
        var state = chat.state(player);
        if (state.channel == channel) {
            if (channel == ChatModes.LOCAL || channel == ChatModes.GLOBAL) {
                player.sendMessage(ChatColor.YELLOW + "You are already in " + channel.displayName() + " chat.");
            } else {
                ChatModes fallback = chat.fallback(player);
                if (fallback == null) {
                    player.sendMessage(ChatColor.RED + "You do not have permission to join Global or Local chat.");
                } else {
                    state.channel = fallback;
                    player.sendMessage(ChatColor.GREEN + "You returned to " + fallback.displayName() + " chat.");
                }
            }
        } else {
            state.channel = channel;
            player.sendMessage(ChatColor.GREEN + "You are now in " + channel.displayName() + " chat.");
        }
    }

    private static String toggleMessage(String name, boolean enabled) {
        return (enabled ? ChatColor.GREEN : ChatColor.YELLOW) + name + (enabled ? " enabled." : " disabled.");
    }

    private static boolean allowed(CommandSender sender, String permission) {
        if (sender.hasPermission(permission)) {
            return true;
        }
        sender.sendMessage(ChatColor.RED + "You do not have permission to use this command.");
        return false;
    }
}
