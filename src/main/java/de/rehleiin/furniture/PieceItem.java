package de.rehleiin.furniture;

import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

/** Any piece from the workbench. Where it goes is worked out on the client, which alone knows its shape. */
public class PieceItem extends Item {
    public PieceItem(Properties properties) {
        super(properties);
    }

    @Override
    public Component getName(ItemStack stack) {
        Piece piece = Piece.of(stack);
        return piece == null ? super.getName(stack) : Component.literal(piece.name());
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
            Consumer<Component> builder, TooltipFlag flag) {
        if (stack.has(DataComponents.EQUIPPABLE)) {
            builder.accept(Component.translatable("item.rehleiin_furniture.piece.wear").withStyle(ChatFormatting.GRAY));
        }
        builder.accept(Component.translatable("item.rehleiin_furniture.piece.grid").withStyle(ChatFormatting.GRAY));
    }
}
