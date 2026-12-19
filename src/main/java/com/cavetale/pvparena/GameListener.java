package com.cavetale.pvparena;

import com.cavetale.core.event.hud.PlayerHudEvent;
import com.cavetale.core.event.player.PlayerTeamQuery;
import com.destroystokyo.paper.event.player.PlayerLaunchProjectileEvent;
import io.papermc.paper.event.player.AsyncPlayerSpawnLocationEvent;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.Leaves;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Hanging;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.LeavesDecayEvent;
import org.bukkit.event.entity.AreaEffectCloudApplyEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.IllegalPluginAccessException;
import static com.cavetale.pvparena.Games.games;
import static com.cavetale.pvparena.PVPArenaPlugin.plugin;

/**
 * Pass each event on to the game it belongs to.  Rules which apply
 * everywhere, including the lobby, are dealt with right here.
 */
public final class GameListener implements Listener {
    public void enable() {
        Bukkit.getPluginManager().registerEvents(this, plugin());
    }

    /**
     * Death messages are only sent to the world they happened in.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    private void onPlayerDeath(PlayerDeathEvent event) {
        final World world = event.getEntity().getWorld();
        final Component message = event.deathMessage();
        if (message != null) {
            for (Player target : world.getPlayers()) {
                target.sendActionBar(message);
                target.sendMessage(message);
            }
        }
        event.deathMessage(null);
        event.getDrops().clear();
        games().apply(world, game -> game.onPlayerDeath(event));
    }

    @EventHandler
    private void onPlayerHud(PlayerHudEvent event) {
        if (!games().apply(event.getPlayer().getWorld(), game -> game.onPlayerHud(event))) {
            plugin().getLobby().onPlayerHud(event);
        }
    }

    @EventHandler
    private void onEntityDamage(EntityDamageEvent event) {
        if (!games().apply(event.getEntity().getWorld(), game -> game.onEntityDamage(event))) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.LOW)
    private void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        if (event.getEntity() instanceof Hanging || event.getEntity() instanceof ArmorStand) {
            event.setCancelled(true);
            return;
        }
        games().apply(event.getEntity().getWorld(), game -> game.onEntityDamageByEntity(event));
    }

    @EventHandler
    private void onPlayerJoin(PlayerJoinEvent event) {
        final Player player = event.getPlayer();
        if (!games().apply(player.getWorld(), game -> game.onPlayerJoin(event))) {
            Bukkit.getScheduler().runTask(plugin(), () -> player.setGameMode(GameMode.ADVENTURE));
        }
    }

    @EventHandler
    private void onPlayerQuit(PlayerQuitEvent event) {
        games().apply(event.getPlayer().getWorld(), game -> game.onPlayerQuit(event));
    }

    @EventHandler
    private void onEntityRegainHealth(EntityRegainHealthEvent event) {
        switch (event.getRegainReason()) {
        case SATIATED:
        case REGEN:
            event.setCancelled(true);
        default:
            break;
        }
    }

    @EventHandler
    private void onPlayerDropItem(PlayerDropItemEvent event) {
        if (event.getPlayer().isOp()) return;
        event.setCancelled(true);
    }

    /**
     * This event is called off the main thread, so we look up the
     * location on the main thread and wait for it.
     */
    @EventHandler
    private void onAsyncPlayerSpawnLocation(final AsyncPlayerSpawnLocationEvent event) {
        final World world = event.getSpawnLocation().getWorld();
        try {
            final Location location = Bukkit.getScheduler().callSyncMethod(plugin(), () -> games().getJoinLocation(world)).get();
            event.setSpawnLocation(location);
        } catch (final InterruptedException exception) {
            Thread.currentThread().interrupt();
        } catch (final CancellationException | IllegalPluginAccessException exception) {
            // The plugin was disabled while the player was joining.
        } catch (final ExecutionException exception) {
            throw new IllegalStateException("Could not resolve spawn location", exception.getCause());
        }
    }

    @EventHandler
    private void onProjectileLaunch(ProjectileLaunchEvent event) {
        if (!games().apply(event.getEntity().getWorld(), game -> game.onProjectileLaunch(event))) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    private void onPlayerItemDamage(PlayerItemDamageEvent event) {
        games().apply(event.getPlayer().getWorld(), game -> game.onPlayerItemDamage(event));
    }

    @EventHandler
    private void onEntityExplode(EntityExplodeEvent event) {
        event.blockList().clear();
    }

    @EventHandler
    private void onCreatureSpawn(CreatureSpawnEvent event) {
        switch (event.getSpawnReason()) {
        case CUSTOM: return;
        default:
            event.setCancelled(true);
            break;
        }
    }

    @EventHandler(ignoreCancelled = true)
    private void onLeavesDecay(LeavesDecayEvent event) {
        event.setCancelled(true);
        Block block = event.getBlock();
        Leaves leaves = (Leaves) block.getBlockData();
        leaves.setPersistent(true);
        block.setBlockData(leaves, false);
    }

    @EventHandler
    private void onPlayerArmorStandManipulate(PlayerArmorStandManipulateEvent event) {
        event.setCancelled(true);
    }

    @EventHandler
    private void onHangingBreak(HangingBreakEvent event) {
        event.setCancelled(true);
    }

    @EventHandler
    private void onHangingBreakByEntity(HangingBreakByEntityEvent event) {
        event.setCancelled(true);
    }

    @EventHandler
    private void onPlayerInteractEntity(PlayerInteractEntityEvent event) {
        Entity e = event.getRightClicked();
        if (e instanceof Hanging) {
            event.setCancelled(true);
        } else if (e instanceof ArmorStand) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    private void onPlayerInteractAtEntity(PlayerInteractAtEntityEvent event) {
        Entity e = event.getRightClicked();
        if (e instanceof Hanging) {
            event.setCancelled(true);
        } else if (e instanceof ArmorStand) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    private void onPlayerInteract(PlayerInteractEvent event) {
        games().apply(event.getPlayer().getWorld(), game -> game.onPlayerInteract(event));
    }

    @EventHandler
    private void onFoodLevelChange(FoodLevelChangeEvent event) {
        if (event.getFoodLevel() < event.getEntity().getFoodLevel()) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    private void onPlayerTeam(PlayerTeamQuery query) {
        for (Game game : games().getAll()) {
            game.onPlayerTeam(query);
        }
    }

    @EventHandler
    private void onEntityTarget(EntityTargetEvent event) {
        if (!games().apply(event.getEntity().getWorld(), game -> game.onEntityTarget(event))) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    private void onPlayerItemConsume(PlayerItemConsumeEvent event) {
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTask(plugin(), () -> player.getInventory().remove(Material.GLASS_BOTTLE));
    }

    @EventHandler(ignoreCancelled = true)
    private void onAreaEffectCloudApply(AreaEffectCloudApplyEvent event) {
        games().apply(event.getEntity().getWorld(), game -> game.onAreaEffectCloudApply(event));
    }

    @EventHandler
    private void onInventoryOpen(InventoryOpenEvent event) {
        games().apply(event.getPlayer().getWorld(), game -> game.onInventoryOpen(event));
    }

    @EventHandler(ignoreCancelled = true)
    private void onPlayerLaunchProjectile(PlayerLaunchProjectileEvent event) {
        games().apply(event.getPlayer().getWorld(), game -> game.onPlayerLaunchProjectile(event));
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.MONITOR)
    private void onEntityPotionEffect(EntityPotionEffectEvent event) {
        games().apply(event.getEntity().getWorld(), game -> game.onEntityPotionEffect(event));
    }
}
