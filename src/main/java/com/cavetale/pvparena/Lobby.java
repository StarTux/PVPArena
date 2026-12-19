package com.cavetale.pvparena;

import com.cavetale.core.event.hud.PlayerHudEvent;
import com.cavetale.core.event.hud.PlayerHudPriority;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import static com.cavetale.pvparena.Games.games;
import static com.cavetale.pvparena.PVPArenaPlugin.plugin;
import static net.kyori.adventure.text.Component.text;
import static net.kyori.adventure.text.format.NamedTextColor.*;

/**
 * The place for everyone who is not in a game.
 */
public final class Lobby {
    private final BossBar bossBar = BossBar.bossBar(text("PVPArena", RED), 0.0f, BossBar.Color.RED, BossBar.Overlay.PROGRESS);

    public World getWorld() {
        return Bukkit.getWorlds().get(0);
    }

    public boolean isInWorld(Entity entity) {
        return getWorld().equals(entity.getWorld());
    }

    public Location getSpawnLocation() {
        return Players.spread(getWorld().getSpawnLocation());
    }

    /**
     * Reset the player and make sure that they are in the lobby.
     */
    public void warp(Player player) {
        if (!isInWorld(player)) {
            Players.teleport(player, getWorld().getSpawnLocation());
        }
        Players.resetPlayer(player);
    }

    public void setStatus(Component status) {
        bossBar.name(status);
    }

    protected void onPlayerHud(PlayerHudEvent event) {
        event.bossbar(PlayerHudPriority.DEFAULT, bossBar);
        final List<Component> lines = new ArrayList<>();
        lines.add(PVPArenaPlugin.TITLE);
        if (games().isSpectator(event.getPlayer())) {
            lines.add(text("Spectating (/spec)", YELLOW));
        }
        lines.add(text("Preparing Game...", RED));
        if (plugin().saveTag.event) {
            lines.addAll(plugin().highscoreLines);
        }
        event.sidebar(PlayerHudPriority.HIGHEST, lines);
    }
}
