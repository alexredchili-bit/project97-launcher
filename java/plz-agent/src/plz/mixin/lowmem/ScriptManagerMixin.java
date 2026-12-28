package plz.mixin.lowmem;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.ArrayList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import zombie.plz.PLZPerf;
import zombie.plz.PLZSharedLists;
import zombie.scripting.ScriptManager;

@Mixin(ScriptManager.class)
abstract class ScriptManagerMixin {
    // The loop asks the same module again for every module there is, so a missing item costs hundreds of lookups.
    @WrapOperation(
        method = "FindItem(Ljava/lang/String;Z)Lzombie/scripting/objects/Item;",
        at = @At(value = "INVOKE", target = "Ljava/util/ArrayList;size()I")
    )
    private int plz$askOnce(ArrayList<?> modules, Operation<Integer> original) {
        return PLZPerf.LEAN_LOADING ? 0 : original.call(modules);
    }

    @Inject(method = "PostWorldDictionaryInit", at = @At("RETURN"))
    private void plz$forgetSharedLists(CallbackInfo ci) {
        PLZSharedLists.forget();
    }
}
