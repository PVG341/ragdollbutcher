package com.ragdollbutcher.item;

import com.ragdollbutcher.entity.CorpseEntity;
import com.ragdollbutcher.entity.CorpseMovementManager;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * Heavy-duty tow rope used to hitch and drag Large/Colossal corpses onto large Modular Butcher Tables.
 * Right-clicking in midair while towing releases the corpse.
 */
public class TowRopeItem extends Item {
    public TowRopeItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer serverPlayer) {
            CorpseEntity held = CorpseMovementManager.getHeldCorpse(serverPlayer);
            if (held != null && held.isTowRoped()) {
                CorpseMovementManager.releaseHeldCorpse(serverPlayer);
                return InteractionResultHolder.sidedSuccess(stack, false);
            }
        }
        return InteractionResultHolder.pass(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack,
                                TooltipContext context,
                                List<Component> tooltipComponents,
                                TooltipFlag tooltipFlag) {
        tooltipComponents.add(Component.translatable("tooltip.ragdollbutcher.tow_rope")
                .withStyle(ChatFormatting.GRAY));
    }
}
