package me.help.betterlocalchat.handlers;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// Owned by the server thread. Persistent mention preferences live in the player's data container.
public final class PlayerStateService {
    private final Map<UUID, State> players = new HashMap<>();
    private final Map<UUID, Long> disconnectedCooldowns = new HashMap<>();

    State forPlayer(UUID uuid) {
        return players.computeIfAbsent(uuid, ignored -> {
            State state = new State();
            Long deadline = disconnectedCooldowns.remove(uuid);
            if (deadline != null) {
                state.nextGlobalMessageAt = deadline;
            }
            return state;
        });
    }

    void remove(UUID uuid, long now) {
        disconnectedCooldowns.values().removeIf(deadline -> deadline <= now);
        State state = players.remove(uuid);
        if (state != null && state.nextGlobalMessageAt > now) {
            disconnectedCooldowns.put(uuid, state.nextGlobalMessageAt);
        }
    }

    static final class State {
        ChatModes channel = ChatModes.LOCAL;
        boolean globalVisible = true;
        boolean seeAllLocal;
        boolean spy;
        long nextGlobalMessageAt;
    }
}
