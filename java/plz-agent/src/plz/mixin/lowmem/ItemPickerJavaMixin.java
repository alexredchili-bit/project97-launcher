package plz.mixin.lowmem;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.ArrayList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import zombie.inventory.ItemPickerJava;
import zombie.plz.PLZLootEntries;

@Mixin(ItemPickerJava.class)
abstract class ItemPickerJavaMixin {
    @WrapOperation(
        method = "ExtractContainersFromLua",
        at = @At(value = "INVOKE", target = "Ljava/util/ArrayList;add(Ljava/lang/Object;)Z")
    )
    private static boolean plz$shareEqualEntries(ArrayList<Object> list, Object entry, Operation<Boolean> original) {
        return original.call(list, PLZLootEntries.share(entry));
    }

    @Inject(method = "Parse", at = @At("RETURN"))
    private static void plz$forgetShared(CallbackInfo ci) {
        PLZLootEntries.parsed();
    }
}
