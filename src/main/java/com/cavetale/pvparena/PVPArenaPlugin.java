package com.cavetale.pvparena;

import com.cavetale.core.event.minigame.MinigameMatchType;
import com.cavetale.fam.trophy.Highscore;
import com.cavetale.mytems.Mytems;
import com.cavetale.mytems.item.trophy.TrophyCategory;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import net.kyori.adventure.text.Component;
import org.bukkit.plugin.java.JavaPlugin;
import static net.kyori.adventure.text.Component.text;
import static net.kyori.adventure.text.Component.textOfChildren;
import static net.kyori.adventure.text.format.NamedTextColor.*;
import static net.kyori.adventure.text.format.TextColor.color;
import static net.kyori.adventure.text.format.TextDecoration.*;

@Getter
public final class PVPArenaPlugin extends JavaPlugin {
    protected static PVPArenaPlugin instance;
    public static final String PERM_PLAYER = "pvparena.pvparena";
    public static final String PERM_ADMIN = "pvparena.admin";
    public static final String PERM_STREAMER = "group.streamer";
    public static final Component TITLE = textOfChildren(Mytems.LETTER_P,
                                                         Mytems.LETTER_V,
                                                         Mytems.LETTER_P,
                                                         text("A", color(0xff2200), BOLD),
                                                         text("r", color(0xff562a), BOLD),
                                                         text("e", color(0xff8955), BOLD),
                                                         text("n", color(0xffbd7f), BOLD),
                                                         text("a", color(0xfff0a9), BOLD));
    public static final Component PVP = textOfChildren(Mytems.LETTER_P,
                                                       Mytems.LETTER_V,
                                                       Mytems.LETTER_P);
    public static final MinigameMatchType MINIGAME_TYPE = MinigameMatchType.PVP_ARENA;
    // Components
    private final Games games = new Games();
    private final Lobby lobby = new Lobby();
    private final GameListener gameListener = new GameListener();
    // Saving
    protected SaveTag saveTag;
    // Highscores
    protected List<Highscore> highscore = List.of();
    protected List<Component> highscoreLines = List.of();

    @Override
    public void onLoad() {
        instance = this;
    }

    @Override
    public void onEnable() {
        reloadConfig();
        saveDefaultConfig();
        getCommand("spectator").setExecutor(new SpectatorCommand(this));
        new PVPAdminCommand(this).enable();
        new PVPArenaCommand(this).enable();
        loadSaveTag();
        games.enable();
        gameListener.enable();
    }

    @Override
    public void onDisable() {
        if (saveTag == null) return;
        saveSaveTag();
        games.disable();
    }

    protected void loadSaveTag() {
        saveTag = Json.load(new File(getDataFolder(), "save.json"), SaveTag.class, SaveTag::new);
        computeHighscore();
    }

    protected void saveSaveTag() {
        saveTag.games = games.getAll().stream().map(game -> game.tag).toList();
        Json.save(new File(getDataFolder(), "save.json"), saveTag);
    }

    protected void computeHighscore() {
        highscore = Highscore.of(saveTag.scores);
        highscoreLines = Highscore.sidebar(highscore, TrophyCategory.SWORD);
    }

    protected List<String> getWorldList() {
        return new ArrayList<>(getConfig().getStringList("worlds"));
    }

    public static PVPArenaPlugin plugin() {
        return instance;
    }
}
