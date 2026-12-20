package ua.vilnahramota;

import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;
import ua.vilnahramota.server.command.VgCommand;
import ua.vilnahramota.server.content.ContentLoader;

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
    }
}
