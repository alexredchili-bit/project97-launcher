package plz.mixin.client.lowmem;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.Stack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import zombie.iso.IsoChunk;
import zombie.iso.LightingJNI;
import zombie.plz.PLZLightRest;
import zombie.plz.PLZPerf;

@Mixin(LightingJNI.class)
abstract class LightingJNIMixin {
    @Inject(method = "checkLights", at = @At("HEAD"))
    private static void plz$beginLights(CallbackInfo ci) {
        PLZLightRest.beginLights();
    }

    @Inject(method = "checkLights", at = @At("TAIL"))
    private static void plz$endLights(CallbackInfo ci) {
        PLZLightRest.endLights();
    }

    @WrapOperation(method = "checkLights", at = @At(value = "INVOKE", target = "Ljava/util/Stack;contains(Ljava/lang/Object;)Z"))
    private static boolean plz$findLampOnce(Stack<?> lamps, Object lamp, Operation<Boolean> original) {
        return PLZPerf.LAMP_LOOKUP ? PLZLightRest.hasLamp(lamps, lamp) : original.call(lamps, lamp);
    }

    @WrapOperation(
        method = "checkLights",
        at = @At(value = "INVOKE", target = "Lzombie/iso/LightingJNI;addTempLight(IIIIIFFFI)V")
    )
    private static void plz$flash(int id, int x, int y, int z, int radius, float r, float g, float b, int life, Operation<Void> original) {
        PLZLightRest.changed();
        original.call(id, x, y, z, radius, r, g, b, life);
    }

    @WrapOperation(
        method = "checkTorch*",
        at = @At(value = "INVOKE", target = "Lzombie/iso/LightingJNI;updateTorch(IFFFFFFFFFFZFI)V")
    )
    private static void plz$torchMoved(
        int id, float x, float y, float z, float r, float g, float b, float angleX, float angleY, float dist, float strength,
        boolean cone, float dot, int focusing, Operation<Void> original
    ) {
        PLZLightRest.torch(id, x, y, z, r, g, b, angleX, angleY, dist, strength, dot, focusing);
        original.call(id, x, y, z, r, g, b, angleX, angleY, dist, strength, cone, dot, focusing);
    }

    @WrapOperation(
        method = "updatePlayer",
        at = @At(value = "INVOKE", target = "Lzombie/iso/LightingJNI;playerSet(FFFFFZZZZFFF)V")
    )
    private static void plz$playerMoved(
        float x, float y, float z, float lookX, float lookY, boolean a, boolean corpse, boolean ghost, boolean shortSighted,
        float fatigue, float range, float cone, Operation<Void> original
    ) {
        PLZLightRest.player(x, y, z, lookX, lookY, fatigue, range, cone);
        original.call(x, y, z, lookX, lookY, a, corpse, ghost, shortSighted, fatigue, range, cone);
    }

    @WrapOperation(
        method = "update",
        at = @At(value = "INVOKE", target = "Lzombie/iso/LightingJNI;stateEndFrame(FFFFFFFZFI)V")
    )
    private static void plz$sightCleared(
        float r, float g, float b, float ambient, float night, float distance, float distanceMax, boolean cleared, float source, int sky,
        Operation<Void> original
    ) {
        if (cleared) {
            PLZLightRest.changed();
        } else if (source > 0.0F) {
            PLZLightRest.lampChanged();
        }
        original.call(r, g, b, ambient, night, distance, distanceMax, cleared, source, sky);
    }

    @WrapOperation(method = "update", at = @At(value = "INVOKE", target = "Lzombie/iso/LightingJNI;chunkLightingDone(II)Z"))
    private static boolean plz$chunkUnlit(int wx, int wy, Operation<Boolean> original) {
        boolean done = original.call(wx, wy);
        if (!done) {
            PLZLightRest.changed();
        }
        return done;
    }

    @Inject(method = "updateChunk", at = @At("HEAD"))
    private static void plz$chunkChanged(int playerIndex, IsoChunk chunk, CallbackInfo ci) {
        PLZLightRest.changed();
    }
}
