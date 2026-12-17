package me.help.betterlocalchat.handlers;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// Owned by the server thread. Persistent mention preferences live in the player's data container.
public final class PlayerStateService {
    private final Map<UUID, State> players = new HashMap<>();

    State forPlayer(UUID uuid) {
        return players.computeIfAbsent(uuid, ignored -> new State());
    }

    void remove(UUID uuid) {
        players.remove(uuid);
    }

    static final class State {
        ChatModes channel = ChatModes.LOCAL;
        boolean globalVisible = true;
        boolean seeAllLocal;
        boolean spy;
        long nextGlobalMessageAt;
    }
}
