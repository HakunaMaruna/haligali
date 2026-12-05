package com.haligali.messenger.pet;

/** Feed options. Every character has one favourite (see {@link PetKind#favoriteFood}). */
public enum Food {
    APPLE("🍎"),
    FISH("🐟"),
    CAKE("🍰"),
    BUG("🐛");

    public final String emoji;

    Food(String emoji) { this.emoji = emoji; }
}
