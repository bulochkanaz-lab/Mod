package ua.vilnahramota.core;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** TECH_SPEC 2.6, правило 1: core імпортує лише java.* і com.mojang.serialization.*. */
class CoreImportsTest {
    private static final List<String> ALLOWED = List.of("java.", "com.mojang.serialization.", "ua.vilnahramota.core.");

    @Test
    void coreDependsOnlyOnJavaAndDfu() throws IOException {
        Path core = Path.of(System.getProperty("vilnahramota.coreSources", "src/main/java/ua/vilnahramota/core"));
        assertTrue(Files.isDirectory(core), "core sources not found: " + core.toAbsolutePath());

        List<String> violations = new ArrayList<>();
        try (Stream<Path> files = Files.walk(core)) {
            List<Path> sources = files.filter(path -> path.toString().endsWith(".java")).toList();
            assertTrue(sources.size() > 10, "too few core sources found: " + sources.size());
            for (Path file : sources) {
                List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
                for (int n = 0; n < lines.size(); n++) {
                    String line = lines.get(n).trim();
                    if (line.startsWith("//") || line.startsWith("*") || line.startsWith("/*")) {
                        continue;
                    }
                    String where = core.relativize(file) + ":" + (n + 1) + " " + line;
                    if (line.startsWith("import ")) {
                        String target = line.substring("import ".length()).replace("static ", "").trim();
                        if (ALLOWED.stream().noneMatch(target::startsWith)) {
                            violations.add(where);
                        }
                    } else if (line.contains("net.minecraft") || line.contains("net.neoforged")) {
                        violations.add(where);
                    }
                }
            }
        }

        assertEquals(List.of(), violations);
    }
}
