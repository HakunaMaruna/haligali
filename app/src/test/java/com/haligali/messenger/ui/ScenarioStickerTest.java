package com.haligali.messenger.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ScenarioStickerTest {
    @Test public void parsesVersionedScenarioSticker() {
        String json = "{"
                + "\"type\":\"hg.scenario-sticker\","
                + "\"version\":1,"
                + "\"stickerId\":\"cat\","
                + "\"scenarioId\":\"cat.enter-cross-scratch\","
                + "\"scenarioVersion\":1,"
                + "\"fallback\":\"🐱\""
                + "}";
        ScenarioSticker sticker = ScenarioSticker.parse(json);
        assertNotNull(sticker);
        assertEquals("cat", sticker.stickerId);
        assertEquals("cat.enter-cross-scratch", sticker.scenarioId);
        assertEquals(1, sticker.scenarioVersion);
        assertEquals("🐱", sticker.fallback);
    }

    @Test public void rejectsMalformedOrUnsupportedPayloads() {
        assertNull(ScenarioSticker.parse("hello"));
        assertNull(ScenarioSticker.parse("{\"type\":\"hg.scenario-sticker\",\"version\":2}"));
        assertNull(ScenarioSticker.parse("{\"type\":\"hg.scenario-sticker\",\"version\":1}"));
        assertNull(ScenarioSticker.parse("{broken"));
        assertFalse(ScenarioSticker.isScenario("hello"));
    }

    @Test public void rejectsUnsafeIdentifiersAndOversizedPayloads() {
        assertNull(ScenarioSticker.parse("{\"type\":\"hg.scenario-sticker\",\"version\":1,"
                + "\"stickerId\":\"../cat\",\"scenarioId\":\"cat.enter-cross-scratch\"}"));
        assertNull(ScenarioSticker.parse("{\"type\":\"hg.scenario-sticker\",\"version\":1,"
                + "\"stickerId\":\"cat\",\"scenarioId\":\"cat.enter-cross-scratch\",\"fallback\":\"x\"}"
                + " ".repeat(5000)));
    }

    @Test public void createsCatEnterCrossScratchScenario() {
        ScenarioSticker sticker = ScenarioSticker.createCatEnterCrossScratch();
        assertEquals("cat", sticker.stickerId);
        assertEquals("cat.enter-cross-scratch", sticker.scenarioId);
        assertTrue(ScenarioStickerRegistry.supports(sticker));
        assertEquals("cat.enter-cross-scratch", ScenarioStickerRegistry.scenarioFor(sticker).id);
    }
}
