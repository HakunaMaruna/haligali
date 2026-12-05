package com.haligali.messenger.pet;

/** The three available island companions. Kept free of Android dependencies so it can be unit tested. */
public enum PetKind {
    MEOWS(0, "Мяумс", "Meows", Food.FISH),
    SPARK(1, "Искра", "Spark", Food.CAKE),
    PUFFY(2, "Пуфик", "Puffy", Food.BUG);

    public final int id;
    public final String nameRu;
    public final String nameEn;
    public final Food favoriteFood;

    PetKind(int id, String nameRu, String nameEn, Food favoriteFood) {
        this.id = id;
        this.nameRu = nameRu;
        this.nameEn = nameEn;
        this.favoriteFood = favoriteFood;
    }

    public static PetKind fromId(int id) {
        for (PetKind k : values()) if (k.id == id) return k;
        return MEOWS;
    }

    public String displayName(boolean russian) {
        return russian ? nameRu : nameEn;
    }
}
