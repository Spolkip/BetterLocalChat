package me.help.betterlocalchat.handlers;

import org.bukkit.permissions.Permissible;

public final class PermissionService {
    private PermissionService() {}

    public static boolean canUse(Permissible player, ChatModes channel) {
        return player.hasPermission(channel.permission());
    }
}
