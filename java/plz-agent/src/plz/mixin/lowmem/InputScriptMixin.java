package plz.mixin.lowmem;

import java.util.ArrayList;
import java.util.List;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import zombie.entity.components.fluids.Fluid;
import zombie.plz.PLZPerf;
import zombie.plz.PLZSharedLists;
import zombie.scripting.entity.components.crafting.InputScript;
import zombie.scripting.objects.Item;

@Mixin(InputScript.class)
abstract class InputScriptMixin {
    @Shadow
    @Final
    @Mutable
    private ArrayList<String> items;

    @Shadow
    @Final
    @Mutable
    private ArrayList<Fluid> filteredFluidCache;

    @Shadow
    private List<Item> itemScriptCache;

    // The game adds to these lists again on a reload, so a shared one is copied first.
    @Inject(method = "OnPostWorldDictionaryInit", at = @At("HEAD"))
    private void plz$ownLists(CallbackInfo ci) {
        if (PLZPerf.SHARED_RECIPE_LISTS) {
            this.items = new ArrayList<>(this.items);
            this.filteredFluidCache = new ArrayList<>(this.filteredFluidCache);
            if (this.itemScriptCache instanceof ArrayList) {
                this.itemScriptCache = new ArrayList<>(this.itemScriptCache);
            }
        }
    }

    @Inject(method = "OnPostWorldDictionaryInit", at = @At("RETURN"))
    private void plz$shareLists(CallbackInfo ci) {
        if (PLZPerf.SHARED_RECIPE_LISTS) {
            this.items = PLZSharedLists.share(this.items);
            this.filteredFluidCache = PLZSharedLists.share(this.filteredFluidCache);
            if (this.itemScriptCache instanceof ArrayList) {
                this.itemScriptCache = PLZSharedLists.share(this.itemScriptCache);
            }
        }
    }
}
