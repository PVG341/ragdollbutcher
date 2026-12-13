package com.ragdollbutcher.registry;

import com.ragdollbutcher.RagdollButcher;
import com.ragdollbutcher.block.entity.ButcherTableBlockEntity;
import com.ragdollbutcher.block.entity.MeatHookBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Block entity registry for Ragdoll Butcher.
 */
public final class ModBlockEntities {
    private ModBlockEntities() {}

    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, RagdollButcher.MOD_ID);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ButcherTableBlockEntity>> BUTCHER_TABLE =
            BLOCK_ENTITIES.register(
                    "butcher_table",
                    () -> BlockEntityType.Builder.of(ButcherTableBlockEntity::new, ModBlocks.BUTCHER_TABLE.get())
                            .build(null)
            );

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<MeatHookBlockEntity>> MEAT_HOOK =
            BLOCK_ENTITIES.register(
                    "meat_hook",
                    () -> BlockEntityType.Builder.of(MeatHookBlockEntity::new, ModBlocks.MEAT_HOOK.get())
                            .build(null)
            );
}
