package plz.mixin.client.lowmem;

import java.util.ArrayList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import zombie.plz.PLZLoadCleanup;
import zombie.scripting.ScriptBucketCollection;
import zombie.scripting.ScriptManager;

@Mixin(ScriptManager.class)
abstract class ScriptManagerMixin {
    @Shadow
    @Final
    private ArrayList<ScriptBucketCollection<?>> bucketCollectionList;

    @Inject(method = "PostWorldDictionaryInit", at = @At("RETURN"))
    private void plz$loadCleanup(CallbackInfo ci) {
        PLZLoadCleanup.run(this.bucketCollectionList);
    }
}
