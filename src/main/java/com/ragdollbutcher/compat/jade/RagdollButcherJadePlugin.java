package com.ragdollbutcher.compat.jade;

import com.ragdollbutcher.RagdollButcher;
import com.ragdollbutcher.block.MeatHookBlock;
import com.ragdollbutcher.block.ModularButcherTableBlock;
import com.ragdollbutcher.block.entity.ButcherTableBlockEntity;
import com.ragdollbutcher.block.entity.MeatHookBlockEntity;
import com.ragdollbutcher.entity.CorpseEntity;
import net.minecraft.world.entity.Entity;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaCommonRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;

/**
 * Jade plugin displaying live info for corpses, Modular Butcher Tables, Meat Hooks,
 * and corpse-hauling AstikorCarts carts. Loaded only when Jade is installed.
 */
@WailaPlugin(RagdollButcher.MOD_ID)
public final class RagdollButcherJadePlugin implements IWailaPlugin {
    @Override
    public void register(IWailaCommonRegistration registration) {
        registration.registerBlockDataProvider(ButcherTableJadeProvider.INSTANCE, ButcherTableBlockEntity.class);
        registration.registerBlockDataProvider(MeatHookJadeProvider.INSTANCE, MeatHookBlockEntity.class);
        registration.registerEntityDataProvider(AstikorCartJadeProvider.INSTANCE, Entity.class);
    }

    @Override
    public void registerClient(IWailaClientRegistration registration) {
        registration.registerEntityComponent(CorpseJadeProvider.INSTANCE, CorpseEntity.class);
        registration.registerBlockComponent(ButcherTableJadeProvider.INSTANCE, ModularButcherTableBlock.class);
        registration.registerBlockComponent(MeatHookJadeProvider.INSTANCE, MeatHookBlock.class);
        registration.registerEntityComponent(AstikorCartJadeProvider.INSTANCE, Entity.class);
    }
}
