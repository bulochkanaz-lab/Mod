package ua.vilnahramota.core.content;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;

/** Розбір JSON у тестах контенту. */
final class Json {
    private Json() {
    }

    static <T> T parse(Codec<T> codec, String json) {
        return codec.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow();
    }

    /** Повідомлення про помилку розбору; падає, якщо розбір удався. */
    static <T> String error(Codec<T> codec, String json) {
        DataResult<T> result = codec.parse(JsonOps.INSTANCE, JsonParser.parseString(json));
        return result.error().map(DataResult.Error::message)
                .orElseThrow(() -> new AssertionError("Expected an error for " + json));
    }

    static <T> T roundTrip(Codec<T> codec, T value) {
        JsonElement encoded = codec.encodeStart(JsonOps.INSTANCE, value).getOrThrow();
        return codec.parse(JsonOps.INSTANCE, encoded).getOrThrow();
    }
}
