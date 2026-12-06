package com.haligali.messenger.data;

import com.haligali.messenger.model.Msg;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

public class MsgOrderTest {
    private static Msg msg(long ts, String id) {
        Msg m = new Msg();
        m.timestamp = ts;
        m.id = id;
        return m;
    }

    @Test public void insertSortedKeepsChronologicalOrder() {
        List<Msg> list = new ArrayList<>();
        MsgOrder.insertSorted(list, msg(300L, "c"));
        MsgOrder.insertSorted(list, msg(100L, "a"));
        MsgOrder.insertSorted(list, msg(200L, "b"));
        assertEquals("a", list.get(0).id);
        assertEquals("b", list.get(1).id);
        assertEquals("c", list.get(2).id);
    }

    @Test public void equalTimestampsUseIdAsTieBreaker() {
        List<Msg> list = new ArrayList<>();
        MsgOrder.insertSorted(list, msg(100L, "b"));
        MsgOrder.insertSorted(list, msg(100L, "a"));
        MsgOrder.insertSorted(list, msg(100L, "c"));
        assertEquals("a", list.get(0).id);
        assertEquals("b", list.get(1).id);
        assertEquals("c", list.get(2).id);
    }

    @Test public void insertAtBothEnds() {
        List<Msg> list = new ArrayList<>();
        MsgOrder.insertSorted(list, msg(500L, "b"));
        MsgOrder.insertSorted(list, msg(100L, "a"));
        MsgOrder.insertSorted(list, msg(900L, "d"));
        MsgOrder.insertSorted(list, msg(700L, "c"));
        assertEquals(4, list.size());
        for (int i = 1; i < list.size(); i++) {
            assertTrue(MsgOrder.CHRONOLOGICAL.compare(list.get(i - 1), list.get(i)) <= 0);
        }
    }

    @Test public void nullIdsDoNotCrash() {
        List<Msg> list = new ArrayList<>();
        MsgOrder.insertSorted(list, msg(2L, null));
        MsgOrder.insertSorted(list, msg(1L, null));
        assertEquals(2, list.size());
        assertEquals(1L, list.get(0).timestamp);
        assertEquals(2L, list.get(1).timestamp);
    }
}
