package plz.mixin.client.lowmem;

import java.util.ArrayList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import zombie.plz.access.PLZScriptTextAccess;
import zombie.scripting.objects.BaseScriptObject;

@Mixin(targets = "zombie.scripting.ScriptBucket$LoadData")
abstract class ScriptBucket_LoadDataMixin implements PLZScriptTextAccess {
    @Shadow
    @Final
    private ArrayList<String> scriptBodies;

    @Shadow
    @Final
    private BaseScriptObject script;

    @Override
    public void plzDropText() {
        this.scriptBodies.clear();
        this.scriptBodies.trimToSize();
        if (this.script != null) {
            ((PLZScriptTextAccess) this.script).plzDropText();
        }
    }
}
