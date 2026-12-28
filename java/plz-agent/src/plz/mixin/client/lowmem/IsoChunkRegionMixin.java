package plz.mixin.client.lowmem;

import java.util.ArrayList;
import java.util.List;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import zombie.iso.areas.isoregion.regions.IsoChunkRegion;
import zombie.plz.PLZPerf;

@Mixin(IsoChunkRegion.class)
abstract class IsoChunkRegionMixin {
    @Shadow
    @Final
    @Mutable
    private List<IsoChunkRegion> connectedNeighbors;

    @Shadow
    @Final
    @Mutable
    private List<IsoChunkRegion> allNeighbors;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void plz$arrayNeighbors(CallbackInfo ci) {
        if (PLZPerf.COMPACT_DATA) {
            this.connectedNeighbors = new ArrayList<>(0);
            this.allNeighbors = new ArrayList<>(0);
        }
    }
}
