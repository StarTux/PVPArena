package com.cavetale.pvparena;

import java.io.Serializable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Json serialized state of one match.  This is saved so that running
 * games can resume when the plugin is reloaded.
 */
public final class GameTag implements Serializable {
    protected GameState state = GameState.INIT;
    protected int gameTime = 0;
    protected boolean suddenDeath = false;
    protected boolean warmUp = false;
    protected int endTime = 0;
    protected String worldName = null;
    protected String buildWorldPath = null;
    protected int totalPlayers = 0;
    protected WinRule winRule = WinRule.LAST_SURVIVOR;
    protected SpecialRule specialRule = SpecialRule.NONE;
    protected Map<UUID, Gladiator> gladiators = new HashMap<>();
    protected boolean limitedLives = false;
    protected long shuffleCooldown; // epoch
    protected UUID moleUuid;
    protected boolean useSquads;
    protected List<Squad> squads;
}
