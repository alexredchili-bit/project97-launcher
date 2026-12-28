package plz.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import zombie.characters.IsoGameCharacter;
import zombie.core.skinnedmodel.advancedanimation.AnimatedModel;
import zombie.core.skinnedmodel.population.HairStyle;
import zombie.core.skinnedmodel.population.HairStyles;
import zombie.core.skinnedmodel.visual.ItemVisuals;
import zombie.plz.PLZHelmetHair;

@Mixin(AnimatedModel.class)
abstract class AnimatedModelMixin {
    @Shadow
    private IsoGameCharacter character;

    @Shadow
    @Final
    private ItemVisuals itemVisuals;

    @Shadow
    public abstract boolean isFemale();

    @WrapOperation(
        method = "addHeadHair",
        at = @At(
            value = "INVOKE",
            target = "Lzombie/core/skinnedmodel/population/HairStyles;getAlternateForHat(Lzombie/core/skinnedmodel/population/HairStyle;Ljava/lang/String;)Lzombie/core/skinnedmodel/population/HairStyle;"
        ),
        require = 2
    )
    private HairStyle plz$keepHelmetHair(HairStyles styles, HairStyle style, String category, Operation<HairStyle> original) {
        return PLZHelmetHair.keepsHair(this.character, this.isFemale(), style.name, this.itemVisuals)
            ? style
            : original.call(styles, style, category);
    }
}
