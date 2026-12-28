package plz.mixin.client.lowmem;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import zombie.core.skinnedmodel.animation.AnimationClip;
import zombie.core.skinnedmodel.animation.Keyframe;
import zombie.plz.PLZPackedClip;
import zombie.plz.access.PLZAnimationClipAccess;
import zombie.util.list.PZArrayUtil;

@Mixin(AnimationClip.class)
abstract class AnimationClipMixin implements PLZAnimationClipAccess {
    @Shadow
    @Final
    public boolean isRagdoll;

    @Shadow
    @Final
    public boolean keepLastFrame;

    @Shadow
    @Final
    @Mutable
    private Keyframe[] keyframeArray;

    @Unique
    private static final int plz$SLOTS = 60;

    @Unique
    private PLZPackedClip plz$packed;

    @Shadow
    public abstract void recalculateKeyframesByBoneIndex();

    @Shadow
    public abstract Keyframe[] getBoneFramesAt(int idx);

    @Override
    public void plzPack() {
        if (this.isRagdoll || this.plz$packed != null) {
            return;
        }
        Keyframe[][] bySlot = new Keyframe[plz$SLOTS][];
        for (int slot = 0; slot < bySlot.length; slot++) {
            bySlot[slot] = this.getBoneFramesAt(slot);
        }
        PLZPackedClip packed = PLZPackedClip.pack(this.keyframeArray, bySlot, this.keepLastFrame);
        if (packed != null) {
            this.keyframeArray = new Keyframe[0];
            this.recalculateKeyframesByBoneIndex();
            PLZPackedClip.shareEmptySlots((AnimationClip) (Object) this);
            this.plz$packed = packed;
        }
    }

    @Override
    public boolean plzIsPacked() {
        return this.plz$packed != null;
    }

    @Inject(method = "getBoneFramesAt", at = @At("HEAD"), cancellable = true)
    private void plz$boneFrames(int idx, CallbackInfoReturnable<Keyframe[]> cir) {
        if (this.plz$packed != null) {
            cir.setReturnValue(this.plz$packed.boneFrames(idx));
        }
    }

    @Inject(method = "getKeyframesForBone(I[Lzombie/core/skinnedmodel/animation/Keyframe;)[Lzombie/core/skinnedmodel/animation/Keyframe;", at = @At("HEAD"), cancellable = true)
    private void plz$copyBoneFrames(int boneIdx, Keyframe[] into, CallbackInfoReturnable<Keyframe[]> cir) {
        if (this.plz$packed != null) {
            Keyframe[] frames = this.plz$packed.boneFrames(boneIdx);
            if (PZArrayUtil.lengthOf(into) < frames.length) {
                into = PZArrayUtil.newInstance(Keyframe.class, into, frames.length, false, Keyframe::new);
            }
            PZArrayUtil.arrayCopy(into, frames);
            cir.setReturnValue(into);
        }
    }

    @WrapOperation(
        method = {"getKeyframe", "getKeyframes"},
        at = @At(
            value = "FIELD",
            target = "Lzombie/core/skinnedmodel/animation/AnimationClip;keyframeArray:[Lzombie/core/skinnedmodel/animation/Keyframe;",
            opcode = Opcodes.GETFIELD
        )
    )
    private Keyframe[] plz$allFrames(AnimationClip self, Operation<Keyframe[]> original) {
        return this.plz$packed != null ? this.plz$packed.allFrames() : original.call(self);
    }

    @WrapOperation(
        method = "getKeyframesForBone(Ljava/lang/String;)Lzombie/core/skinnedmodel/animation/AnimationClip$KeyframeByBoneIndexElement;",
        at = @At(
            value = "FIELD",
            target = "Lzombie/core/skinnedmodel/animation/AnimationClip;keyframeArray:[Lzombie/core/skinnedmodel/animation/Keyframe;",
            opcode = Opcodes.GETFIELD
        )
    )
    private Keyframe[] plz$framesNamed(AnimationClip self, Operation<Keyframe[]> original, @Local(argsOnly = true) String boneName) {
        return this.plz$packed != null ? this.plz$packed.framesNamed(boneName) : original.call(self);
    }
}
