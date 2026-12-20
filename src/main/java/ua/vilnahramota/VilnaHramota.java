package ua.vilnahramota;

import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;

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
    }
}
