package plz.mixin.client.lowmem;

import java.util.Map;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import se.krka.kahlua.j2se.J2SEPlatform;
import zombie.plz.PLZLuaMap;
import zombie.plz.PLZPerf;

@Mixin(J2SEPlatform.class)
abstract class J2SEPlatformMixin {
    @ModifyArg(
        method = "newTable",
        at = @At(value = "INVOKE", target = "Lse/krka/kahlua/j2se/KahluaTableImpl;<init>(Ljava/util/Map;)V")
    )
    private Map<Object, Object> plz$compactTable(Map<Object, Object> vanilla) {
        return PLZPerf.COMPACT_LUA ? new PLZLuaMap() : vanilla;
    }
}
