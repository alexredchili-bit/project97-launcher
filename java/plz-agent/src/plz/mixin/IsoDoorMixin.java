package plz.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import zombie.iso.objects.IsoDoor;
import zombie.iso.sprite.IsoSprite;
import zombie.iso.sprite.IsoSpriteManager;
import zombie.plz.PLZFixes;

@Mixin(IsoDoor.class)
abstract class IsoDoorMixin {
    // The ids as loaded: an unknown tile leaves the sprite null, and save threw on it and lost the whole chunk.
    @Unique
    private int plz$closedId = -1;

    @Unique
    private int plz$openId = -1;

    @WrapOperation(
        method = "load",
        at = @At(value = "INVOKE", target = "Lzombie/iso/sprite/IsoSprite;getSprite(Lzombie/iso/sprite/IsoSpriteManager;I)Lzombie/iso/sprite/IsoSprite;", ordinal = 0)
    )
    private IsoSprite plz$noteClosedId(IsoSpriteManager manager, int id, Operation<IsoSprite> original) {
        this.plz$closedId = id;
        return original.call(manager, id);
    }

    @WrapOperation(
        method = "load",
        at = @At(value = "INVOKE", target = "Lzombie/iso/sprite/IsoSprite;getSprite(Lzombie/iso/sprite/IsoSpriteManager;I)Lzombie/iso/sprite/IsoSprite;", ordinal = 1)
    )
    private IsoSprite plz$noteOpenId(IsoSpriteManager manager, int id, Operation<IsoSprite> original) {
        this.plz$openId = id;
        return original.call(manager, id);
    }

    @WrapOperation(method = "save", at = @At(value = "FIELD", target = "Lzombie/iso/sprite/IsoSprite;id:I", opcode = Opcodes.GETFIELD, ordinal = 0))
    private int plz$saveClosedId(IsoSprite closed, Operation<Integer> original) {
        return plz$idOr(closed, this.plz$closedId, original);
    }

    @WrapOperation(method = "save", at = @At(value = "FIELD", target = "Lzombie/iso/sprite/IsoSprite;id:I", opcode = Opcodes.GETFIELD, ordinal = 1))
    private int plz$saveOpenId(IsoSprite open, Operation<Integer> original) {
        return plz$idOr(open, this.plz$openId, original);
    }

    @Unique
    private static int plz$idOr(IsoSprite sprite, int savedId, Operation<Integer> original) {
        if (sprite != null || !PLZFixes.on(PLZFixes.UNKNOWN_SPRITE_SAVE)) {
            return original.call(sprite);
        }

        PLZFixes.hit(PLZFixes.UNKNOWN_SPRITE_SAVE);
        return savedId;
    }
}
