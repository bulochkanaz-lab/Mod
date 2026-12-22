package ua.vilnahramota.server.story;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Ім'я для писаря повернеться у фіналі, тож коди форматування й зайві пробіли прибираються. */
class ChapterOneNameTest {
    @Test
    void namesAreCleanedForTheBook() {
        assertEquals("Максим", ChapterOne.clean("  Максим  "));
        assertEquals("Максим Сокіл", ChapterOne.clean("Максим \t  Сокіл"));
        assertEquals("Максим", ChapterOne.clean("Ма§кс\u0007им"));
        assertEquals("", ChapterOne.clean("   "));
        assertEquals(32, ChapterOne.clean("я".repeat(40)).length());
    }
}
