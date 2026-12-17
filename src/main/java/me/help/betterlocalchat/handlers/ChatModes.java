package me.help.betterlocalchat.handlers;

import java.util.Locale;

public enum ChatModes {
    GLOBAL("global", "Global", "/g", "chat.global", "!", "&7[Global]&r "),
    LOCAL("local", "Local", "/l", "chat.local", "", "&7[Local]&r "),
    STAFF("staff", "Staff", "/sc", "chat.staff", "@", "&c[Staff]&r "),
    DEVELOPER("devchat", "Developer", "/dc", "chat.developer", "#", "&b[Dev]&r "),
    GLOBALPLUS("globalplus", "GlobalPlus", "/gp", "chat.paid", "$", "&d[GlobalPlus]&r ");

    private final String command;
    private final String displayName;
    private final String alias;
    private final String permission;
    private final String quickPrefix;
    private final String chatPrefix;

    ChatModes(String command, String displayName, String alias, String permission, String quickPrefix, String chatPrefix) {
        this.command = command;
        this.displayName = displayName;
        this.alias = alias;
        this.permission = permission;
        this.quickPrefix = quickPrefix;
        this.chatPrefix = chatPrefix;
    }

    public String id() { return name().toLowerCase(Locale.ROOT); }
    public String command() { return command; }
    public String displayName() { return displayName; }
    public String alias() { return alias; }
    public String permission() { return permission; }
    public String defaultQuickPrefix() { return quickPrefix; }
    public String defaultChatPrefix() { return chatPrefix; }
}
