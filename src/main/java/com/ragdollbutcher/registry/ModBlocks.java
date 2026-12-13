package com.ragdollbutcher.registry;

import com.ragdollbutcher.RagdollButcher;
import com.ragdollbutcher.block.MeatHookBlock;
import com.ragdollbutcher.block.ModularButcherTableBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Block registry for Ragdoll Butcher.
 */
public final class ModBlocks {
    private ModBlocks() {}

    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(RagdollButcher.MOD_ID);

    public static final DeferredBlock<ModularButcherTableBlock> BUTCHER_TABLE = BLOCKS.registerBlock(
            "butcher_table",
            ModularButcherTableBlock::new,
            BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WOOD)
                    .strength(2.5f)
                    .sound(SoundType.WOOD)
                    .noOcclusion()
    );

    public static final DeferredBlock<MeatHookBlock> MEAT_HOOK = BLOCKS.registerBlock(
            "meat_hook",
            MeatHookBlock::new,
            BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(3.0f)
                    .sound(SoundType.METAL)
                    .noOcclusion()
    );
}
