package plz.mixin.client.lowmem;

import java.util.HashMap;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import zombie.plz.access.PLZScriptTextAccess;
import zombie.scripting.ScriptBucket;

@Mixin(ScriptBucket.class)
abstract class ScriptBucketMixin implements PLZScriptTextAccess {
    @Shadow
    @Final
    private HashMap<String, Object> loadData;

    @Override
    public void plzDropText() {
        for (Object data : this.loadData.values()) {
            ((PLZScriptTextAccess) data).plzDropText();
        }
    }
}
