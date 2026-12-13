package com.ragdollbutcher.data;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;

/**
 * Corpse size categories governing Meat Hook eligibility, Modular Butcher Table minimum area,
 * shoulder carry capability, and movement weight penalties.
 */
public enum SizeTier implements StringRepresentable {
    SMALL("small", 1, 1, true, true, 0.0f),
    MEDIUM("medium", 2, 1, true, true, 0.15f),
    LARGE("large", 3, 3, false, false, 0.45f),
    COLOSSAL("colossal", 5, 5, false, false, 0.65f);

    public static final Codec<SizeTier> CODEC = StringRepresentable.fromEnum(SizeTier::values);

    private final String serializedName;
    private final int minTableWidth;
    private final int minTableLength;
    private final boolean defaultCanHang;
    private final boolean defaultCanCarry;
    private final float defaultWeight;

    SizeTier(String serializedName, int minTableWidth, int minTableLength,
             boolean defaultCanHang, boolean defaultCanCarry, float defaultWeight) {
        this.serializedName = serializedName;
        this.minTableWidth = minTableWidth;
        this.minTableLength = minTableLength;
        this.defaultCanHang = defaultCanHang;
        this.defaultCanCarry = defaultCanCarry;
        this.defaultWeight = defaultWeight;
    }

    @Override
    public String getSerializedName() {
        return serializedName;
    }

    public int minTableWidth() {
        return minTableWidth;
    }

    public int minTableLength() {
        return minTableLength;
    }

    public boolean defaultCanHang() {
        return defaultCanHang;
    }

    public boolean defaultCanCarry() {
        return defaultCanCarry;
    }

    public float defaultWeight() {
        return defaultWeight;
    }

    /**
     * Heuristic classification for modded entities lacking an explicit ButcherProfile.
     */
    public static SizeTier fromDimensions(float width, float height) {
        if (width >= 3.0f || height >= 3.4f) {
            return COLOSSAL;
        }
        if (width >= 1.5f || height >= 2.2f) {
            return LARGE;
        }
        if (width >= 0.65f || height >= 0.9f) {
            return MEDIUM;
        }
        return SMALL;
    }
}
