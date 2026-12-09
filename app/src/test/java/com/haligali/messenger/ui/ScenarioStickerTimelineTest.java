package com.haligali.messenger.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ScenarioStickerTimelineTest {
    @Test public void catEntersCrossesScratchesAndExitsInOrder() {
        assertEquals(ScenarioStickerTimeline.Phase.ENTER, ScenarioStickerTimeline.phaseAt(0.05f));
        assertEquals(ScenarioStickerTimeline.Phase.CROSS, ScenarioStickerTimeline.phaseAt(0.45f));
        assertEquals(ScenarioStickerTimeline.Phase.SCRATCH, ScenarioStickerTimeline.phaseAt(0.72f));
        assertEquals(ScenarioStickerTimeline.Phase.EXIT, ScenarioStickerTimeline.phaseAt(0.95f));
    }

    @Test public void catStartsAndEndsOutsideChatAndCrossesVisibleWidth() {
        assertTrue(ScenarioStickerTimeline.catX(0f, 600f, 80f) < 0f);
        assertTrue(ScenarioStickerTimeline.catX(1f, 600f, 80f) > 600f);
        assertTrue(ScenarioStickerTimeline.catX(0.45f, 600f, 80f) > 0f);
        assertTrue(ScenarioStickerTimeline.catX(0.45f, 600f, 80f) < 600f);
    }
}
