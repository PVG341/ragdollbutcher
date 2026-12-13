package com.ragdollbutcher.compat.kubejs;

import com.ragdollbutcher.RagdollButcher;
import com.ragdollbutcher.data.ButcherProfile;
import com.ragdollbutcher.data.SizeTier;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;

import javax.annotation.Nullable;
import java.util.Locale;
import java.util.Optional;

/**
 * Mutable fluent builder used by KubeJS scripts to define or customize {@link ButcherProfile} entries.
 */
public final class ButcherProfileBuilder {
    private final Optional<ResourceLocation> entity;
    private final Optional<TagKey<EntityType<?>>> entityTag;
    private SizeTier sizeTier;
    private int minTableWidth;
    private int minTableLength;
    private boolean canHang;
    private boolean canCarry;
    private boolean canDrag;
    private boolean canCart;
    private float weight;
    private int steps;
    private ResourceLocation toolTag;
    private boolean autoSplitMobLoot;
    private Optional<ResourceLocation> fieldLootTable;
    private Optional<ResourceLocation> stationBonusLootTable;
    private float stationBonusMultiplier;
    private int bloodColor;

    private ButcherProfileBuilder(Optional<ResourceLocation> entity,
                                  Optional<TagKey<EntityType<?>>> entityTag,
                                  ButcherProfile seed) {
        this.entity = entity;
        this.entityTag = entityTag;
        this.sizeTier = seed.sizeTier();
        this.minTableWidth = seed.minTableWidth();
        this.minTableLength = seed.minTableLength();
        this.canHang = seed.canHang();
        this.canCarry = seed.canCarry();
        this.canDrag = seed.canDrag();
        this.canCart = seed.canCart();
        this.weight = seed.weight();
        this.steps = seed.steps();
        this.toolTag = seed.toolTag();
        this.autoSplitMobLoot = seed.autoSplitMobLoot();
        this.fieldLootTable = seed.fieldLootTable();
        this.stationBonusLootTable = seed.stationBonusLootTable();
        this.stationBonusMultiplier = seed.stationBonusMultiplier();
        this.bloodColor = seed.bloodColor();
    }

    public static ButcherProfileBuilder fromEntity(ResourceLocation entityId) {
        ButcherProfile seed = BuiltInRegistries.ENTITY_TYPE.getOptional(entityId)
                .map(ButcherProfile::defaultFor)
                .orElseGet(() -> ButcherProfile.defaultFor(EntityType.PIG));
        return new ButcherProfileBuilder(Optional.of(entityId), Optional.empty(), seed);
    }

    public static ButcherProfileBuilder fromExisting(ResourceLocation entityId, ButcherProfile existing) {
        return new ButcherProfileBuilder(Optional.of(entityId), Optional.empty(), existing);
    }

    public static ButcherProfileBuilder fromEntityTag(TagKey<EntityType<?>> entityTag) {
        ButcherProfile seed = ButcherProfile.defaultFor(EntityType.PIG);
        return new ButcherProfileBuilder(Optional.empty(), Optional.of(entityTag), seed);
    }

    public ButcherProfileBuilder sizeTier(String tierName) {
        if (tierName == null) {
            return this;
        }
        try {
            SizeTier tier = SizeTier.valueOf(tierName.trim().toUpperCase(Locale.ROOT));
            this.sizeTier = tier;
            this.minTableWidth = tier.minTableWidth();
            this.minTableLength = tier.minTableLength();
            this.canHang = tier.defaultCanHang();
            this.canCarry = tier.defaultCanCarry();
            this.weight = tier.defaultWeight();
        } catch (IllegalArgumentException ignored) {
            RagdollButcher.LOGGER.warn("Ignoring unknown KubeJS sizeTier '{}'", tierName);
        }
        return this;
    }

    public ButcherProfileBuilder minTable(int width, int length) {
        this.minTableWidth = Math.max(1, width);
        this.minTableLength = Math.max(1, length);
        return this;
    }

    public ButcherProfileBuilder minTableWidth(int width) {
        this.minTableWidth = Math.max(1, width);
        return this;
    }

    public ButcherProfileBuilder minTableLength(int length) {
        this.minTableLength = Math.max(1, length);
        return this;
    }

    public ButcherProfileBuilder canHang(boolean canHang) {
        this.canHang = canHang;
        return this;
    }

    public ButcherProfileBuilder canCarry(boolean canCarry) {
        this.canCarry = canCarry;
        return this;
    }

    public ButcherProfileBuilder canDrag(boolean canDrag) {
        this.canDrag = canDrag;
        return this;
    }

    public ButcherProfileBuilder canCart(boolean canCart) {
        this.canCart = canCart;
        return this;
    }

    public ButcherProfileBuilder weight(float weight) {
        this.weight = Mth.clamp(weight, 0.0f, 1.0f);
        return this;
    }

    public ButcherProfileBuilder steps(int steps) {
        this.steps = Mth.clamp(steps, 1, 32);
        return this;
    }

    public ButcherProfileBuilder toolTag(String tagId) {
        if (tagId == null || tagId.isBlank()) {
            return this;
        }
        String normalized = tagId.trim();
        if (normalized.startsWith("#")) {
            normalized = normalized.substring(1);
        }
        ResourceLocation parsed = ResourceLocation.tryParse(normalized);
        if (parsed != null) {
            this.toolTag = parsed;
        }
        return this;
    }

    public ButcherProfileBuilder autoSplitMobLoot(boolean autoSplitMobLoot) {
        this.autoSplitMobLoot = autoSplitMobLoot;
        return this;
    }

    public ButcherProfileBuilder fieldLootTable(@Nullable String lootTableId) {
        this.fieldLootTable = parseOptionalId(lootTableId);
        return this;
    }

    public ButcherProfileBuilder stationBonusLootTable(@Nullable String lootTableId) {
        this.stationBonusLootTable = parseOptionalId(lootTableId);
        return this;
    }

    public ButcherProfileBuilder stationBonusMultiplier(float multiplier) {
        this.stationBonusMultiplier = Mth.clamp(multiplier, 1.0f, 10.0f);
        return this;
    }

    public ButcherProfileBuilder bloodColor(String hexColor) {
        if (hexColor == null || hexColor.isBlank()) {
            return this;
        }
        String trimmed = hexColor.trim();
        if (trimmed.startsWith("#")) {
            trimmed = trimmed.substring(1);
        } else if (trimmed.startsWith("0x") || trimmed.startsWith("0X")) {
            trimmed = trimmed.substring(2);
        }
        try {
            this.bloodColor = Integer.parseUnsignedInt(trimmed, 16) & 0xFFFFFF;
        } catch (NumberFormatException ignored) {
            RagdollButcher.LOGGER.warn("Ignoring invalid KubeJS bloodColor '{}'", hexColor);
        }
        return this;
    }

    public ButcherProfileBuilder bloodColor(int rgb) {
        this.bloodColor = rgb & 0xFFFFFF;
        return this;
    }

    public ButcherProfile build() {
        return new ButcherProfile(
                this.entity,
                this.entityTag,
                this.sizeTier,
                this.minTableWidth,
                this.minTableLength,
                this.canHang,
                this.canCarry,
                this.canDrag,
                this.canCart,
                this.weight,
                this.steps,
                this.toolTag,
                this.autoSplitMobLoot,
                this.fieldLootTable,
                this.stationBonusLootTable,
                this.stationBonusMultiplier,
                this.bloodColor
        );
    }

    private static Optional<ResourceLocation> parseOptionalId(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(ResourceLocation.tryParse(raw.trim()));
    }
}
