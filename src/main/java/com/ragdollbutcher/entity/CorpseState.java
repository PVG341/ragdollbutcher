package com.ragdollbutcher.entity;

/**
 * Lifecycle placement state for a CorpseEntity.
 */
public enum CorpseState {
    GROUND,
    DRAGGING,
    CARRIED,
    TABLE,
    HOOK,
    CART;

    /**
     * Corpses placed on a Butcher Table, Meat Hook, or AstikorCart pause their despawn timer.
     */
    public boolean isPreserved() {
        return this == TABLE || this == HOOK || this == CART;
    }

    /**
     * Only ground and actively dragged corpses maintain a live Ragdollified physics body.
     */
    public boolean usesPhysicsRagdoll() {
        return this == GROUND || this == DRAGGING;
    }

    public static CorpseState byOrdinal(int ordinal) {
        CorpseState[] values = values();
        return ordinal >= 0 && ordinal < values.length ? values[ordinal] : GROUND;
    }
}
