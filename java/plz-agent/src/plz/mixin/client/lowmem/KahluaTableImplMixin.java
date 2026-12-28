package plz.mixin.client.lowmem;

import java.util.Map;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import se.krka.kahlua.j2se.KahluaTableImpl;
import se.krka.kahlua.vm.KahluaTable;
import zombie.plz.PLZLuaMap;

@Mixin(KahluaTableImpl.class)
abstract class KahluaTableImplMixin {
    @Shadow
    @Final
    public Map<Object, Object> delegate;

    @Shadow
    private KahluaTable metatable;

    @Shadow
    private KahluaTable reloadReplace;

    // Runs for every table read in the game, so a plain redirect: no wrapper object, and no second lookup without a metatable.
    @Redirect(
        method = "rawget(Ljava/lang/Object;)Ljava/lang/Object;",
        at = @At(value = "INVOKE", target = "Ljava/util/Map;containsKey(Ljava/lang/Object;)Z")
    )
    private boolean plz$lookOnce(Map<Object, Object> delegate, Object key) {
        return this.metatable == null || delegate.containsKey(key);
    }

    @Inject(method = "len", at = @At("HEAD"), cancellable = true)
    private void plz$listLength(CallbackInfoReturnable<Integer> cir) {
        if (this.delegate instanceof PLZLuaMap map && map.isList() && this.metatable == null && this.reloadReplace == null) {
            cir.setReturnValue(map.size());
        }
    }
}
