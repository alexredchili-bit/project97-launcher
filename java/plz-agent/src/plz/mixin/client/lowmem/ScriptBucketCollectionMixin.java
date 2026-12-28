package plz.mixin.client.lowmem;

import java.util.ArrayList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import zombie.plz.access.PLZScriptTextAccess;
import zombie.scripting.ScriptBucket;
import zombie.scripting.ScriptBucketCollection;

@Mixin(ScriptBucketCollection.class)
abstract class ScriptBucketCollectionMixin implements PLZScriptTextAccess {
    @Shadow
    @Final
    private ArrayList<ScriptBucket<?>> scriptBuckets;

    @Override
    public void plzDropText() {
        for (ScriptBucket<?> bucket : this.scriptBuckets) {
            ((PLZScriptTextAccess) bucket).plzDropText();
        }
    }
}
