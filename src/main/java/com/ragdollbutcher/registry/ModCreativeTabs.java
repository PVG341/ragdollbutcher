package com.ragdollbutcher.registry;

import com.ragdollbutcher.RagdollButcher;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Creative tab for Ragdoll Butcher blocks and tools.
 */
public final class ModCreativeTabs {
    private ModCreativeTabs() {}

    public static final DeferredRegister<CreativeModeTab> CREATIVE_MODE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, RagdollButcher.MOD_ID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> MAIN_TAB = CREATIVE_MODE_TABS.register(
            "main",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup." + RagdollButcher.MOD_ID))
                    .icon(() -> new ItemStack(ModItems.BUTCHER_KNIFE.get()))
                    .displayItems((parameters, output) -> {
                        output.accept(ModItems.BUTCHER_KNIFE.get());
                        output.accept(ModItems.TOW_ROPE.get());
                        output.accept(ModItems.BUTCHER_TABLE.get());
                        output.accept(ModItems.MEAT_HOOK.get());
                        output.accept(ModItems.TALLOW.get());
                    })
                    .build()
    );
}
