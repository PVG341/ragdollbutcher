package com.ragdollbutcher.registry;

import com.ragdollbutcher.RagdollButcher;
import com.ragdollbutcher.item.ButcherKnifeItem;
import com.ragdollbutcher.item.TowRopeItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Item registry for Ragdoll Butcher.
 */
public final class ModItems {
    private ModItems() {}

    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(RagdollButcher.MOD_ID);

    public static final DeferredItem<BlockItem> BUTCHER_TABLE =
            ITEMS.registerSimpleBlockItem(ModBlocks.BUTCHER_TABLE);

    public static final DeferredItem<BlockItem> MEAT_HOOK =
            ITEMS.registerSimpleBlockItem(ModBlocks.MEAT_HOOK);

    public static final DeferredItem<Item> BUTCHER_KNIFE = ITEMS.registerItem(
            "butcher_knife",
            ButcherKnifeItem::new,
            new Item.Properties().stacksTo(1).durability(250).attributes(ButcherKnifeItem.createAttributes())
    );

    public static final DeferredItem<Item> TOW_ROPE = ITEMS.registerItem(
            "tow_rope",
            TowRopeItem::new,
            new Item.Properties().stacksTo(1).durability(128)
    );

    public static final DeferredItem<Item> TALLOW = ITEMS.registerSimpleItem(
            "tallow",
            new Item.Properties()
    );
}
