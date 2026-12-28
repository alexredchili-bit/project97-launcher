package plz.mixin.client.lowmem;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import zombie.iso.IsoMetaGrid;
import zombie.iso.worldgen.zombie.ZombieVoronoi;
import zombie.network.GameClient;
import zombie.plz.PLZPerf;

@Mixin(IsoMetaGrid.class)
abstract class IsoMetaGridMixin {
    @WrapOperation(
        method = "CreateStep1",
        at = @At(value = "INVOKE", target = "Lzombie/iso/worldgen/zombie/ZombieVoronoi;getVoronois(J)Ljava/util/List;")
    )
    private List<ZombieVoronoi> plz$noDensityNoise(long seed, Operation<List<ZombieVoronoi>> original) {
        return PLZPerf.LEAN_LOADING && GameClient.client ? List.of() : original.call(seed);
    }
}
