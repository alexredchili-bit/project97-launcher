package plz.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import zombie.core.Color;
import zombie.entity.components.fluids.FluidInstance;
import zombie.plz.PLZDyeBlend;

@Mixin(FluidInstance.class)
abstract class FluidInstanceMixin {
    // Vanilla's LCH hue arc turns off-white dye plus blue pink; mix by straight RGB.
    @WrapOperation(method = "mixColor", at = @At(value = "INVOKE", target = "Lzombie/core/ColorMixer;LerpLCH(Lzombie/core/Color;Lzombie/core/Color;FLzombie/core/Color;)Lzombie/core/Color;"))
    private Color plz$straightRgb(Color a, Color b, float delta, Color dest, Operation<Color> original) {
        return PLZDyeBlend.lerp(a, b, delta, dest);
    }
}
