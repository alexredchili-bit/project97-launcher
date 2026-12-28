package plz.mixin.client.lowmem;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import zombie.iso.IsoChunk;
import zombie.iso.fboRenderChunk.FBORenderLevels;
import zombie.plz.PLZPerf;

@Mixin(IsoChunk.class)
abstract class IsoChunkMixin {
    @Unique
    private static final long plz$EVERY_REASON = 32767L;

    @Shadow
    @Final
    private FBORenderLevels[] renderLevels;

    @ModifyConstant(method = {"invalidateRenderChunkLevel", "invalidateRenderChunkLevels"}, constant = @Constant(intValue = 4))
    private int plz$playersSeeingChunk(int players) {
        if (PLZPerf.COMPACT_DATA) {
            while (players > 1 && this.renderLevels[players - 1] == null) {
                players--;
            }
        }
        return players;
    }

    // A split-screen player's view missed every change made before it existed, so it starts fully dirty.
    @WrapOperation(method = "getRenderLevels", at = @At(value = "NEW", target = "(ILzombie/iso/IsoChunk;)Lzombie/iso/fboRenderChunk/FBORenderLevels;"))
    private FBORenderLevels plz$newView(int playerIndex, IsoChunk chunk, Operation<FBORenderLevels> original) {
        FBORenderLevels view = original.call(playerIndex, chunk);
        if (PLZPerf.COMPACT_DATA && playerIndex > 0) {
            view.invalidateAll(plz$EVERY_REASON);
        }
        return view;
    }
}
