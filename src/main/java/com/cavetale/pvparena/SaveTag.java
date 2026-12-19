package com.cavetale.pvparena;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Json serialized settings and scores, which outlive any single
 * match.
 */
public final class SaveTag implements Serializable {
    protected boolean event = false;
    protected boolean pause = false;
    protected boolean debug = false;
    protected Map<UUID, Integer> scores = new HashMap<>();
    // Only up to date while saving and loading, see Games.
    protected List<GameTag> games = new ArrayList<>();

    protected int getScore(UUID uuid) {
        return scores.getOrDefault(uuid, 0);
    }

    public void addScore(UUID uuid, int score) {
        scores.put(uuid, Math.max(0, getScore(uuid) + score));
    }
}
