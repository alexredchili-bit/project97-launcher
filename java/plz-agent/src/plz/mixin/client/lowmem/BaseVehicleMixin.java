package plz.mixin.client.lowmem;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.util.Arrays;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import zombie.characters.IsoGameCharacter;
import zombie.core.skinnedmodel.animation.AnimationPlayer;
import zombie.core.skinnedmodel.animation.AnimationTrack;
import zombie.iso.IsoCamera;
import zombie.plz.PLZPerf;
import zombie.vehicles.BaseVehicle;
import zombie.vehicles.VehicleDoor;
import zombie.vehicles.VehiclePart;
import zombie.vehicles.VehicleWindow;

@Mixin(BaseVehicle.class)
abstract class BaseVehicleMixin {
    @Shadow
    public short vehicleId;

    @Unique
    private static final int plz$REST_FRAMES = 16;

    @Unique
    private static final int plz$AWAKE_FRAMES = 180;

    @Unique
    private int[] plz$partState;

    @Unique
    private int plz$awakeUntil;

    @Unique
    private boolean plz$inPartUpdate;

    @Shadow
    public abstract boolean isEngineRunning();

    @Shadow
    public abstract IsoGameCharacter getDriver();

    @WrapMethod(method = "updateAnimationPlayer")
    private void plz$restSettledParts(AnimationPlayer animPlayer, VehiclePart part, Operation<Void> original) {
        if (PLZPerf.SETTLED_CAR_PARTS && animPlayer != null && this.plz$atRest(animPlayer, part)) {
            return;
        }
        this.plz$inPartUpdate = true;
        try {
            original.call(animPlayer, part);
        } finally {
            this.plz$inPartUpdate = false;
        }
    }

    @Inject(method = "playPartAnim", at = @At("HEAD"))
    private void plz$wakeParts(VehiclePart part, String animId, CallbackInfo ci) {
        if (!this.plz$inPartUpdate) {
            this.plz$awakeUntil = IsoCamera.frameState.frameCount + plz$AWAKE_FRAMES;
        }
    }

    @Unique
    private boolean plz$atRest(AnimationPlayer animPlayer, VehiclePart part) {
        int slot = part == null ? 0 : part.getIndex() + 1;
        int[] states = this.plz$partState;
        if (states == null || states.length <= slot) {
            states = states == null ? new int[slot + 16] : Arrays.copyOf(states, slot + 16);
            this.plz$partState = states;
        }
        VehicleDoor door = part == null ? null : part.getDoor();
        VehicleWindow window = part == null ? null : part.getWindow();
        int state = (door == null ? 1 : door.isOpen() ? 2 : 3) + 31 * (window == null ? 0 : Float.floatToRawIntBits(window.getOpenDelta()));
        int frame = IsoCamera.frameState.frameCount;
        if (state != states[slot]) {
            states[slot] = state;
            this.plz$awakeUntil = frame + plz$AWAKE_FRAMES;
        }
        if (frame < this.plz$awakeUntil || this.isEngineRunning() || this.getDriver() != null) {
            return false;
        }
        if (!animPlayer.isReady() || animPlayer.isBoneTransformsNeedFirstFrame() || animPlayer.getModelTransformsCount() == 0) {
            return false;
        }
        for (int i = 0; i < animPlayer.getMultiTrack().getTrackCount(); i++) {
            AnimationTrack track = animPlayer.getMultiTrack().getTrackAt(i);
            if (track.isLooping() || track.isPlaying && track.getDuration() > 0.1F) {
                return false;
            }
        }
        return (frame + slot + this.vehicleId) % plz$REST_FRAMES != 0;
    }
}
