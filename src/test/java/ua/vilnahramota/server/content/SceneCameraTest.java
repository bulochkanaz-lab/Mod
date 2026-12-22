package ua.vilnahramota.server.content;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import org.junit.jupiter.api.Test;
import ua.vilnahramota.core.content.Scene;
import ua.vilnahramota.core.content.TestBalance;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Клієнт вантажить і малює світ навколо тіла героя, а не навколо камери сцени. Тож камера, що відлетіла надто
 * далеко, показує порожнє небо: так поїздка з розділу 1 не показувала ні мосту з вагою, ні луків тростини.
 */
class SceneCameraTest {
    /** Вісім чанків: сцену видно, навіть якщо гравець зменшив дальність огляду до восьми. */
    private static final double LIMIT = 8 * 16;

    private static final Path STORY = TestBalance.resources().resolve("data/vilna_hramota/story");

    @Test
    void theCameraStaysNearTheHero() throws IOException {
        List<String> far = new ArrayList<>();
        try (var files = Files.list(STORY.resolve("scenes"))) {
            for (Path file : files.sorted().toList()) {
                far.addAll(farShots(Scene.CODEC.parse(JsonOps.INSTANCE,
                        JsonParser.parseString(Files.readString(file))).getOrThrow()));
            }
        }
        assertTrue(far.isEmpty(), () -> "камера бачить незавантажений світ:\n  " + String.join("\n  ", far));
    }

    private static List<String> farShots(Scene scene) throws IOException {
        List<String> far = new ArrayList<>();
        double[] hero = null; // до першого teleport невідомо, де стоїть герой
        double[] camera = null;
        for (int n = 0; n < scene.steps().size(); n++) {
            Scene.Action action = scene.steps().get(n).action();
            if (action instanceof Scene.Teleport move && move.target().equals(Scene.PLAYER)) {
                hero = anchor(move.anchor());
            } else if (action instanceof Scene.Camera move) {
                double[] to = anchor(move.to());
                if (move.ride()) {
                    hero = to; // герой їде разом із камерою: на початку відрізка він уже на його кінці
                    camera = move.seconds() == 0 ? to : camera;
                }
                if (hero != null && to != null) {
                    double distance = Math.max(distance(hero, to), camera == null ? 0 : distance(hero, camera));
                    if (distance > LIMIT) {
                        far.add(scene.id() + ", крок " + (n + 1) + ": " + move.to() + ", " + Math.round(distance)
                                + " блоків від героя");
                    }
                }
                camera = to;
            }
        }
        return far;
    }

    private static double distance(double[] a, double[] b) {
        return Math.hypot(a[0] - b[0], a[1] - b[1]);
    }

    /** x і z якоря з map.json. null, якщо це гравець або NPC. */
    private static double[] anchor(String id) throws IOException {
        JsonObject anchors = JsonParser.parseString(Files.readString(STORY.resolve("zones/map.json")))
                .getAsJsonObject().getAsJsonObject("anchors");
        if (!anchors.has(id)) {
            return null;
        }
        JsonArray pos = anchors.getAsJsonObject(id).getAsJsonArray("pos");
        return new double[]{pos.get(0).getAsDouble(), pos.get(2).getAsDouble()};
    }
}
