package me.help.betterlocalchat;

import java.util.List;
import java.util.Objects;
import me.help.betterlocalchat.handlers.ChatHandler;
import me.help.betterlocalchat.handlers.CommandHandler;
import me.help.betterlocalchat.handlers.TabHandler;
import org.bukkit.plugin.java.JavaPlugin;

public final class BetterLocalChat extends JavaPlugin {
    private ChatHandler chat;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        chat = new ChatHandler(this);
        loadConfig();

        CommandHandler commands = new CommandHandler(this, chat);
        for (String name : List.of("global", "local", "toggleglobalchat", "toggleglobalprefix", "staffchat",
                "togglelocalview", "devchat", "globalplus", "chatspy", "channels", "betterlocalchat")) {
            Objects.requireNonNull(getCommand(name), "Missing command in plugin.yml: " + name).setExecutor(commands);
        }
        getCommand("betterlocalchat").setTabCompleter(new TabHandler(chat.sounds()));
        getServer().getPluginManager().registerEvents(chat, this);
    }

    @Override
    public void onDisable() {
        if (chat != null) {
            chat.close();
        }
    }

    public void loadConfig() {
        reloadConfig();
        chat.loadConfig();
    }
}
