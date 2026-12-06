package com.haligali.messenger.pet;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import static org.junit.Assert.*;

public class PetRulesTest {
    private static final long T = 1_700_000_000_000L;
    private static final long MIN = 60_000L;

    private static PetState pet(PetKind kind) {
        PetState s = PetState.create(kind, "Test", T);
        s.lastDecayMs = T;
        return s;
    }

    @Test public void decay_isOnePointPerInterval() {
        PetState s = pet(PetKind.MEOWS);
        assertEquals(0, PetRules.decay(s, T + 11 * MIN));
        assertEquals(1, PetRules.decay(s, T + 12 * MIN));
        assertEquals(69, s.hunger);
        assertEquals(2, PetRules.decay(s, T + 36 * MIN));
        assertEquals(67, s.mood);
        assertEquals(67, s.energy);
    }

    @Test public void decay_isClampedAndCappedOffline() {
        PetState s = pet(PetKind.SPARK);
        s.hunger = 3; s.mood = 2; s.energy = 1;
        s.lastDecayMs = T - 40L * 24 * 60 * MIN;
        int ticks = PetRules.decay(s, T);
        assertTrue(ticks > 0);
        assertEquals(0, s.hunger);
        assertEquals(0, s.mood);
        assertEquals(0, s.energy);
    }

    @Test public void feed_cooldownAndFavouriteBonus() {
        PetState s = pet(PetKind.MEOWS);
        assertEquals("favorite", PetRules.feed(s, Food.FISH, T).replyKey);
        assertEquals(88, s.hunger);
        assertEquals(90, s.mood);
        PetResult tooSoon = PetRules.feed(s, Food.APPLE, T + 2 * MIN);
        assertFalse(tooSoon.ok);
        assertTrue(tooSoon.cooldownMs > 0);
        assertEquals("feed", PetRules.feed(s, Food.APPLE, T + 4 * MIN + 1).replyKey);
        assertEquals(98, s.mood);
    }

    @Test public void play_cooldownAndEnergyCost() {
        PetState s = pet(PetKind.PUFFY);
        assertTrue(PetRules.play(s, T).ok);
        assertEquals(82, s.mood);
        assertEquals(66, s.energy);
        assertFalse(PetRules.play(s, T + 5_000).ok);
        assertTrue(PetRules.play(s, T + 20_000 + 1).ok);
        assertEquals(62, s.energy);
    }

    @Test public void sleep_restoresEnergyAndSetsTimer() {
        PetState s = pet(PetKind.SPARK);
        s.energy = 10;
        assertTrue(PetRules.sleep(s, T).ok);
        assertEquals(65, s.energy);
        assertEquals(T + PetConfig.SLEEP_DURATION_MS, s.sleepingUntilMs);
        assertFalse(PetRules.sleep(s, T + 10_000).ok);
    }

    @Test public void visit_countsDaysRewardsAndLongAbsence() {
        PetState s = pet(PetKind.MEOWS);
        s.lastVisitMs = T;
        PetRules.noteVisit(s, T);
        assertEquals(1, s.daysTogether);
        PetRules.noteVisit(s, T + 3L * 24 * 60 * MIN);
        assertEquals(4, s.daysTogether);
        assertEquals(1, s.accessory);
        s.mood = 80;
        PetRules.noteVisit(s, T + 10L * 24 * 60 * MIN);
        assertTrue(s.cheerBonus);
        assertEquals(PetConfig.SAD_THRESHOLD, s.mood);
        assertEquals("favorite", PetRules.feed(s, Food.FISH, T + 10L * 24 * 60 * MIN).replyKey);
        assertEquals(PetConfig.SAD_THRESHOLD + 40, s.mood); // doubled favourite gain
        assertFalse(s.cheerBonus);
    }

    @Test public void status_respectsNightDndHungerSadAndHappy() {
        PetState s = pet(PetKind.MEOWS);
        assertEquals(PetRules.Status.SLEEPING, PetRules.status(s, T, 23, false));
        assertEquals(PetRules.Status.SLEEPING, PetRules.status(s, T, 12, true));
        s.hunger = 20;
        assertEquals(PetRules.Status.HUNGRY, PetRules.status(s, T, 12, false));
        s.hunger = 70; s.mood = 10;
        assertEquals(PetRules.Status.SAD, PetRules.status(s, T, 12, false));
        s.mood = 90;
        assertEquals(PetRules.Status.HAPPY, PetRules.status(s, T, 12, false));
    }

    @Test public void notifications_daytimeOnlyAndAtMostTwo() {
        long today = PetRules.dayIndex(T);
        assertFalse(PetRules.canNotify(8, today, today - 1, 0));
        assertFalse(PetRules.canNotify(22, today, today - 1, 0));
        assertTrue(PetRules.canNotify(12, today, today - 1, 0));
        assertFalse(PetRules.canNotify(12, today, today, 0));
        assertFalse(PetRules.canNotify(12, today, today - 1, PetConfig.NOTIFY_MAX_PER_DAY));
    }

    @Test public void island_layout_keepsMenuIdsAndAddsPetAsSeparateLayer() throws Exception {
        File f = new File("src/main/res/layout/island.xml");
        assertTrue("island layout must exist", f.exists());
        String xml = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        for (String id : new String[]{"tabWall", "tabChats", "tabShop", "tabSettings",
                "icWall", "icChats", "icShopTab", "icSettings", "badgeChats", "badgeShop"}) {
            assertTrue("menu id lost: " + id, xml.contains("@+id/" + id));
        }
        assertTrue("pet layer must be present", xml.contains("@+id/islandPet"));
        int petIndex = xml.indexOf("@+id/islandPet");
        assertTrue("pet layer must be declared", petIndex > 0);
        String petTag = xml.substring(petIndex, xml.indexOf("/>", petIndex));
        assertTrue("pet must be centered on the island bar",
                petTag.contains("top|center_horizontal"));
        assertTrue("pet feet must align with the bar top (negative top margin)",
                petTag.contains("layout_marginTop=\"-"));
        assertTrue("island must allow the overlay to draw outside", xml.contains("clipChildren=\"false\""));
        // The pet view is declared after the menu container: it is an overlay, not a menu item.
        assertTrue(xml.indexOf("@+id/islandPet") > xml.indexOf("@+id/tabSettings"));
    }
}
