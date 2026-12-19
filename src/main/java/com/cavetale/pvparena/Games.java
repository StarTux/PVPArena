package com.cavetale.pvparena;

import com.cavetale.afk.AFKPlugin;
import com.cavetale.server.ServerPlugin;
import com.winthier.creative.BuildWorld;
import com.winthier.creative.vote.MapVote;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import static com.cavetale.pvparena.PVPArenaPlugin.MINIGAME_TYPE;
import static com.cavetale.pvparena.PVPArenaPlugin.PERM_PLAYER;
import static com.cavetale.pvparena.PVPArenaPlugin.PERM_STREAMER;
import static com.cavetale.pvparena.PVPArenaPlugin.plugin;
import static com.winthier.creative.file.Files.deleteWorld;
import static net.kyori.adventure.text.Component.text;
import static net.kyori.adventure.text.format.NamedTextColor.*;

/**
 * Manage all running games.  Every game has its own world, so the
 * world decides which game a player, entity or event belongs to.
 */
public final class Games {
    // Maps the name of the local world copy, NOT the map path
    private final Map<String, Game> worldGameMap = new HashMap<>();
    private final Set<UUID> spectators = new HashSet<>();
    private final Random random = new Random();
    private int gamesLoading = 0;
    private BukkitTask task;

    public void enable() {
        task = Bukkit.getScheduler().runTaskTimer(plugin(), this::tick, 1L, 1L);
        for (GameTag gameTag : plugin().saveTag.games) {
            resumeGame(gameTag);
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (getGameIn(player.getWorld()) == null) plugin().getLobby().warp(player);
        }
    }

    /**
     * Suspend all games.  Their worlds stay loaded so they can
     * resume if the plugin is enabled again.
     */
    public void disable() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        for (Game game : worldGameMap.values()) {
            game.cleanUp();
        }
        worldGameMap.clear();
        MapVote.stop(MINIGAME_TYPE);
        ServerPlugin.getInstance().setServerSidebarLines(null);
    }

    public static Games games() {
        return plugin().getGames();
    }

    public List<Game> getAll() {
        return List.copyOf(worldGameMap.values());
    }

    /**
     * Find the game in this world.
     * @return the game or null
     */
    public Game getGameIn(World world) {
        return worldGameMap.get(world.getName());
    }

    /**
     * Run the callback with the game in this world.
     * @return true if there is a game, false otherwise
     */
    public boolean apply(World world, Consumer<Game> callback) {
        final Game game = getGameIn(world);
        if (game == null) return false;
        callback.accept(game);
        return true;
    }

    private void tick() {
        for (Game game : getAll()) {
            try {
                game.tick();
            } catch (RuntimeException e) {
                plugin().getLogger().log(Level.SEVERE, "Ticking game " + game.getWorld().getName(), e);
                stopGame(game);
                continue;
            }
            if (game.isFinished()) stopGame(game);
        }
        tickVote();
        updateServerSidebar();
    }

    /**
     * Keep the vote for the next map going while there are no games.
     */
    private void tickVote() {
        final Lobby lobby = plugin().getLobby();
        final boolean canVote;
        if (!worldGameMap.isEmpty() || gamesLoading > 0) {
            lobby.setStatus(text("Game in progress", RED));
            canVote = false;
        } else if (plugin().saveTag.pause) {
            lobby.setStatus(text("Game Paused", RED));
            canVote = false;
        } else if (getEligible(Bukkit.getOnlinePlayers()).size() < 2) {
            lobby.setStatus(text("Waiting for more players", RED));
            canVote = false;
        } else {
            lobby.setStatus(text("Choosing the next map", RED));
            canVote = true;
        }
        if (!canVote) {
            MapVote.stop(MINIGAME_TYPE);
        } else if (!MapVote.isActive(MINIGAME_TYPE)) {
            MapVote.start(MINIGAME_TYPE, vote -> {
                    vote.setLobbyWorld(lobby.getWorld());
                    vote.setTitle(PVPArenaPlugin.TITLE);
                    vote.setCallback(result -> startGame(result.getBuildWorldWinner(), result.getLocalWorldCopy(), randomWinRule(), randomSpecialRule()));
                });
        }
    }

    private void updateServerSidebar() {
        if (worldGameMap.isEmpty()) {
            ServerPlugin.getInstance().setServerSidebarLines(null);
            return;
        }
        final List<Component> lines = new ArrayList<>();
        lines.add(text("/pvparena", YELLOW));
        for (Game game : worldGameMap.values()) {
            lines.add(game.getServerSidebarLine());
        }
        ServerPlugin.getInstance().setServerSidebarLines(lines);
    }

    protected WinRule randomWinRule() {
        final List<WinRule> wins = new ArrayList<>();
        for (WinRule win : WinRule.values()) {
            for (int i = 0; i < win.weight; i += 1) wins.add(win);
        }
        return wins.get(random.nextInt(wins.size()));
    }

    protected SpecialRule randomSpecialRule() {
        final List<SpecialRule> rules = new ArrayList<>(Arrays.asList(SpecialRule.values()));
        rules.remove(SpecialRule.NONE);
        return rules.get(random.nextInt(rules.size()));
    }

    /**
     * Load the world and start a game in it.
     */
    public void startGame(BuildWorld buildWorld, WinRule winRule, SpecialRule specialRule) {
        buildWorld.makeLocalCopyAsync(world -> {
                gamesLoading -= 1;
                startGame(buildWorld, world, winRule, specialRule);
            });
        gamesLoading += 1;
    }

    /**
     * Start a game with all available players.  The world is deleted
     * if this fails.
     */
    private void startGame(BuildWorld buildWorld, World world, WinRule winRule, SpecialRule specialRule) {
        if (!plugin().isEnabled()) {
            deleteWorld(world);
            return;
        }
        final List<Player> players = getAvailablePlayers();
        for (Player player : players) {
            if (!isSpectator(player) && AFKPlugin.isAfk(player)) {
                spectators.add(player.getUniqueId());
                player.sendMessage(text("You were marked as spectator due to inactivity", YELLOW));
            }
        }
        final int eligibleCount = getEligible(players).size();
        if (eligibleCount < getMinPlayers()) {
            plugin().getLogger().info("[" + world.getName() + "] Not enough players: " + eligibleCount);
            deleteWorld(world);
            return;
        }
        final Game game = new Game(buildWorld, world);
        worldGameMap.put(world.getName(), game);
        try {
            game.start(winRule, specialRule, players);
        } catch (RuntimeException e) {
            stopGame(game);
            throw e;
        }
    }

    private void resumeGame(GameTag gameTag) {
        final World world = gameTag.worldName != null ? Bukkit.getWorld(gameTag.worldName) : null;
        if (world == null) return;
        final BuildWorld buildWorld = gameTag.buildWorldPath != null ? BuildWorld.findWithPath(gameTag.buildWorldPath) : null;
        if (buildWorld == null) {
            plugin().getLogger().warning("[" + gameTag.worldName + "] Cannot resume. Map not found: " + gameTag.buildWorldPath);
            deleteWorld(world);
            return;
        }
        final Game game = new Game(buildWorld, world, gameTag);
        worldGameMap.put(world.getName(), game);
        try {
            game.resume();
        } catch (RuntimeException e) {
            plugin().getLogger().log(Level.SEVERE, "Resuming game " + world.getName(), e);
            stopGame(game);
        }
    }

    /**
     * Stop the game, send everyone in it back to the lobby and delete
     * the world.
     */
    public void stopGame(Game game) {
        worldGameMap.remove(game.getWorld().getName());
        game.stop();
    }

    protected int getMinPlayers() {
        return plugin().saveTag.debug ? 1 : 2;
    }

    /**
     * Get all players who are free to join a new game, along with the
     * spectators.  That is everyone outside of an ongoing game.
     */
    public List<Player> getAvailablePlayers() {
        final List<Player> result = new ArrayList<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            final Game game = getGameIn(player.getWorld());
            if (game == null || game.getState() != GameState.PLAY) result.add(player);
        }
        return result;
    }

    /**
     * Filter out everyone who does not want to play.
     */
    public List<Player> getEligible(Collection<? extends Player> players) {
        final List<Player> result = new ArrayList<>();
        for (Player player : players) {
            if (player.isPermissionSet(PERM_STREAMER) && player.hasPermission(PERM_STREAMER)) continue;
            if (!player.hasPermission(PERM_PLAYER)) continue;
            if (isSpectator(player)) continue;
            result.add(player);
        }
        return result;
    }

    public boolean isSpectator(Player player) {
        return spectators.contains(player.getUniqueId());
    }

    protected boolean toggleSpectatorMode(Player player) {
        if (spectators.remove(player.getUniqueId())) return false;
        spectators.add(player.getUniqueId());
        Players.preparePlayer(player);
        player.setGameMode(GameMode.SPECTATOR);
        apply(player.getWorld(), game -> game.quitGame(player));
        return true;
    }

    /**
     * Find the location where a joining player should spawn.  Prefer
     * the game in their previous world, then any ongoing game, then
     * any game, then the lobby.
     */
    public Location getJoinLocation(World previousWorld) {
        Game game = getGameIn(previousWorld);
        if (game == null) {
            for (Game it : worldGameMap.values()) {
                if (game == null || it.getState() == GameState.PLAY) game = it;
            }
        }
        return game != null
            ? Players.spread(game.getWorld().getSpawnLocation())
            : plugin().getLobby().getSpawnLocation();
    }
}
