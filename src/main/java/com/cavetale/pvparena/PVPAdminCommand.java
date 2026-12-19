package com.cavetale.pvparena;

import com.cavetale.core.command.AbstractCommand;
import com.cavetale.core.command.CommandArgCompleter;
import com.cavetale.core.command.CommandNode;
import com.cavetale.core.command.CommandWarn;
import com.cavetale.core.playercache.PlayerCache;
import com.cavetale.fam.trophy.Highscore;
import com.cavetale.mytems.item.trophy.TrophyCategory;
import com.winthier.creative.BuildWorld;
import com.winthier.kit.Kits;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import static net.kyori.adventure.text.Component.text;
import static net.kyori.adventure.text.format.NamedTextColor.*;

public final class PVPAdminCommand extends AbstractCommand<PVPArenaPlugin> {
    protected PVPAdminCommand(final PVPArenaPlugin plugin) {
        super(plugin, "pvpadmin");
    }

    @Override
    protected void onEnable() {
        rootNode.addChild("start").arguments("<map> [win] [special]")
            .completers(CommandArgCompleter.supplyList(() -> {
                        List<String> result = new ArrayList<>();
                        for (BuildWorld buildWorld : BuildWorld.findMinigameWorlds(plugin.MINIGAME_TYPE, false)) {
                            result.add(buildWorld.getPath());
                        }
                        return result;
                    }),
                CommandArgCompleter.enumLowerList(WinRule.class),
                CommandArgCompleter.enumLowerList(SpecialRule.class))
            .description("Start a game")
            .senderCaller(this::start);
        rootNode.addChild("stop").denyTabCompletion()
            .description("Stop the game you are in, or all games")
            .senderCaller(this::stop);
        rootNode.addChild("save").denyTabCompletion()
            .description("Save to disk")
            .senderCaller(this::save);
        rootNode.addChild("load").denyTabCompletion()
            .description("Load settings and scores from disk")
            .senderCaller(this::load);
        rootNode.addChild("rule").arguments("<rule>")
            .completers(CommandArgCompleter.enumLowerList(SpecialRule.class))
            .description("Set the rule of the current game")
            .senderCaller(this::rule);
        rootNode.addChild("areas").denyTabCompletion()
            .description("Print areas info")
            .senderCaller(this::areas);
        rootNode.addChild("event").arguments("<value>")
            .completers(CommandArgCompleter.BOOLEAN)
            .description("Set event mode")
            .senderCaller(this::event);
        rootNode.addChild("pause").arguments("<value>")
            .completers(CommandArgCompleter.BOOLEAN)
            .description("Set pause mode")
            .senderCaller(this::pause);
        rootNode.addChild("givekit").arguments("<player>")
            .completers(CommandArgCompleter.NULL)
            .description("Give a kit item")
            .senderCaller(this::givekit);
        rootNode.addChild("debug").arguments("<value>")
            .completers(CommandArgCompleter.BOOLEAN)
            .description("Set debug mode")
            .senderCaller(this::debug);
        // Score
        CommandNode scoreNode = rootNode.addChild("score")
            .description("Score subcommands");
        scoreNode.addChild("reset").denyTabCompletion()
            .description("Reset scores")
            .senderCaller(this::scoreReset);
        scoreNode.addChild("add").arguments("<player> <amount>")
            .completers(CommandArgCompleter.PLAYER_CACHE,
                        CommandArgCompleter.integer(i -> i != 0))
            .description("Add scores")
            .senderCaller(this::scoreAdd);
        scoreNode.addChild("reward").denyTabCompletion()
            .description("Give score rewards")
            .senderCaller(this::scoreReward);
    }

    private boolean start(CommandSender sender, String[] args) {
        if (args.length != 1 && args.length != 3) return false;
        final BuildWorld buildWorld;
        buildWorld = BuildWorld.findWithPath(args[0]);
        if (buildWorld == null || buildWorld.getRow().parseMinigame() != plugin.MINIGAME_TYPE) {
            throw new CommandWarn("PvP Arena map not found: " + args[0]);
        }
        final Games games = plugin.getGames();
        final WinRule winRule = args.length == 3
            ? CommandArgCompleter.requireEnum(WinRule.class, args[1])
            : games.randomWinRule();
        final SpecialRule specialRule = args.length == 3
            ? CommandArgCompleter.requireEnum(SpecialRule.class, args[2])
            : games.randomSpecialRule();
        if (games.getEligible(games.getAvailablePlayers()).size() < games.getMinPlayers()) {
            throw new CommandWarn("Not enough players outside of ongoing games");
        }
        games.startGame(buildWorld, winRule, specialRule);
        sender.sendMessage(text("Game started!", YELLOW));
        return true;
    }

    private void stop(CommandSender sender) {
        final Game game = findGame(sender);
        final List<Game> games = game != null ? List.of(game) : plugin.getGames().getAll();
        if (games.isEmpty()) throw new CommandWarn("There is no game");
        for (Game it : games) {
            plugin.getGames().stopGame(it);
            sender.sendMessage(text("Game stopped: " + it.getBuildWorld().getName(), YELLOW));
        }
    }

    /**
     * Find the game the sender is in.
     * @return the game or null
     */
    private Game findGame(CommandSender sender) {
        return sender instanceof Player player
            ? plugin.getGames().getGameIn(player.getWorld())
            : null;
    }

    /**
     * Find the game the sender is in, or else the only one there is.
     */
    private Game requireGame(CommandSender sender) {
        final Game game = findGame(sender);
        if (game != null) return game;
        final List<Game> games = plugin.getGames().getAll();
        if (games.isEmpty()) throw new CommandWarn("There is no game");
        if (games.size() > 1) throw new CommandWarn("There are several games. Join the world of one of them first");
        return games.get(0);
    }

    private void save(CommandSender sender) {
        plugin.saveSaveTag();
        sender.sendMessage(text("Tag saved", YELLOW));
    }

    private void load(CommandSender sender) {
        plugin.loadSaveTag();
        sender.sendMessage(text("Tag loaded", YELLOW));
    }

    private boolean rule(CommandSender sender, String[] args) {
        if (args.length != 1) return false;
        final Game game = requireGame(sender);
        game.tag.specialRule = CommandArgCompleter.requireEnum(SpecialRule.class, args[0]);
        plugin.saveSaveTag();
        sender.sendMessage(text("SpecialRule = " + game.tag.specialRule, AQUA));
        return true;
    }

    private void areas(CommandSender sender) {
        sender.sendMessage(text("AreasFile: " + Json.serialize(requireGame(sender).getSpawns().getAreasFile()), AQUA));
    }

    private boolean event(CommandSender sender, String[] args) {
        if (args.length > 1) return false;
        if (args.length >= 1) {
            plugin.saveTag.event = CommandArgCompleter.requireBoolean(args[0]);
            plugin.saveSaveTag();
        }
        sender.sendMessage(text("Event Mode: " + plugin.saveTag.event, YELLOW));
        return true;
    }

    private boolean pause(CommandSender sender, String[] args) {
        if (args.length > 1) return false;
        if (args.length >= 1) {
            plugin.saveTag.pause = CommandArgCompleter.requireBoolean(args[0]);
            plugin.saveSaveTag();
        }
        sender.sendMessage(text("Pause Mode: " + plugin.saveTag.pause, YELLOW));
        return true;
    }

    private boolean givekit(CommandSender sender, String[] args) {
        if (args.length != 1) return false;
        Player target = CommandArgCompleter.requirePlayer(args[0]);
        target.getInventory().addItem(KitItem.spawnKitItem());
        sender.sendMessage(text("Kit given to " + target.getName(), YELLOW));
        return true;
    }

    private boolean debug(CommandSender sender, String[] args) {
        if (args.length > 1) return false;
        if (args.length >= 1) {
            plugin.saveTag.debug = CommandArgCompleter.requireBoolean(args[0]);
            plugin.saveSaveTag();
        }
        sender.sendMessage(text("Debug Mode: " + plugin.saveTag.debug, YELLOW));
        return true;
    }

    private void scoreReset(CommandSender sender) {
        plugin.saveTag.scores.clear();
        plugin.saveSaveTag();
        plugin.computeHighscore();
        sender.sendMessage(text("Scores reset", AQUA));
    }

    private boolean scoreAdd(CommandSender sender, String[] args) {
        if (args.length != 2) return false;
        PlayerCache target = CommandArgCompleter.requirePlayerCache(args[0]);
        int value = CommandArgCompleter.requireInt(args[1], i -> i != 0);
        plugin.saveTag.addScore(target.uuid, value);
        plugin.saveSaveTag();
        plugin.computeHighscore();
        sender.sendMessage(text("Score of " + target.name + " adjusted by " + value, AQUA));
        return true;
    }

    private void scoreReward(CommandSender sender) {
        int res = Highscore.reward(
            plugin.saveTag.scores,
            "pvp_arena",
            TrophyCategory.SWORD,
            PVPArenaPlugin.TITLE,
            hi -> "You earned " + hi.score + " point" + (hi.score == 1 ? "" : "s")
        );
        sender.sendMessage(text(res + " players rewarded", AQUA));
        Highscore.rewardMoneyWithFeedback(sender, plugin, plugin.saveTag.scores, "PvP Arena");
        Kits.autoCreateKit(sender, "pvp_arena", plugin.saveTag.scores.keySet());
    }
}
