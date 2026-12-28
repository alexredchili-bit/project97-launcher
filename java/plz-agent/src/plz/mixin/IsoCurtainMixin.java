package plz.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;
import java.nio.ByteBuffer;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import zombie.iso.IsoObject;
import zombie.iso.objects.IsoCurtain;
import zombie.iso.sprite.IsoSprite;
import zombie.iso.sprite.IsoSpriteManager;
import zombie.plz.PLZFixes;

@Mixin(IsoCurtain.class)
abstract class IsoCurtainMixin extends IsoObject {
    @Unique
    private static final int PLZ_KNOWN = -1;

    @Shadow
    private IsoSprite closedSprite;

    @Shadow
    private IsoSprite openSprite;

    @Shadow
    public boolean open;

    // The saved id of a picture whose tile does not exist right now; the other picture stands in for it.
    @Unique
    private int plz$openId = PLZ_KNOWN;

    @Unique
    private int plz$closedId = PLZ_KNOWN;

    IsoCurtainMixin() {
        super();
    }

    @WrapOperation(method = "load", at = @At(value = "INVOKE", target = "Lzombie/iso/IsoObject;load(Ljava/nio/ByteBuffer;IZ)V"))
    private void plz$noteShownId(
        IsoCurtain self, ByteBuffer input, int worldVersion, boolean isDebugSave, Operation<Void> original, @Share("shownId") LocalIntRef shownId
    ) {
        int id = input.getInt(input.position());
        original.call(self, input, worldVersion, isDebugSave);
        shownId.set(this.sprite.id == IsoSprite.DEFAULT_SPRITE_ID ? id : PLZ_KNOWN);
    }

    // A null here made save throw, and with it the whole chunk; openSprite/closedSprite of the shown state are assigned from this.sprite next.
    @WrapOperation(
        method = "load",
        at = @At(value = "INVOKE", target = "Lzombie/iso/sprite/IsoSprite;getSprite(Lzombie/iso/sprite/IsoSpriteManager;I)Lzombie/iso/sprite/IsoSprite;"),
        require = 2
    )
    private IsoSprite plz$standInForUnknown(IsoSpriteManager manager, int id, Operation<IsoSprite> original, @Share("shownId") LocalIntRef shownId) {
        IsoSprite hidden = original.call(manager, id);
        if (!PLZFixes.on(PLZFixes.UNKNOWN_SPRITE_SAVE)) {
            return hidden;
        }

        if (hidden == null) {
            this.plz$keepId(!this.open, id);
            hidden = this.sprite;
        }

        if (shownId.get() != PLZ_KNOWN) {
            this.plz$keepId(this.open, shownId.get());
            this.sprite = hidden;
        }

        return hidden;
    }

    @WrapOperation(method = "save", at = @At(value = "INVOKE", target = "Lzombie/iso/IsoObject;save(Ljava/nio/ByteBuffer;Z)V"))
    private void plz$saveShownId(IsoCurtain self, ByteBuffer output, boolean isDebugSave, Operation<Void> original) {
        int start = output.position();
        original.call(self, output, isDebugSave);
        int kept = this.open ? this.plz$openId : this.plz$closedId;
        // IsoObject.save opens with a flag byte and the class id; a sprite set since the load wins over the kept id.
        if (kept != PLZ_KNOWN && this.sprite == (this.open ? this.openSprite : this.closedSprite)) {
            output.putInt(start + 2, kept);
        }
    }

    @WrapOperation(method = "save", at = @At(value = "FIELD", target = "Lzombie/iso/sprite/IsoSprite;id:I", opcode = Opcodes.GETFIELD), require = 2)
    private int plz$saveHiddenId(IsoSprite hidden, Operation<Integer> original) {
        int kept = this.open ? this.plz$closedId : this.plz$openId;
        if (hidden != null && kept == PLZ_KNOWN || !PLZFixes.on(PLZFixes.UNKNOWN_SPRITE_SAVE)) {
            return original.call(hidden);
        }

        PLZFixes.hit(PLZFixes.UNKNOWN_SPRITE_SAVE);
        return kept;
    }

    @Unique
    private void plz$keepId(boolean ofOpen, int id) {
        if (ofOpen) {
            this.plz$openId = id;
        } else {
            this.plz$closedId = id;
        }
    }
}
