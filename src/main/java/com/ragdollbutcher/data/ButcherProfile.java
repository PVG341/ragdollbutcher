package com.ragdollbutcher.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.ragdollbutcher.RagdollButcher;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;

import java.util.Optional;

/**
 * Data-driven configuration describing how an entity's corpse behaves when moved or butchered.
 */
public record ButcherProfile(
        Optional<ResourceLocation> entity,
        Optional<TagKey<EntityType<?>>> entityTag,
        SizeTier sizeTier,
        int minTableWidth,
        int minTableLength,
        boolean canHang,
        boolean canCarry,
        boolean canDrag,
        boolean canCart,
        float weight,
        int steps,
        ResourceLocation toolTag,
        boolean autoSplitMobLoot,
        Optional<ResourceLocation> fieldLootTable,
        Optional<ResourceLocation> stationBonusLootTable,
        float stationBonusMultiplier,
        int bloodColor
) {
    private static final ResourceLocation DEFAULT_TOOL_TAG = RagdollButcher.id("butcher_knives");
    private static final int DEFAULT_BLOOD_COLOR = 0x9E1B1B;

    private static final Codec<Integer> HEX_COLOR_CODEC = Codec.STRING.comapFlatMap(raw -> {
        String trimmed = raw.trim();
        if (trimmed.startsWith("#")) {
            trimmed = trimmed.substring(1);
        } else if (trimmed.startsWith("0x") || trimmed.startsWith("0X")) {
            trimmed = trimmed.substring(2);
        }
        try {
            return DataResult.success(Integer.parseUnsignedInt(trimmed, 16) & 0xFFFFFF);
        } catch (NumberFormatException e) {
            return DataResult.error(() -> "Invalid hex color: " + raw);
        }
    }, color -> String.format("#%06X", color & 0xFFFFFF));

    private record TargetSpec(
            Optional<ResourceLocation> entity,
            Optional<TagKey<EntityType<?>>> entityTag
    ) {
        static final MapCodec<TargetSpec> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                ResourceLocation.CODEC.optionalFieldOf("entity").forGetter(TargetSpec::entity),
                TagKey.hashedCodec(Registries.ENTITY_TYPE).optionalFieldOf("entity_tag").forGetter(TargetSpec::entityTag)
        ).apply(instance, TargetSpec::new));
    }

    private record BodySpec(
            SizeTier sizeTier,
            Optional<Integer> minTableWidth,
            Optional<Integer> minTableLength,
            Optional<Boolean> canHang,
            Optional<Boolean> canCarry,
            boolean canDrag,
            boolean canCart,
            Optional<Float> weight
    ) {
        static final MapCodec<BodySpec> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                SizeTier.CODEC.optionalFieldOf("size_tier", SizeTier.MEDIUM).forGetter(BodySpec::sizeTier),
                Codec.INT.optionalFieldOf("min_table_width").forGetter(BodySpec::minTableWidth),
                Codec.INT.optionalFieldOf("min_table_length").forGetter(BodySpec::minTableLength),
                Codec.BOOL.optionalFieldOf("can_hang").forGetter(BodySpec::canHang),
                Codec.BOOL.optionalFieldOf("can_carry").forGetter(BodySpec::canCarry),
                Codec.BOOL.optionalFieldOf("can_drag", true).forGetter(BodySpec::canDrag),
                Codec.BOOL.optionalFieldOf("can_cart", true).forGetter(BodySpec::canCart),
                Codec.FLOAT.optionalFieldOf("weight").forGetter(BodySpec::weight)
        ).apply(instance, BodySpec::new));
    }

    private record HarvestSpec(
            int steps,
            ResourceLocation toolTag,
            boolean autoSplitMobLoot,
            Optional<ResourceLocation> fieldLootTable,
            Optional<ResourceLocation> stationBonusLootTable,
            float stationBonusMultiplier,
            int bloodColor
    ) {
        static final MapCodec<HarvestSpec> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                Codec.intRange(1, 32).optionalFieldOf("steps", 3).forGetter(HarvestSpec::steps),
                ResourceLocation.CODEC.optionalFieldOf("tool_tag", DEFAULT_TOOL_TAG).forGetter(HarvestSpec::toolTag),
                Codec.BOOL.optionalFieldOf("auto_split_mob_loot", true).forGetter(HarvestSpec::autoSplitMobLoot),
                ResourceLocation.CODEC.optionalFieldOf("field_loot_table").forGetter(HarvestSpec::fieldLootTable),
                ResourceLocation.CODEC.optionalFieldOf("station_bonus_loot_table").forGetter(HarvestSpec::stationBonusLootTable),
                Codec.floatRange(1.0f, 10.0f).optionalFieldOf("station_bonus_multiplier", 2.0f)
                        .forGetter(HarvestSpec::stationBonusMultiplier),
                HEX_COLOR_CODEC.optionalFieldOf("blood_color", DEFAULT_BLOOD_COLOR).forGetter(HarvestSpec::bloodColor)
        ).apply(instance, HarvestSpec::new));
    }

    public static final Codec<ButcherProfile> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            TargetSpec.MAP_CODEC.forGetter(p -> new TargetSpec(p.entity(), p.entityTag())),
            BodySpec.MAP_CODEC.forGetter(p -> new BodySpec(
                    p.sizeTier(),
                    Optional.of(p.minTableWidth()),
                    Optional.of(p.minTableLength()),
                    Optional.of(p.canHang()),
                    Optional.of(p.canCarry()),
                    p.canDrag(),
                    p.canCart(),
                    Optional.of(p.weight())
            )),
            HarvestSpec.MAP_CODEC.forGetter(p -> new HarvestSpec(
                    p.steps(),
                    p.toolTag(),
                    p.autoSplitMobLoot(),
                    p.fieldLootTable(),
                    p.stationBonusLootTable(),
                    p.stationBonusMultiplier(),
                    p.bloodColor()
            ))
    ).apply(instance, (target, body, harvest) -> {
        SizeTier tier = body.sizeTier();
        return new ButcherProfile(
                target.entity(),
                target.entityTag(),
                tier,
                body.minTableWidth().orElse(tier.minTableWidth()),
                body.minTableLength().orElse(tier.minTableLength()),
                body.canHang().orElse(tier.defaultCanHang()),
                body.canCarry().orElse(tier.defaultCanCarry()),
                body.canDrag(),
                body.canCart(),
                body.weight().orElse(tier.defaultWeight()),
                harvest.steps(),
                harvest.toolTag(),
                harvest.autoSplitMobLoot(),
                harvest.fieldLootTable(),
                harvest.stationBonusLootTable(),
                harvest.stationBonusMultiplier(),
                harvest.bloodColor()
        );
    }));

    public static ButcherProfile defaultFor(EntityType<?> entityType) {
        SizeTier tier = SizeTier.fromDimensions(entityType.getWidth(), entityType.getHeight());
        return new ButcherProfile(
                Optional.empty(),
                Optional.empty(),
                tier,
                tier.minTableWidth(),
                tier.minTableLength(),
                tier.defaultCanHang(),
                tier.defaultCanCarry(),
                true,
                true,
                tier.defaultWeight(),
                switch (tier) {
                    case SMALL -> 2;
                    case MEDIUM -> 3;
                    case LARGE -> 5;
                    case COLOSSAL -> 8;
                },
                DEFAULT_TOOL_TAG,
                true,
                Optional.empty(),
                Optional.empty(),
                2.0f,
                DEFAULT_BLOOD_COLOR
        );
    }
}
