package com.ragdollbutcher.registry;

import com.ragdollbutcher.RagdollButcher;
import com.ragdollbutcher.menu.ButcherStationMenu;
import com.ragdollbutcher.menu.CorpseLootMenu;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Menu registry for Ragdoll Butcher.
 */
public final class ModMenus {
    private ModMenus() {}

    public static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(Registries.MENU, RagdollButcher.MOD_ID);

    public static final DeferredHolder<MenuType<?>, MenuType<CorpseLootMenu>> CORPSE_LOOT = MENUS.register(
            "corpse_loot",
            () -> IMenuTypeExtension.create(CorpseLootMenu::fromNetwork)
    );

    public static final DeferredHolder<MenuType<?>, MenuType<ButcherStationMenu>> BUTCHER_STATION = MENUS.register(
            "butcher_station",
            () -> IMenuTypeExtension.create(ButcherStationMenu::fromNetwork)
    );
}
