package com.haligali.messenger.pet;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Silent, content-free event bus. Messenger code only reports "a message arrived / was sent";
 * no chat text, peer or message body ever enters the pet feature.
 */
public final class PetBus {
    public enum Reaction { INCOMING, OUTGOING, DND, CARE }

    public interface Listener {
        void onReaction(Reaction reaction);
        void onSettingsChanged();
    }

    private static final List<Listener> LISTENERS = new CopyOnWriteArrayList<>();

    private PetBus() {}

    public static void register(Listener l) { if (l != null) LISTENERS.add(l); }
    public static void unregister(Listener l) { LISTENERS.remove(l); }

    public static void incoming() { emit(Reaction.INCOMING); }
    public static void outgoing() { emit(Reaction.OUTGOING); }
    public static void dnd() { emit(Reaction.DND); }
    public static void care() { emit(Reaction.CARE); }
    public static void settingsChanged() {
        for (Listener l : LISTENERS) safe(() -> l.onSettingsChanged());
    }

    private static void emit(Reaction r) {
        for (Listener l : LISTENERS) safe(() -> l.onReaction(r));
    }

    private static void safe(Runnable r) {
        try { r.run(); } catch (Throwable ignored) {}
    }
}
