package ua.vilnahramota.core.content;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Справжній balance.json мода для тестів. Правила читають числа з Balance.current(),
 * тож тести перевіряють саме ті числа, з якими грає гравець.
 */
public final class TestBalance {
    private TestBalance() {
    }

    /** Ресурси мода: src/main/resources (системну властивість ставить build.gradle). */
    public static Path resources() {
        return Path.of(System.getProperty("vilnahramota.resources", "src/main/resources"));
    }

    public static Path balanceFile() {
        return resources().resolve("data/vilna_hramota/story/balance.json");
    }

    public static JsonElement json() {
        try (Reader reader = Files.newBufferedReader(balanceFile(), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static Balance load() {
        return Balance.CODEC.parse(JsonOps.INSTANCE, json()).getOrThrow();
    }

    /** Ставить справжній баланс як поточний. */
    public static void install() {
        Balance.install(load());
    }
}
