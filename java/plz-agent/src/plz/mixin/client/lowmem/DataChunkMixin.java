package plz.mixin.client.lowmem;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.ArrayList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import zombie.iso.areas.isoregion.data.DataChunk;
import zombie.iso.areas.isoregion.regions.IsoChunkRegion;
import zombie.plz.PLZPerf;

@Mixin(DataChunk.class)
abstract class DataChunkMixin {
    @Unique
    private static final ArrayList<IsoChunkRegion> plz$NONE = new ArrayList<>(0);

    @Shadow
    @Final
    private ArrayList<ArrayList<IsoChunkRegion>> chunkRegions;

    @WrapOperation(method = "<init>", at = @At(value = "INVOKE", target = "Ljava/util/ArrayList;add(Ljava/lang/Object;)Z"))
    private boolean plz$shareEmptyFloor(ArrayList<Object> floors, Object fresh, Operation<Boolean> original) {
        return original.call(floors, PLZPerf.COMPACT_DATA ? plz$NONE : fresh);
    }

    @Inject(method = "floodFill", at = @At("HEAD"))
    private void plz$ownFloor(int x, int y, int z, CallbackInfoReturnable<IsoChunkRegion> cir) {
        if (this.chunkRegions.get(z) == plz$NONE) {
            this.chunkRegions.set(z, new ArrayList<>(2));
        }
    }
}
