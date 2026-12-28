package plz.mixin.client.lowmem;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import zombie.core.skinnedmodel.animation.AnimationClip;
import zombie.core.skinnedmodel.model.AnimationAsset;
import zombie.core.skinnedmodel.model.ModelLoader;
import zombie.core.skinnedmodel.model.ModelTxt;
import zombie.plz.access.PLZAnimationClipAccess;

@Mixin(ModelLoader.class)
abstract class ModelLoaderMixin {
    @Inject(method = "applyToAnimation", at = @At("RETURN"))
    private void plz$packClips(ModelTxt text, AnimationAsset anim, CallbackInfo ci) {
        for (AnimationClip clip : anim.animationClips.values()) {
            ((PLZAnimationClipAccess) (Object) clip).plzPack();
        }
    }
}
