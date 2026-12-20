package ua.vilnahramota.core.state;

import java.util.Optional;

/**
 * Чотири показники з записника (сценарій, «Довіра й закони міста»).
 * Ідентифікатори ті самі, що в ефекті add_scale (TECH_SPEC 4.2) і в /vg scale (9.4).
 */
public enum Scale {
    TRUST_ZLATA("trust_zlata"),
    RESPECT_CITY("respect_city"),
    PATIENCE_HANNA("patience_hanna"),
    ANGER_BARON("anger_baron");

    private final String id;

    Scale(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public static Optional<Scale> byId(String id) {
        for (Scale scale : values()) {
            if (scale.id.equals(id)) {
                return Optional.of(scale);
            }
        }
        return Optional.empty();
    }
}
