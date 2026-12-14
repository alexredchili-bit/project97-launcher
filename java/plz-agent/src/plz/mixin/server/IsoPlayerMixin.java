package plz.mixin.server;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.Mixin;
import zombie.characters.CheatType;
import zombie.characters.IsoPlayer;
import zombie.plz.PLZVisibilityResync;

@Mixin(IsoPlayer.class)
abstract class IsoPlayerMixin {
    // Admin /invisibleplayer sets this flag directly and never goes through setCheat.
    @WrapMethod(method = "setExtraInfoFlag(Lzombie/characters/CheatType;Z)V")
    private void plz$resyncOnForcedVisible(CheatType cheatType, boolean value, Operation<Void> original) {
        if (cheatType != CheatType.INVISIBLE) {
            original.call(cheatType, value);
            return;
        }

        IsoPlayer self = (IsoPlayer)(Object)this;
        boolean wasInvisible = self.isInvisible();
        original.call(cheatType, value);
        PLZVisibilityResync.onVisibilityChanged(self, wasInvisible, self.isInvisible());
    }
}
