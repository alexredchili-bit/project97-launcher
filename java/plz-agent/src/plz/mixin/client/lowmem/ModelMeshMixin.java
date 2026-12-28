package plz.mixin.client.lowmem;

import java.util.HashMap;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import zombie.core.skinnedmodel.animation.AnimationClip;
import zombie.core.skinnedmodel.model.ModelMesh;
import zombie.core.skinnedmodel.model.jassimp.ProcessedAiScene;
import zombie.plz.PLZPerf;
import zombie.plz.access.PLZAnimationClipAccess;

@Mixin(ModelMesh.class)
abstract class ModelMeshMixin {
    @Shadow
    @Final
    public HashMap<String, AnimationClip> meshAnimationClips;

    @Shadow
    public ModelMesh animationsMesh;

    @Inject(method = "onLoadedX", at = @At("RETURN"))
    private void plz$dropUnusedClips(ProcessedAiScene scene, CallbackInfo ci) {
        if (!PLZPerf.PACKED_ANIMATIONS || this.meshAnimationClips.isEmpty()) {
            return;
        }
        // Only a mesh that is its own animation source is ever asked for these.
        if (this.animationsMesh != null && this.animationsMesh != (Object) this) {
            this.meshAnimationClips.clear();
            return;
        }
        for (AnimationClip clip : this.meshAnimationClips.values()) {
            ((PLZAnimationClipAccess) (Object) clip).plzPack();
        }
    }
}
