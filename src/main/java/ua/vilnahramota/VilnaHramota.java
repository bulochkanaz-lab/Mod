package ua.vilnahramota;

import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import ua.vilnahramota.client.hud.QuestHints;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;
import ua.vilnahramota.server.command.VgCommand;
import ua.vilnahramota.network.Packets;
import ua.vilnahramota.server.content.ContentLoader;
import ua.vilnahramota.server.npc.NpcDirector;
import ua.vilnahramota.server.scene.SceneRunner;
import ua.vilnahramota.server.story.DialogueService;
import ua.vilnahramota.server.story.QuestService;
import ua.vilnahramota.server.story.ChapterOne;
import ua.vilnahramota.server.story.StoryClock;
import ua.vilnahramota.server.story.StorySync;
import ua.vilnahramota.server.world.Blueprints;
import ua.vilnahramota.server.world.WorldCommands;
import ua.vilnahramota.server.world.ZoneProtection;
import ua.vilnahramota.server.world.NightGrowth;
import ua.vilnahramota.server.world.ZoneService;

/**
 * Точка входу мода «Вільна грамота».
 *
 * М0: каркас. Логіка з'явиться в наступних модулях.
 */
@Mod(VilnaHramota.MOD_ID)
public final class VilnaHramota {
    public static final String MOD_ID = "vilna_hramota";
    public static final Logger LOGGER = LogUtils.getLogger();

    public VilnaHramota(IEventBus modEventBus, ModContainer modContainer) {
        // Реєстрації на шині мода (modEventBus) і на NeoForge.EVENT_BUS
        // додаватимуться тут у наступних модулях. Поки порожньо.
        LOGGER.info("Вільна грамота: мод завантажено (М0, каркас)");

        // М1: команди розробника /vg. StoryService окремої реєстрації не потребує.
        NeoForge.EVENT_BUS.addListener(VgCommand::register);

        // М2: контент історії з data/vilna_hramota/story/, під час запуску світу й після /reload.
        NeoForge.EVENT_BUS.addListener(ContentLoader::register);

        // М3: карта, якорі й захист сюжетного світу.
        NeoForge.EVENT_BUS.register(ZoneService.class);
        NeoForge.EVENT_BUS.addListener(WorldCommands::register);
        NeoForge.EVENT_BUS.register(ZoneProtection.class);

        // М4: персонажі, розклад і реакції на репліки.
        NpcDirector.register(modEventBus);

        // М5: розмови. Пакети реєструються на шині мода, сесії стежать за виходом гравця й зупинкою сервера.
        modEventBus.addListener(Packets::register);
        NeoForge.EVENT_BUS.register(DialogueService.class);
        NeoForge.EVENT_BUS.register(SceneRunner.class);

        // М7: завдання й те, що бачить HUD і журнал.
        NeoForge.EVENT_BUS.register(QuestService.class);
        NeoForge.EVENT_BUS.register(StorySync.class);
        Blueprints.register(modEventBus);
        modContainer.registerConfig(ModConfig.Type.CLIENT, QuestHints.SPEC);

        // М8: календар, сон із прогнозом, «Зачекати» й точки повернення.
        NeoForge.EVENT_BUS.register(StoryClock.class);
        NeoForge.EVENT_BUS.register(NightGrowth.class);

        // М9: розділ 1 «Ніхто»: лицарі, темниця, торг.
        NeoForge.EVENT_BUS.register(ChapterOne.class);
    }
}
