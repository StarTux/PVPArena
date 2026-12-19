package com.cavetale.pvparena;

import com.cavetale.core.event.hud.PlayerHudEvent;
import com.cavetale.core.event.hud.PlayerHudPriority;
import com.cavetale.core.event.minigame.MinigameFlag;
import com.cavetale.core.event.minigame.MinigameMatchCompleteEvent;
import com.cavetale.core.event.player.PlayerTeamQuery;
import com.cavetale.core.money.Money;
import com.cavetale.core.struct.Cuboid;
import com.cavetale.core.struct.Vec3i;
import com.destroystokyo.paper.event.player.PlayerLaunchProjectileEvent;
import com.winthier.creative.BuildWorld;
import com.winthier.creative.review.MapReview;
import com.winthier.title.TitlePlugin;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.Getter;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.GameMode;
import org.bukkit.GameRules;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Firework;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.Tameable;
import org.bukkit.entity.Wolf;
import org.bukkit.entity.Zombie;
import org.bukkit.event.entity.AreaEffectCloudApplyEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;
import org.bukkit.inventory.BlockInventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;
import static com.cavetale.core.font.Unicode.tiny;
import static com.cavetale.core.util.CamelCase.snakeToCamelCase;
import static com.cavetale.pvparena.Games.games;
import static com.cavetale.pvparena.PVPArenaPlugin.MINIGAME_TYPE;
import static com.cavetale.pvparena.PVPArenaPlugin.plugin;
import static com.winthier.creative.file.Files.deleteWorld;
import static net.kyori.adventure.text.Component.empty;
import static net.kyori.adventure.text.Component.join;
import static net.kyori.adventure.text.Component.space;
import static net.kyori.adventure.text.Component.text;
import static net.kyori.adventure.text.Component.textOfChildren;
import static net.kyori.adventure.text.JoinConfiguration.separator;
import static net.kyori.adventure.text.format.NamedTextColor.*;
import static net.kyori.adventure.text.format.TextColor.color;
import static net.kyori.adventure.text.format.TextDecoration.*;
import static net.kyori.adventure.title.Title.Times.times;

/**
 * One match, from the warmup until everyone returns to the lobby.
 * It owns the world it is played in.
 */
public final class Game {
    protected static final int WARM_UP_TICKS = 20 * 30;
    protected static final int SUDDEN_DEATH_TICKS = 20 * 60 * 3;
    protected static final int TIMED_SCORE_TICKS = 20 * 60 * 5;
    protected static final int MOLE_TICKS = 20 * 60 * 5;
    protected static final int END_TICKS = 20 * 60;
    protected static final String HEART = "\u2764";
    @Getter private final BuildWorld buildWorld;
    @Getter private final World world;
    protected final GameTag tag;
    @Getter private Spawns spawns;
    private final Random random = new Random();
    private final List<Entity> removeEntities = new ArrayList<>();
    private final BossBar bossBar = BossBar.bossBar(text("PVPArena", RED), 1.0f, BossBar.Color.RED, BossBar.Overlay.PROGRESS);
    private List<UUID> winners = List.of();
    private int aliveCount;
    @Getter private boolean finished;

    /**
     * Create a new game.
     */
    public Game(final BuildWorld buildWorld, final World world) {
        this(buildWorld, world, new GameTag());
        tag.worldName = world.getName();
        tag.buildWorldPath = buildWorld.getPath();
    }

    /**
     * Create a game with a previously saved state.
     */
    public Game(final BuildWorld buildWorld, final World world, final GameTag tag) {
        this.buildWorld = buildWorld;
        this.world = world;
        this.tag = tag;
    }

    public GameState getState() {
        return tag.state;
    }

    private boolean isPvpActive() {
        return tag.state == GameState.PLAY && tag.gameTime >= WARM_UP_TICKS;
    }

    private void log(String msg) {
        plugin().getLogger().info("[" + world.getName() + "] [" + tag.state + "] " + msg);
    }

    /**
     * Called by Games#startGame.
     * @param players everyone who comes along, including spectators
     */
    protected void start(WinRule winRule, SpecialRule specialRule, List<Player> players) {
        spawns = new Spawns(world);
        setupWorld();
        tag.winRule = winRule;
        tag.specialRule = specialRule;
        final WorldBorder fakeWorldBorder = Bukkit.createWorldBorder();
        fakeWorldBorder.setCenter(world.getWorldBorder().getCenter());
        fakeWorldBorder.setSize(fakeWorldBorder.getMaxSize());
        for (Player player : players) {
            Players.teleport(player, world.getSpawnLocation());
            player.setWorldBorder(fakeWorldBorder);
            if (games().isSpectator(player)) {
                Players.preparePlayer(player);
                player.setGameMode(GameMode.SPECTATOR);
            }
        }
        final List<Player> eligible = games().getEligible(players);
        tag.limitedLives = tag.winRule == WinRule.LAST_SURVIVOR;
        Collections.shuffle(eligible);
        tag.moleUuid = tag.winRule == WinRule.MOLE ? eligible.get(random.nextInt(eligible.size())).getUniqueId() : null;
        tag.useSquads = switch (eligible.size()) {
        case 1, 2, 3, 5 -> false;
        default -> random.nextInt(eligible.size()) > 0;
        };
        if (tag.useSquads) makeSquads(eligible.size());
        for (Player target : eligible) {
            addGladiator(target);
        }
        for (Player target : world.getPlayers()) {
            announceRules(target);
        }
        buildWorld.announceMap(world);
        log("State PLAY");
        tag.state = GameState.PLAY;
        log("Warmup Start");
        world.setGameRule(GameRules.PVP, false);
        world.setGameRule(GameRules.FALL_DAMAGE, false);
        tag.gameTime = 0;
        tag.suddenDeath = false;
        tag.warmUp = true;
        tag.totalPlayers = eligible.size();
        aliveCount = tag.useSquads ? tag.squads.size() : eligible.size();
    }

    /**
     * Called by Games#resumeGame.
     */
    protected void resume() {
        spawns = new Spawns(world);
        log("Resume");
        for (Player player : world.getPlayers()) {
            updateTeamColor(player);
        }
    }

    /**
     * Called by Games#stopGame.
     */
    protected void stop() {
        log("Stop");
        cleanUp();
        for (Player player : world.getPlayers()) {
            plugin().getLobby().warp(player);
        }
        deleteWorld(world);
    }

    private void setupWorld() {
        world.setAutoSave(false);
        world.setGameRule(GameRules.SPAWN_MOBS, false);
        world.setGameRule(GameRules.MOB_GRIEFING, false);
        world.setGameRule(GameRules.ADVANCE_TIME, false);
        world.setGameRule(GameRules.ADVANCE_WEATHER, false);
        world.setGameRule(GameRules.FIRE_SPREAD_RADIUS_AROUND_PLAYER, 0);
        world.setGameRule(GameRules.FIRE_DAMAGE, true);
        world.setGameRule(GameRules.SHOW_DEATH_MESSAGES, true);
        world.setGameRule(GameRules.IMMEDIATE_RESPAWN, false);
        world.setGameRule(GameRules.NATURAL_HEALTH_REGENERATION, false);
        world.setDifficulty(Difficulty.EASY);
    }

    private void makeSquads(int playerCount) {
        final List<Cuboid> usedSpawns = new ArrayList<>();
        final List<NamedTextColor> squadColors = Arrays.asList(new NamedTextColor[] {
                RED,
                BLUE,
                GOLD,
                GREEN,
                AQUA,
                LIGHT_PURPLE,
                YELLOW,
            });
        final int squadCount = Math.min(spawns.getAreas().size(), switch (playerCount) {
            case 9, 15 -> 3;
            default -> 2;
            });
        tag.squads = new ArrayList<>();
        for (int i = 0; i < squadCount; i += 1) {
            Squad squad = new Squad();
            NamedTextColor color = squadColors.get(i);
            squad.setTextColor(color);
            String name = NamedTextColor.NAMES.key(color);
            if (name.startsWith("light_")) name = name.substring(6);
            name = name.substring(0, 1).toUpperCase() + name.substring(1);
            squad.name = name;
            squad.index = i;
            squad.spawn = i == 0
                ? spawns.getAreas().get(0)
                : spawns.findFarthestArea(usedSpawns);
            usedSpawns.add(squad.spawn);
            tag.squads.add(squad);
        }
    }

    private void addGladiator(Player target) {
        Players.resetPlayer(target);
        target.getInventory().addItem(KitItem.spawnKitItem());
        Bukkit.getScheduler().runTaskLater(plugin(), () -> target.setInvisible(true), 1L);
        Bukkit.getScheduler().runTaskLater(plugin(), () -> target.setInvisible(false), 2L);
        Gladiator gladiator = new Gladiator(target);
        gladiator.lives = tag.limitedLives ? 3 : 0;
        tag.gladiators.put(target.getUniqueId(), gladiator);
        if (tag.useSquads) {
            Squad theSquad = tag.squads.get(0);
            for (Squad it : tag.squads) {
                if (it.memberCount < theSquad.memberCount) {
                    theSquad = it;
                }
            }
            gladiator.squad = theSquad.index;
            theSquad.memberCount += 1;
            TitlePlugin.getInstance().setColor(target, theSquad.getTextColor());
            log(target.getName() + " in team " + gladiator.squad);
        }
        if (plugin().saveTag.event) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "ml add " + target.getName());
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "titles unlockset " + target.getName() + " Gladiator");
        }
        target.teleport(findSpawnLocation(target), TeleportCause.PLUGIN);
    }

    private void announceRules(Player target) {
        target.sendMessage("");
        target.sendMessage(textOfChildren(text(tag.winRule.displayName, RED, BOLD),
                                          text(" " + tag.winRule.getDescription(), WHITE)));
        target.sendMessage(textOfChildren(text("Scenario: ", GRAY),
                                          text(tag.specialRule.displayName, WHITE)));
        if (tag.winRule == WinRule.MOLE && Objects.equals(target.getUniqueId(), tag.moleUuid)) {
            target.showTitle(Title.title(empty(),
                                         text("You are the mole!", RED)));
            target.sendMessage(text("You are the mole!", RED));
        }
        target.sendMessage("");
    }

    private void updateTeamColor(Player player) {
        if (tag.state != GameState.PLAY) return;
        final Squad squad = getSquad(player);
        if (squad != null) TitlePlugin.getInstance().setColor(player, squad.getTextColor());
    }

    protected void tick() {
        if (games().getEligible(world.getPlayers()).isEmpty()) {
            log("Eligible is empty");
            finished = true;
            return;
        }
        switch (tag.state) {
        case PLAY:
            tickPlay();
            tag.gameTime += 1;
            break;
        case END:
            tickEnd();
            break;
        default: break;
        }
    }

    private static float clampProgress(float in) {
        return Math.max(0.0f, Math.min(1.0f, in));
    }

    /**
     * Get the line for this game in the sidebar of other servers.
     */
    protected Component getServerSidebarLine() {
        if (tag.state == GameState.END) return text("Game Over");
        final String unit = tag.useSquads ? "team" : "player";
        return text(aliveCount + " " + unit + (aliveCount == 1 ? "" : "s") + " fighting", GRAY);
    }

    private void tickPlay() {
        List<Gladiator> aliveGladiators = new ArrayList<>();
        List<Squad> aliveSquads = new ArrayList<>();
        if (tag.useSquads) {
            for (Squad it : tag.squads) {
                it.alive = 0;
            }
        }
        List<Gladiator> gladiators = new ArrayList<>(tag.gladiators.values());
        Collections.shuffle(gladiators);
        for (Gladiator it : gladiators) {
            Player player = it.getPlayer();
            if (!it.quit && (player == null || !player.getWorld().equals(world))) {
                it.quitGame();
                if (player != null) onLeaveWorld(player);
            }
            if (it.quit) continue;
            tickPlayer(it, player);
            if (!it.gameOver) {
                aliveGladiators.add(it);
                if (tag.useSquads) {
                    Squad squad = tag.squads.get(it.squad);
                    squad.alive += 1;
                    if (squad.alive == 1) aliveSquads.add(squad);
                }
            }
        }
        aliveCount = tag.useSquads ? aliveSquads.size() : aliveGladiators.size();
        if (tag.warmUp) {
            int seconds = (WARM_UP_TICKS - tag.gameTime) / 20;
            bossBar.name(text("PvP begins in " + seconds + "s", RED));
            bossBar.progress(clampProgress((float) tag.gameTime / (float) WARM_UP_TICKS));
        } else if (tag.suddenDeath) {
            bossBar.name(text("Sudden Death " + aliveGladiators.size() + "/" + tag.totalPlayers, DARK_RED));
            bossBar.progress(1.0f);
        } else {
            bossBar.name(text("Fight " + aliveGladiators.size() + "/" + tag.totalPlayers, RED));
            final float progress;
            switch (tag.winRule) {
            case TIMED_SCORE:
                progress = clampProgress((float) tag.gameTime / (float) TIMED_SCORE_TICKS);
                break;
            case MOLE:
                progress = clampProgress((float) tag.gameTime / (float) MOLE_TICKS);
                break;
            case LAST_SURVIVOR:
            default:
                progress = clampProgress((float) tag.gameTime / (float) SUDDEN_DEATH_TICKS);
                break;
            }
            bossBar.progress(Math.max(0.0f, Math.min(1.0f, progress)));
        }
        if (aliveCount == 0) {
            log("Game Draw");
            for (Player target : world.getPlayers()) {
                target.showTitle(Title.title(text("Draw", RED),
                                             text("Nobody survives", RED)));
                target.sendMessage(text("Draw! Nobody survives", RED));
            }
            this.winners = List.of();
            endGame();
            return;
        }
        if (tag.winRule == WinRule.LAST_SURVIVOR) {
            if (aliveCount == 1 && !plugin().saveTag.debug) {
                if (tag.useSquads) {
                    squadWinsTheGame(aliveSquads.get(0));
                } else {
                    playerWinsTheGame(aliveGladiators.get(0));
                }
                return;
            }
            if (tag.gameTime == SUDDEN_DEATH_TICKS) {
                for (Player target : world.getPlayers()) {
                    target.sendMessage(text("Sudden Death!", DARK_RED));
                    target.showTitle(Title.title(empty(),
                                                 text("Sudden Death!", DARK_RED),
                                                 times(Duration.ZERO,
                                                       Duration.ofSeconds(1),
                                                       Duration.ZERO)));
                    target.playSound(target.getLocation(), Sound.ITEM_GOAT_HORN_SOUND_7, SoundCategory.MASTER, 1.0f, 1.0f);
                }
                tag.suddenDeath = true;
            }
        }
        boolean timesUp = (tag.winRule == WinRule.TIMED_SCORE && tag.gameTime > TIMED_SCORE_TICKS)
            || (tag.winRule == WinRule.MOLE && tag.gameTime > MOLE_TICKS);
        if (timesUp) {
            if (tag.useSquads) {
                Collections.sort(aliveSquads, (b, a) -> Integer.compare(a.score, b.score));
                int maxScore = aliveSquads.get(0).score;
                List<Squad> winnerSquads = new ArrayList<>();
                for (Squad squad : aliveSquads) {
                    if (squad.score < maxScore) break;
                    winnerSquads.add(squad);
                }
                if (winnerSquads.size() == 1) {
                    squadWinsTheGame(winnerSquads.get(0));
                } else {
                    squadsDraw(winnerSquads);
                }
            } else {
                Collections.sort(aliveGladiators, (b, a) -> Integer.compare(a.score, b.score));
                int maxScore = aliveGladiators.get(0).score;
                List<Gladiator> winnerPlayers = new ArrayList<>();
                for (Gladiator gladiator : aliveGladiators) {
                    if (gladiator.score < maxScore) break;
                    winnerPlayers.add(gladiator);
                }
                if (winnerPlayers.size() == 1) {
                    playerWinsTheGame(winnerPlayers.get(0));
                } else {
                    playersDraw(winnerPlayers);
                }
            }
            return;
        }
        if (tag.winRule == WinRule.MOLE) {
            final Gladiator moleGladiator = tag.moleUuid != null ? tag.gladiators.get(tag.moleUuid) : null;
            if (moleGladiator == null || moleGladiator.quit) {
                tag.moleUuid = aliveGladiators.get(random.nextInt(aliveGladiators.size())).uuid;
            } else {
                Player mole = Bukkit.getPlayer(tag.moleUuid);
                if (mole != null) {
                    mole.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 20, 1, true, false, true));
                }
            }
        }
        if (tag.gameTime == WARM_UP_TICKS) {
            log("Warmup End");
            tag.warmUp = false;
            world.setGameRule(GameRules.PVP, true);
            world.setGameRule(GameRules.FALL_DAMAGE, true);
            for (Player target : world.getPlayers()) {
                target.playSound(target.getLocation(), Sound.ITEM_GOAT_HORN_SOUND_2, 1.0f, 1.0f);
                target.showTitle(Title.title(text("Fight!", DARK_RED),
                                             text(tag.specialRule.displayName, RED),
                                             times(Duration.ZERO,
                                                   Duration.ofSeconds(1),
                                                   Duration.ZERO)));
                target.sendMessage(text("Fight! " + tag.specialRule.displayName, DARK_RED));
            }
        }
        if (tag.suddenDeath && tag.gameTime % 40 == 0) {
            for (Player target : world.getPlayers()) {
                if (target.getGameMode() != GameMode.SPECTATOR) {
                    target.damage(1.0);
                }
            }
        }
        if (!tag.warmUp && tag.gameTime % 20 == 0 && tag.specialRule == SpecialRule.ZOMBIECALYPSE) {
            List<Player> alives = getAlive();
            int zombieCount = 0;
            for (Entity entity : removeEntities) {
                if (entity instanceof Zombie) zombieCount += 1;
            }
            for (Player player : alives) {
                if (zombieCount >= 30) break;
                Location loc = player.getLocation();
                final double angle = random.nextDouble() * 2.0 * Math.PI;
                Vector vec = new Vector(Math.cos(angle) * 10.0, 0.0, Math.sin(angle) * 10.0);
                loc = loc.add(vec);
                Block block = loc.getBlock();
                for (int i = 0; i < 4; i += 1) {
                    if (!block.isEmpty()) break;
                    block = block.getRelative(0, -1, 0);
                }
                for (int i = 0; i < 4; i += 1) {
                    if (block.isEmpty()) break;
                    block = block.getRelative(0, 1, 0);
                }
                if (!block.isEmpty() || !block.getRelative(0, 1, 0).isEmpty()) continue;
                if (!block.getRelative(0, -1, 0).isSolid()) continue;
                loc = block.getLocation().add(0.5, 0.0, 0.5);
                boolean tooClose = false;
                for (Player nearby : alives) {
                    if (loc.distanceSquared(nearby.getLocation()) < 64.0) {
                        tooClose = true;
                        break;
                    }
                }
                if (tooClose) continue;
                Zombie zombie = loc.getWorld().spawn(loc, Zombie.class, z -> {
                        z.setHealth(1.0);
                        z.setPersistent(false);
                        z.setRemoveWhenFarAway(true);
                        z.setShouldBurnInDay(false);
                    });
                removeEntities.add(zombie);
                zombieCount += 1;
            }
        }
        removeEntities.removeIf(e -> !e.isValid());
    }

    private void playerWinsTheGame(final Gladiator winnerPlayer) {
        log("Winner " + winnerPlayer.getName());
        for (Player target : world.getPlayers()) {
            target.showTitle(Title.title(text(winnerPlayer.getName(), GREEN),
                                         text("Wins this round!", GREEN)));
            target.sendMessage("");
            target.sendMessage(text(winnerPlayer.getName() + " wins this round!", GREEN));
            target.playSound(target.getLocation(), Sound.ITEM_GOAT_HORN_SOUND_1, SoundCategory.MASTER, 1.0f, 1.0f);
        }
        if (plugin().saveTag.event) {
            rewardEventWinner(winnerPlayer);
            plugin().saveTag.addScore(winnerPlayer.uuid, 10);
            winnerPlayer.money += 1000;
            plugin().computeHighscore();
        }
        this.winners = List.of(winnerPlayer.uuid);
        endGame();
    }

    private void playersDraw(List<Gladiator> drawers) {
        String[] names = new String[drawers.size()];
        for (int i = 0; i < names.length; i += 1) {
            names[i] = drawers.get(i).getName();
        }
        log("Draw: " + String.join(" ", names));
        for (Player target : world.getPlayers()) {
            target.showTitle(Title.title(text("Draw", RED),
                                         text(String.join(", ", names), RED)));
            target.sendMessage(text("The game is a draw between " + String.join(", ", names), GREEN));
            target.playSound(target.getLocation(), Sound.ITEM_GOAT_HORN_SOUND_5, SoundCategory.MASTER, 1.0f, 1.5f);
        }
        if (plugin().saveTag.event) {
            for (Gladiator drawer : drawers) {
                rewardEventWinner(drawer);
            }
            plugin().computeHighscore();
        }
        this.winners = List.of();
        endGame();
    }

    private void squadWinsTheGame(Squad winner) {
        List<Gladiator> gladiators = new ArrayList<>();
        this.winners = new ArrayList<>();
        for (Gladiator gladiator : tag.gladiators.values()) {
            if (gladiator.squad != winner.index || gladiator.quit) continue;
            gladiators.add(gladiator);
            this.winners.add(gladiator.uuid);
        }
        log("Team " + winner.name + " Victory: " + gladiators.stream().map(g -> g.name).collect(Collectors.joining(" ")));
        Title title = Title.title(text(winner.name, winner.getTextColor()),
                                  text("Wins this round!", winner.getTextColor()));
        Component message = textOfChildren(text(winner.name + " wins this round: ", winner.getTextColor()),
                                           join(separator(text(", ", GRAY)),
                                                gladiators.stream()
                                                .map(g -> text(g.name, WHITE))
                                                .collect(Collectors.toList())));
        for (Player target : world.getPlayers()) {
            target.sendMessage("");
            target.showTitle(title);
            target.sendMessage(message);
            target.sendMessage("");
            target.playSound(target.getLocation(), Sound.ITEM_GOAT_HORN_SOUND_1, SoundCategory.MASTER, 1.0f, 1.0f);
        }
        if (plugin().saveTag.event) {
            for (Gladiator gladiator : gladiators) {
                rewardEventWinner(gladiator);
                plugin().saveTag.addScore(gladiator.uuid, 10);
                gladiator.money += 1000;
            }
            plugin().computeHighscore();
        }
        endGame();
    }

    protected void squadsDraw(final List<Squad> winnerSquads) {
        List<Gladiator> gladiators = new ArrayList<>();
        for (Squad winner : winnerSquads) {
            for (Gladiator gladiator : tag.gladiators.values()) {
                if (gladiator.squad != winner.index || gladiator.quit) continue;
                gladiators.add(gladiator);
            }
        }
        log("Teams "
            + winnerSquads.stream().map(s -> s.name).collect(Collectors.joining(" "))
            + " Victory: "
            + gladiators.stream().map(g -> g.name).collect(Collectors.joining(" ")));
        Title title = Title.title(text("Draw!", GRAY),
                                  empty());
        Component message = textOfChildren(join(separator(text(", ", GRAY)),
                                                winnerSquads.stream()
                                                .map(sq -> text(sq.name, sq.getTextColor()))
                                                .collect(Collectors.toList())),
                                           text(" draw this round: ", GRAY),
                                           join(separator(text(", ", GRAY)),
                                                gladiators.stream()
                                                .map(g -> text(g.name, WHITE))
                                                .collect(Collectors.toList())));
        for (Player target : world.getPlayers()) {
            target.sendMessage("");
            target.showTitle(title);
            target.sendMessage(message);
            target.sendMessage("");
            target.playSound(target.getLocation(), Sound.ITEM_GOAT_HORN_SOUND_5, SoundCategory.MASTER, 1.0f, 1.5f);
        }
        this.winners = List.of();
        endGame();
    }

    protected void rewardEventWinner(Gladiator gladiator) {
        List<String> titles = List.of("Champion", "Slayer", "IronSword", "GoldenSword", "DiamondSword", "NetheriteSword");
        String cmd = "titles unlockset " + gladiator.name + " " + String.join(" ", titles);
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
    }

    private void tickPlayer(Gladiator gladiator, Player player) {
        if (!gladiator.gameOver && gladiator.dead) {
            long now = System.currentTimeMillis();
            if (now > gladiator.respawnCooldown) {
                gladiator.dead = false;
                gladiator.invulnerable = now + 5000L;
                player.getInventory().remove(Material.GLASS_BOTTLE);
                if (!player.getInventory().contains(KitItem.spawnKitItem())) {
                    player.getInventory().addItem(KitItem.spawnKitItem());
                }
                respawn(player);
            } else {
                int seconds = (int) ((gladiator.respawnCooldown - now) / 1000L);
                if (gladiator.respawnCooldownDisplay > seconds) {
                    gladiator.respawnCooldownDisplay = seconds;
                    player.showTitle(Title.title(text((seconds + 1), DARK_RED, BOLD),
                                                 text("Get Ready!", DARK_RED),
                                                 times(Duration.ofMillis(0),
                                                       Duration.ofMillis(500),
                                                       Duration.ofMillis(500))));
                }
            }
        } else {
            gladiator.health = player.getHealth();
        }
        if (tag.useSquads && tag.gameTime < WARM_UP_TICKS) {
            Squad squad = tag.squads.get(gladiator.squad);
            if (!squad.spawn.outset(4, 4, 4).contains(player.getLocation())) {
                player.teleport(findSpawnLocation(player));
                player.sendMessage(text("Please wait until PvP starts!", RED));
                player.playSound(player.getEyeLocation(), Sound.ENTITY_VILLAGER_NO, SoundCategory.MASTER, 1.0f, 1.0f);
            }
        }
    }

    private void tickEnd() {
        tag.endTime += 1;
        if (tag.endTime > END_TICKS) finished = true;
    }

    /**
     * Make the player lose, but keep them on record until the game is
     * over.
     */
    protected void quitGame(Player player) {
        if (tag.state != GameState.PLAY) return;
        final Gladiator gladiator = getGladiator(player);
        if (gladiator != null) gladiator.quitGame();
    }

    /**
     * Called when a gladiator is found to be in another world.
     */
    private void onLeaveWorld(Player player) {
        log(player.getName() + " left the world");
        TitlePlugin.getInstance().setColor(player, null);
        if (plugin().getLobby().isInWorld(player)) Players.resetPlayer(player);
    }

    private Location findSpawnLocation(Player player) {
        final List<Vec3i> players = new ArrayList<>();
        for (Gladiator gladiator : tag.gladiators.values()) {
            if (gladiator.dead || gladiator.gameOver) continue;
            final Player other = gladiator.getPlayer();
            if (other == null) continue;
            players.add(Vec3i.of(other.getLocation()));
        }
        final Squad squad = getSquad(player);
        return squad != null && !spawns.getAreas().isEmpty()
            ? spawns.findLocation(squad.spawn, players)
            : spawns.findLocation(players);
    }

    // Nullable
    private Gladiator getGladiator(Player player) {
        return tag.gladiators.get(player.getUniqueId());
    }

    public Squad getSquad(Player player) {
        if (!tag.useSquads) return null;
        Gladiator gladiator = getGladiator(player);
        if (gladiator == null) return null;
        return tag.squads.get(gladiator.squad);
    }

    protected void endGame() {
        if (tag.state != GameState.PLAY) return;
        if (plugin().saveTag.event) {
            for (Gladiator gladiator : tag.gladiators.values()) {
                plugin().saveTag.addScore(gladiator.uuid, 1);
                if (gladiator.money > 0) {
                    Money.get().give(gladiator.uuid, (double) gladiator.money, plugin(), "PvP Arena");
                    gladiator.money = 0;
                }
            }
        }
        cleanUp();
        tag.endTime = 0;
        log("State END");
        tag.state = GameState.END;
        plugin().saveSaveTag();
        do {
            MinigameMatchCompleteEvent event = new MinigameMatchCompleteEvent(MINIGAME_TYPE);
            if (plugin().saveTag.event) event.addFlags(MinigameFlag.EVENT);
            for (Gladiator gladiator : tag.gladiators.values()) {
                event.addPlayerUuid(gladiator.uuid);
            }
            event.addWinnerUuids(winners);
            event.callEvent();
        } while (false);
        MapReview.start(world, buildWorld).remindAll();
    }

    /**
     * Clean up the game map without deleting the map.
     */
    protected void cleanUp() {
        for (Entity e : removeEntities) e.remove();
        for (Player p : world.getPlayers()) {
            TitlePlugin.getInstance().setColor(p, null);
        }
        removeEntities.clear();
    }

    protected void onPlayerDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        Gladiator gladiator = getGladiator(player);
        if (gladiator == null) return;
        if (tag.specialRule == SpecialRule.CREEPER_REVENGE) {
            Creeper creeper = player.getWorld().spawn(player.getLocation(), Creeper.class, c -> {
                    c.setPersistent(false);
                    c.setRemoveWhenFarAway(true);
                    c.setPowered(true);
                    final double health = 100.0;
                    c.getAttribute(Attribute.MAX_HEALTH).setBaseValue(health);
                    c.setHealth(health);
                });
            removeEntities.add(creeper);
        }
        if (tag.limitedLives) {
            if (gladiator.lives <= 1) {
                gladiator.lives = 0;
                gladiator.gameOver = true;
                player.showTitle(Title.title(text("Game Over", DARK_RED),
                                             text("Wait for the next round", DARK_RED)));
            } else {
                gladiator.lives -= 1;
                if (gladiator.lives == 1) {
                    player.showTitle(Title.title(text("One Life", BLUE),
                                                 text("Last Chance", BLUE)));
                } else {
                    player.showTitle(Title.title(text(gladiator.lives + " Lives", BLUE),
                                                 text("Respawn soon!", BLUE)));
                }
            }
        }
        event.setCancelled(true);
        for (Entity entity : removeEntities) {
            if (entity instanceof Tameable) {
                Tameable tameable = (Tameable) entity;
                if (player.equals(tameable.getOwner())) {
                    entity.remove();
                }
            }
        }
        Players.resetPlayer(player);
        player.setGameMode(GameMode.SPECTATOR);
        if (player.getLastDamageCause() instanceof EntityDamageEvent) {
            EntityDamageEvent lastDamage = (EntityDamageEvent) player.getLastDamageCause();
            switch (lastDamage.getCause()) {
            case VOID:
                player.teleport(world.getSpawnLocation(), TeleportCause.PLUGIN);
            default: break;
            }
        }
        gladiator.dead = true;
        gladiator.respawnCooldown = System.currentTimeMillis() + 5000 + (long) gladiator.deaths * 2000L;
        gladiator.deaths += 1;
        gladiator.respawnCooldownDisplay = 3;
        Player killer = player.getKiller();
        if (killer == null && gladiator.lastDamagedBy != null) {
            killer = Bukkit.getPlayer(gladiator.lastDamagedBy);
        }
        gladiator.lastDamagedBy = null;
        Gladiator gladiator2 = killer != null && !killer.equals(player)
            ? getGladiator(killer)
            : null;
        if (gladiator2 != null) {
            if (tag.specialRule == SpecialRule.HEAL_ON_KILL) {
                killer.setHealth(killer.getAttribute(Attribute.MAX_HEALTH).getValue());
                killer.sendMessage(text("You've been healed", GOLD));
            }
            if (tag.specialRule == SpecialRule.POTION_ON_KILL) {
                List<PotionEffectType> pts = Arrays.asList(PotionEffectType.STRENGTH,
                                                           PotionEffectType.ABSORPTION,
                                                           PotionEffectType.HEALTH_BOOST,
                                                           PotionEffectType.INVISIBILITY,
                                                           PotionEffectType.RESISTANCE);
                PotionEffectType potion = pts.get(random.nextInt(pts.size()));
                killer.addPotionEffect(new PotionEffect(potion, 20 * 30, 1, true, false, true));
                killer.sendMessage(text("You received a potion effect!", GOLD));
            }
            gladiator2.kills += 1;
            if (plugin().saveTag.event) {
                plugin().saveTag.addScore(gladiator2.uuid, 1);
                gladiator2.money += 100;
                plugin().computeHighscore();
            }
            if (tag.winRule == WinRule.MOLE) {
                if (Objects.equals(tag.moleUuid, gladiator.uuid)) {
                    // Mole got killed
                    gladiator2.score += 1;
                    if (tag.useSquads) {
                        tag.squads.get(gladiator2.squad).score += 1;
                    }
                    if (!killer.equals(player)) {
                        tag.moleUuid = gladiator2.uuid;
                        killer.setHealth(killer.getAttribute(Attribute.MAX_HEALTH).getValue());
                        killer.showTitle(Title.title(empty(),
                                                     text("You are the mole!", RED)));
                        killer.sendMessage(text("You are the mole!", RED));
                    } else {
                        tag.moleUuid = null;
                    }
                    player.sendMessage(text("You are no longer the mole", RED));
                } else if (Objects.equals(tag.moleUuid, gladiator2.uuid)) {
                    // Killer is mole: mole killed someone
                    gladiator2.score += 1;
                    if (tag.useSquads) {
                        tag.squads.get(gladiator2.squad).score += 1;
                    }
                }
            } else {
                gladiator2.score += 1;
                if (tag.useSquads) {
                    tag.squads.get(gladiator2.squad).score += 1;
                }
            }
            log(killer.getName() + " killed " + player.getName());
        } else {
            if (tag.winRule == WinRule.MOLE && Objects.equals(gladiator.uuid, tag.moleUuid)) {
                player.sendMessage(text("You are no longer the mole", RED));
                tag.moleUuid = null;
            }
        }
        if (tag.specialRule == SpecialRule.SHUFFLE_ON_KILL && System.currentTimeMillis() > tag.shuffleCooldown) {
            tag.shuffleCooldown = System.currentTimeMillis() + 10000L;
            Bukkit.getScheduler().runTask(plugin(), () -> {
                    List<Location> locs = new ArrayList<>();
                    List<Player> alives = getAlive();
                    for (Player alive : alives) {
                        locs.add(alive.getLocation());
                    }
                    Collections.shuffle(locs, random);
                    int i = 0;
                    for (Player alive : alives) {
                        alive.teleport(locs.get(i++), TeleportCause.PLUGIN);
                    }
                    for (Player target : world.getPlayers()) {
                        target.sendMessage(text("Shuffle!", GREEN));
                    }
                });
        }
    }

    protected void respawn(Player player) {
        Location spawnLocation = findSpawnLocation(player);
        Players.preparePlayer(player);
        player.setGameMode(GameMode.ADVENTURE);
        player.teleport(spawnLocation, TeleportCause.PLUGIN);
    }

    public List<Player> getAlive() {
        return world.getPlayers().stream()
            .filter(p -> p.getGameMode() == GameMode.SURVIVAL || p.getGameMode() == GameMode.ADVENTURE)
            .filter(Player::isValid)
            .collect(Collectors.toList());
    }

    protected void onPlayerHud(PlayerHudEvent event) {
        event.bossbar(PlayerHudPriority.DEFAULT, bossBar);
        List<Component> ls = new ArrayList<>();
        ls.add(PVPArenaPlugin.TITLE);
        Player player = event.getPlayer();
        Gladiator playerGladiator = getGladiator(player);
        Squad playerSquad = playerGladiator != null && tag.useSquads
            ? tag.squads.get(playerGladiator.squad) : null;
        if (games().isSpectator(player)) {
            ls.add(text("Spectating (/spec)", YELLOW));
        }
        if (tag.state == GameState.PLAY) {
            if (playerSquad != null) {
                ls.add(text("Team " + playerSquad.name, playerSquad.getTextColor(), TextDecoration.BOLD));
            }
            ls.add(textOfChildren(text(tiny("win "), GRAY),
                                  text(tag.winRule.displayName, RED)));
            ls.add(text(tiny("scenario"), GRAY));
            ls.add(text(tag.specialRule.displayName, RED));
            if (tag.limitedLives && playerGladiator != null) {
                ls.add(textOfChildren(text("Lives ", GRAY),
                                      text("" + playerGladiator.lives, RED)));
            }
            if (tag.suddenDeath) {
                ls.add(text("Sudden Death", DARK_RED, TextDecoration.BOLD));
            }
        }
        if (tag.useSquads) {
            List<Squad> squads = new ArrayList<>(tag.squads);
            if (tag.limitedLives) {
                Collections.sort(squads, (b, a) -> Integer.compare(a.alive, b.alive));
                for (Squad squad : squads) {
                    ls.add(textOfChildren(text(HEART + squad.alive, RED),
                                          space(),
                                          text(squad.name, squad.getTextColor())));
                }
            } else {
                Collections.sort(squads, (b, a) -> Integer.compare(a.score, b.score));
                for (Squad squad : squads) {
                    ls.add(textOfChildren(text("" + squad.score, WHITE),
                                          space(),
                                          text(HEART + squad.alive, RED),
                                          space(),
                                          text(squad.name, squad.getTextColor())));
                }
            }
        } else {
            List<Gladiator> gladiators = new ArrayList<>(tag.gladiators.values());
            Collections.sort(gladiators, (b, a) -> {
                    int c = Integer.compare(!a.gameOver ? 1 : 0,
                                            !b.gameOver ? 1 : 0);
                    if (c != 0) return c;
                    return tag.winRule == WinRule.LAST_SURVIVOR
                        ? Integer.compare(a.lives, b.lives)
                        : Integer.compare(a.score, b.score);
                });
            for (Gladiator gladiator : gladiators) {
                if (gladiator.gameOver) {
                    ls.add(textOfChildren(text("" + gladiator.score, GREEN),
                                          space(),
                                          text(gladiator.name, DARK_GRAY)));
                } else {
                    int hearts = (int) Math.ceil(gladiator.health * 0.5);
                    TextColor nameColor;
                    if (gladiator.is(player)) {
                        nameColor = GREEN;
                    } else {
                        nameColor = WHITE;
                    }
                    if (tag.limitedLives) {
                        ls.add(textOfChildren(text(HEART + hearts, RED),
                                              (gladiator.lives > 0 ? text("|" + gladiator.lives, BLUE) : empty()),
                                              space(),
                                              text(gladiator.name, nameColor)));
                    } else {
                        ls.add(textOfChildren(text("" + gladiator.score, WHITE),
                                              space(),
                                              text(HEART + hearts, RED),
                                              space(),
                                              text(gladiator.name, nameColor)));
                    }
                }
            }
        }
        event.sidebar(PlayerHudPriority.HIGHEST, ls);
    }

    protected void onEntityDamage(EntityDamageEvent event) {
        if (!isPvpActive()) {
            event.setCancelled(true);
            return;
        }
        if (!(event.getEntity() instanceof Player player)) return;
        Gladiator gladiator = getGladiator(player);
        if (gladiator == null) return;
        if (gladiator.invulnerable > System.currentTimeMillis()) {
            event.setCancelled(true);
        }
    }

    protected void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (tag.state == GameState.PLAY) {
            Bukkit.getScheduler().runTask(plugin(), () -> player.setGameMode(GameMode.SPECTATOR));
        } else {
            Bukkit.getScheduler().runTask(plugin(), () -> player.setGameMode(GameMode.ADVENTURE));
        }
        updateTeamColor(player);
    }

    protected void onPlayerQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        quitGame(player);
    }

    private static Player getPlayerDamager(Entity damager) {
        if (damager == null) {
            return null;
        } else if (damager instanceof Player player) {
            return player;
        } else if (damager instanceof Projectile projectile) {
            if (projectile.getShooter() instanceof Player player) {
                return player;
            }
        } else if (damager instanceof TNTPrimed tnt) {
            if (tnt.getSource() instanceof Player player) {
                return player;
            }
        }
        return null;
    }

    protected void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Firework firework && event.getEntity().equals(firework.getAttachedTo())) {
            event.setCancelled(true);
            return;
        }
        if (event.getEntity() instanceof Player damaged) {
            Gladiator gladiator = getGladiator(damaged);
            if (gladiator == null) {
                event.setCancelled(true);
                return;
            }
            if (gladiator.getKit() == Kit.NINJA) {
                damaged.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 60, 0, true, true, true));
            }
            Player damager = getPlayerDamager(event.getDamager());
            if (damaged.equals(damager)) return;
            if (damager != null) {
                Gladiator gladiatorDamager = getGladiator(damager);
                if (gladiatorDamager == null) {
                    event.setCancelled(true);
                    return;
                }
                if (tag.useSquads && gladiator.squad == gladiatorDamager.squad) {
                    event.setCancelled(true);
                    return;
                } else {
                    // not same squad
                    gladiator.lastDamagedBy = gladiatorDamager.uuid;
                }
            }
            if (gladiator.invulnerable > System.currentTimeMillis()) {
                event.setCancelled(true);
                return;
            }
            if (event.getDamager() instanceof AbstractArrow && tag.specialRule == SpecialRule.ARROW_DOUBLE_DAMAGE) {
                event.setDamage(event.getDamage() * 2.0);
            }
            if (event.getDamager() instanceof AbstractArrow && tag.specialRule == SpecialRule.ARROW_NO_DAMAGE) {
                event.setDamage(0.0);
            }
            if (event.getDamager() instanceof Wolf wolf) {
                if (tag.useSquads) {
                    if (wolf.isTamed() && wolf.getOwner() instanceof Player owner) {
                        if (getSquad(owner) == getSquad(damaged)) {
                            event.setCancelled(true);
                            return;
                        }
                    }
                }
                // if (tag.specialRule == SpecialRule.DOGS_INSTA_KILL) {
                //     event.setDamage(2048.0);
                // }
            }
            if (damager != null && tag.specialRule == SpecialRule.VAMPIRISM) {
                double dmg = event.getFinalDamage();
                double maxHealth = damager.getAttribute(Attribute.MAX_HEALTH).getValue();
                double health = Math.min(maxHealth, damager.getHealth() + dmg * 0.5);
                damager.setHealth(health);
            }
            if (event.getDamager() instanceof AbstractArrow && tag.specialRule == SpecialRule.ARROW_VAMPIRISM) {
                AbstractArrow arrow = (AbstractArrow) event.getDamager();
                if (arrow.getShooter() instanceof Player shooter) {
                    double dmg = event.getFinalDamage();
                    double maxHealth = shooter.getAttribute(Attribute.MAX_HEALTH).getValue();
                    double health = Math.min(maxHealth, shooter.getHealth() + dmg * 0.66);
                    shooter.setHealth(health);
                }
            }
            if (damager != null) {
                Gladiator gladiator2 = getGladiator(damager);
                if (gladiator2 == null) {
                    event.setCancelled(true);
                    return;
                }
                if (tag.useSquads && gladiator.squad == gladiator2.squad) {
                    event.setCancelled(true);
                    return;
                }
                if (damager.equals(damaged)) return;
                for (Entity entity : removeEntities) {
                    if (entity instanceof Tameable) {
                        Tameable tameable = (Tameable) entity;
                        if (tameable.isTamed() && Objects.equals(tameable.getOwnerUniqueId(), damaged.getUniqueId())) {
                            tameable.setTarget(damager);
                        }
                    }
                }
                if (tag.winRule == WinRule.MOLE) {
                    if (Objects.equals(damager.getUniqueId(), tag.moleUuid)) {
                        event.setDamage(event.getDamage() * 2.0);
                    } else if (Objects.equals(damaged.getUniqueId(), tag.moleUuid)) {
                        event.setDamage(event.getDamage() * 0.5);
                    } else {
                        event.setDamage(event.getDamage() * 0.25);
                    }
                }
            }
        }
    }

    protected void onProjectileLaunch(ProjectileLaunchEvent event) {
        if (!isPvpActive()) {
            event.setCancelled(true);
            return;
        }
        if (!event.getEntity().getWorld().equals(world)) return;
        Projectile projectile = event.getEntity();
        if (projectile.getShooter() instanceof Player) {
            Player player = (Player) projectile.getShooter();
            if (player.getGameMode() == GameMode.SPECTATOR) {
                projectile.remove();
                event.setCancelled(true);
                return;
            }
        }
        projectile.setPersistent(false);
        if (projectile instanceof AbstractArrow arrow) {
            arrow.setPickupStatus(AbstractArrow.PickupStatus.CREATIVE_ONLY);
        }
    }

    protected void onPlayerItemDamage(PlayerItemDamageEvent event) {
        if (tag.state != GameState.PLAY) return;
        if (!event.getPlayer().getWorld().equals(world)) return;
        event.setCancelled(true);
    }

    protected void onPlayerInteract(PlayerInteractEvent event) {
        switch (event.getAction()) {
        case RIGHT_CLICK_BLOCK:
        case RIGHT_CLICK_AIR:
            break;
        default: return;
        }
        if (!event.hasItem()) return;
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.SPECTATOR) return;
        Gladiator gladiator = getGladiator(player);
        if (gladiator == null || gladiator.dead || gladiator.gameOver) return;
        ItemStack item = event.getItem();
        if (item == null) return;
        if (KitItem.isKitItem(item)) {
            event.setCancelled(true);
            if (gladiator.dead || gladiator.gameOver) return;
            new KitMenu(this, player, gladiator).open();
        } else if (item.getType() == Material.TNT) {
            if (!isPvpActive()) {
                return;
            }
            if (player.getCooldown(Material.TNT) > 0) {
                event.setCancelled(true);
                return;
            }
            player.setCooldown(Material.TNT, player.isGliding() ? 100 : 60);
            event.setCancelled(true);
            item.subtract(1);
            Location loc = player.getEyeLocation();
            TNTPrimed tnt = loc.getWorld().spawn(loc.add(loc.getDirection()), TNTPrimed.class, e -> {
                    e.setFuseTicks(4 * 20);
                    e.setSource(player);
                    e.setVelocity(loc.getDirection());
                    e.setYield((float) 6.0f);
                });
            if (tnt == null) return;
            player.getWorld().playSound(player.getLocation(), Sound.ENTITY_WITCH_THROW, SoundCategory.PLAYERS, 0.75f, 0.8f);
            removeEntities.add(tnt);
        }
    }

    protected void onPlayerTeam(PlayerTeamQuery query) {
        if (!tag.useSquads || tag.squads == null) return;
        List<PlayerTeamQuery.Team> teams = new ArrayList<>();
        for (Squad squad : tag.squads) {
            PlayerTeamQuery.Team team = new PlayerTeamQuery
                .Team("pvparena:" + squad.name.toLowerCase(),
                      text(squad.name, squad.getTextColor()),
                      squad.getTextColor());
            teams.add(team);
        }
        for (Gladiator gladiator : tag.gladiators.values()) {
            if (gladiator.squad < 0 || gladiator.squad >= teams.size()) continue;
            Squad squad = tag.squads.get(gladiator.squad);
            Player player = gladiator.getPlayer();
            if (player == null || !player.getWorld().equals(world)) continue;
            query.setTeam(player, teams.get(gladiator.squad));
        }
    }

    protected void onEntityTarget(EntityTargetEvent event) {
        if (!isPvpActive()) {
            event.setCancelled(true);
            return;
        }
        if (event.getEntity() instanceof Wolf wolf) {
            if (tag.useSquads && wolf.isTamed() && wolf.getOwner() instanceof Player owner && event.getTarget() instanceof Player target) {
                if (getSquad(owner) == getSquad(target)) {
                    event.setCancelled(true);
                }
            }
        }
    }

    /**
     * Cancel the effect of evil potions on teammates or benefitial
     * potions on enemies.
     *
     * We assume that each cloud only has either harmful or beneficial
     * effects.  This may not be the case for Turtle Master.
     */
    protected void onAreaEffectCloudApply(AreaEffectCloudApplyEvent event) {
        if (tag.state != GameState.PLAY) return;
        if (!(event.getEntity().getSource() instanceof Player thrower)) return;
        PotionEffectType.Category category = PotionEffectType.Category.NEUTRAL;
        if (event.getEntity().getBasePotionType() != null) {
            for (PotionEffect potionEffect : event.getEntity().getBasePotionType().getPotionEffects()) {
                category = potionEffect.getType().getEffectCategory();
            }
        }
        for (PotionEffect potionEffect : event.getEntity().getCustomEffects()) {
            category = potionEffect.getType().getEffectCategory();
        }
        for (Iterator<LivingEntity> iter = event.getAffectedEntities().iterator(); iter.hasNext();) {
            if (!(iter.next() instanceof Player target)) continue;
            if (tag.useSquads) {
                final Squad a = getSquad(thrower);
                final Squad b = getSquad(target);
                if (a != null && a.equals(b)) {
                    if (category == PotionEffectType.Category.HARMFUL) {
                        iter.remove();
                    }
                } else {
                    if (category == PotionEffectType.Category.BENEFICIAL) {
                        iter.remove();
                    }
                }
            } else {
                if (target.equals(thrower)) {
                    if (category == PotionEffectType.Category.HARMFUL) {
                        iter.remove();
                    }
                } else {
                    if (category == PotionEffectType.Category.BENEFICIAL) {
                        iter.remove();
                    }
                }
            }
        }
    }

    protected void onInventoryOpen(InventoryOpenEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;
        if (player.getGameMode() == GameMode.SPECTATOR) return;
        if (player.getGameMode() == GameMode.CREATIVE) return;
        Gladiator gladiator = getGladiator(player);
        if (gladiator == null) return;
        if (event.getInventory().getHolder() instanceof BlockInventoryHolder) {
            event.setCancelled(true);
        }
    }

    protected void onPlayerLaunchProjectile(PlayerLaunchProjectileEvent event) {
        final Player player = event.getPlayer();
        final Gladiator gladiator = getGladiator(player);
        if (gladiator == null) return;
        final Material mat = event.getItemStack().getType();
        switch (mat) {
        case LINGERING_POTION:
        case POTION: // ???
        case SPLASH_POTION:
            break;
        default: return;
        }
        if (player.getCooldown(mat) > 0) {
            event.setCancelled(true);
            return;
        }
        if (gladiator.kit == Kit.HEALER) {
            player.setCooldown(mat, 200);
        } else {
            player.setCooldown(mat, 100);
        }
        event.setShouldConsume(false);
    }

    protected void onEntityPotionEffect(EntityPotionEffectEvent event) {
        if (!(event.getEntity() instanceof Player healer)) return;
        final Gladiator gladiator = getGladiator(healer);
        if (gladiator == null) return;
        if (gladiator.getKit() != Kit.HEALER) return;
        if (!tag.useSquads) return;
        if (event.getCause() != EntityPotionEffectEvent.Cause.POTION_DRINK) return;
        for (Player other : world.getPlayers()) {
            if (healer == other) continue;
            final Gladiator otherGladiator = getGladiator(other);
            if (otherGladiator == null || gladiator.squad != otherGladiator.squad) continue;
            other.addPotionEffect(event.getNewEffect());
            other.sendMessage(text("You received a " + snakeToCamelCase(" ", event.getNewEffect().getType().getKey().getKey()) + " from " + healer.getName(), GREEN));
        }
    }
}
