package com.arsenalgraft.mixin;

import com.arsenalgraft.rift.conquest.WorldLossRuntime;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootTable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 只过滤本次新生成的战利品；已经生成并保存在箱子里的物品不受影响。 */
@Mixin(LootTable.class)
public abstract class WorldLossLootMixin {
    @Inject(method = "getRandomItems(Lnet/minecraft/world/level/storage/loot/LootContext;)Lit/unimi/dsi/fastutil/objects/ObjectArrayList;",
            at = @At("RETURN"))
    private void arsenalgraft$filterNewLoot(LootContext context, CallbackInfoReturnable<ObjectArrayList<ItemStack>> ci) {
        var products = WorldLossRuntime.rule(context.getLevel()).products();
        if (!products.isEmpty()) ci.getReturnValue().removeIf(stack -> products.contains(stack.getItem()));
    }
}
