package com.ragdollbutcher.compat.jade;

import com.ragdollbutcher.RagdollButcher;
import com.ragdollbutcher.compat.astikorcarts.AstikorCartCompat;
import com.ragdollbutcher.entity.CorpseEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import snownee.jade.api.EntityAccessor;
import snownee.jade.api.IEntityComponentProvider;
import snownee.jade.api.IServerDataProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.config.IPluginConfig;

import java.util.List;

/**
 * Displays corpse cargo capacity and loaded corpse names on supported AstikorCarts carts in Jade.
 */
public enum AstikorCartJadeProvider implements IEntityComponentProvider, IServerDataProvider<EntityAccessor> {
    INSTANCE;

    public static final ResourceLocation UID = RagdollButcher.id("astikor_cart_info");
    private static final String KEY_CAPACITY = "CartCap";
    private static final String KEY_USED = "CartUsed";
    private static final String KEY_CORPSES = "LoadedNames";

    @Override
    public ResourceLocation getUid() {
        return UID;
    }

    @Override
    public boolean shouldRequestData(EntityAccessor accessor) {
        return AstikorCartCompat.isSupportedCart(accessor.getEntity());
    }

    @Override
    public void appendServerData(CompoundTag data, EntityAccessor accessor) {
        Entity cart = accessor.getEntity();
        int capacity = AstikorCartCompat.getCartCapacity(cart);
        if (capacity <= 0) {
            return;
        }
        List<CorpseEntity> loaded = AstikorCartCompat.getLoadedCorpses(accessor.getLevel(), cart);
        data.putInt(KEY_CAPACITY, capacity);
        data.putInt(KEY_USED, AstikorCartCompat.getUsedPoints(loaded));
        ListTag names = new ListTag();
        for (CorpseEntity corpse : loaded) {
            names.add(StringTag.valueOf(Component.Serializer.toJson(
                    corpse.getMobDisplayName(), accessor.getLevel().registryAccess())));
        }
        data.put(KEY_CORPSES, names);
    }

    @Override
    public void appendTooltip(ITooltip tooltip, EntityAccessor accessor, IPluginConfig config) {
        Entity cart = accessor.getEntity();
        int fallbackCap = AstikorCartCompat.getCartCapacity(cart);
        if (fallbackCap <= 0) {
            return;
        }

        CompoundTag data = accessor.getServerData();
        int capacity = data.contains(KEY_CAPACITY) ? data.getInt(KEY_CAPACITY) : fallbackCap;
        int used = data.getInt(KEY_USED);
        tooltip.add(Component.translatable("jade.ragdollbutcher.cart_capacity", used, capacity)
                .withStyle(ChatFormatting.AQUA));

        if (data.contains(KEY_CORPSES, Tag.TAG_LIST)) {
            ListTag names = data.getList(KEY_CORPSES, Tag.TAG_STRING);
            for (int i = 0; i < names.size(); i++) {
                Component parsed = Component.Serializer.fromJson(
                        names.getString(i), accessor.getLevel().registryAccess());
                if (parsed != null) {
                    tooltip.add(Component.literal(" - ").withStyle(ChatFormatting.GRAY)
                            .append(parsed.copy().withStyle(ChatFormatting.GOLD)));
                }
            }
        }
    }
}
