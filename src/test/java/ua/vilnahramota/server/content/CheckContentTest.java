package ua.vilnahramota.server.content;

import org.junit.jupiter.api.Test;
import ua.vilnahramota.core.content.TestBalance;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * checkContent (TECH_SPEC 4.5): справжній контент мода з src/main/resources проходить перевірку.
 * Якщо цей тест падає, падає й збірка: виправ файли зі списку в повідомленні.
 */
class CheckContentTest {
    @Test
    void shippedContentPassesCheckContent() {
        Path resources = TestBalance.resources();
        List<String> problems = ContentFiles.check(
                ContentFiles.read(resources.resolve("data/vilna_hramota/story")),
                resources.resolve("assets/vilna_hramota/lang/uk_ua.json"),
                resources.resolve("assets/vilna_hramota/sounds.json"));

        assertTrue(problems.isEmpty(), () -> "checkContent: контент зламано (" + problems.size() + "):\n  "
                + String.join("\n  ", problems));
    }
}
