package plz.mixin.client.lowmem;

import java.util.ArrayList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import zombie.plz.access.PLZScriptTextAccess;
import zombie.scripting.objects.BaseScriptObject;

@Mixin(BaseScriptObject.class)
abstract class BaseScriptObjectMixin implements PLZScriptTextAccess {
    @Shadow
    @Final
    private ArrayList<String> loadedScriptBodies;

    @Override
    public void plzDropText() {
        this.loadedScriptBodies.clear();
        this.loadedScriptBodies.trimToSize();
    }
}
