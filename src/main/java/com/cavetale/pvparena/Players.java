package com.cavetale.pvparena;

import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;
import org.bukkit.potion.PotionEffect;

/**
 * Player related utility functions.
 */
public final class Players {
    /**
     * Clear the inventory and return to the default state.
     */
    public static void resetPlayer(Player target) {
        target.getInventory().clear();
        target.setGameMode(GameMode.ADVENTURE);
        preparePlayer(target);
    }

    /**
     * Restore health and food, and remove all effects.
     */
    public static void preparePlayer(Player target) {
        target.setHealth(20.0);
        target.setFoodLevel(20);
        target.setSaturation(20f);
        target.setArrowsInBody(0);
        target.setInvisible(false);
        for (PotionEffect effect : target.getActivePotionEffects()) {
            target.removePotionEffect(effect.getType());
        }
    }

    public static Location spread(Location location) {
        final double r = 2.0;
        final ThreadLocalRandom random = ThreadLocalRandom.current();
        return location.add(r * random.nextDouble() - r * random.nextDouble(), 0.0, r * random.nextDouble() - r * random.nextDouble());
    }

    /**
     * Players with passengers cannot change worlds, so we eject them
     * first.
     */
    public static void teleport(Player player, Location location) {
        player.eject();
        player.teleport(spread(location), TeleportCause.PLUGIN);
    }

    private Players() { }
}
