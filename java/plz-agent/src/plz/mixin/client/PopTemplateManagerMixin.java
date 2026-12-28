package plz.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import zombie.characters.IsoGameCharacter;
import zombie.core.skinnedmodel.population.HairStyle;
import zombie.core.skinnedmodel.population.HairStyles;
import zombie.core.skinnedmodel.population.PopTemplateManager;
import zombie.plz.PLZHelmetHair;

@Mixin(PopTemplateManager.class)
abstract class PopTemplateManagerMixin {
    @WrapOperation(
        method = "addHeadHair",
        at = @At(
            value = "INVOKE",
            target = "Lzombie/core/skinnedmodel/population/HairStyles;getAlternateForHat(Lzombie/core/skinnedmodel/population/HairStyle;Ljava/lang/String;)Lzombie/core/skinnedmodel/population/HairStyle;"
        ),
        require = 2
    )
    private HairStyle plz$keepHelmetHair(
        HairStyles styles, HairStyle style, String category, Operation<HairStyle> original, @Local(argsOnly = true) IsoGameCharacter chr
    ) {
        return PLZHelmetHair.keepsHair(chr, chr.isFemale(), style.name, null) ? style : original.call(styles, style, category);
    }
}
