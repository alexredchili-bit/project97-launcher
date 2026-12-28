package plz.mixin.server;

import com.llamalad7.mixinextras.sugar.Local;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import zombie.characters.animals.IsoAnimal;
import zombie.characters.animals.datas.AnimalData;
import zombie.debug.DebugLog;
import zombie.iso.IsoGridSquare;
import zombie.plz.PLZAnimalOwner;
import zombie.plz.PLZFixes;

@Mixin(AnimalData.class)
abstract class AnimalDataMixin {
    @Shadow
    public IsoAnimal parent;
    @Shadow
    public boolean pregnant;
    @Shadow
    public int pregnantTime;

    @Unique
    private boolean plz$waitingForLand;

    @Shadow
    public abstract int getPregnantPeriod();

    // new IsoAnimal() on water comes back without data, and the caller then stops the whole server tick.
    @Inject(method = "grow", at = @At("HEAD"), cancellable = true)
    private void plz$growOnLand(String newtype, CallbackInfo ci) {
        if (this.plz$mustWaitForLand("grow into " + newtype)) {
            ci.cancel();
        }
    }

    @Inject(method = "checkPregnancy", at = @At("HEAD"), cancellable = true)
    private void plz$birthOnLand(CallbackInfo ci) {
        if (this.pregnant && this.pregnantTime > 0 && this.pregnantTime >= this.getPregnantPeriod() && this.plz$mustWaitForLand("give birth")) {
            ci.cancel();
        }
    }

    @Unique
    private boolean plz$mustWaitForLand(String what) {
        IsoGridSquare square = this.parent.getCell().getGridSquare(this.parent.getXi(), this.parent.getYi(), this.parent.getZi());
        if (square == null || !square.isWaterSquare() || !PLZFixes.on(PLZFixes.ANIMAL_ON_WATER)) {
            this.plz$waitingForLand = false;
            return false;
        }

        if (!this.plz$waitingForLand) {
            this.plz$waitingForLand = true;
            PLZFixes.hit(PLZFixes.ANIMAL_ON_WATER);
            DebugLog.log("PLZFixes: animal type=" + this.parent.getAnimalType() + " id=" + this.parent.getAnimalID() + " is on water at "
                + square.getX() + "," + square.getY() + "," + square.getZ() + " and waits for land to " + what);
        }

        return true;
    }

    // The engine treats the grown animal as the same creature but leaves ModData off, so ownership is carried here.
    @Inject(
        method = "grow",
        at = @At(value = "INVOKE", target = "Lzombie/characters/animals/IsoAnimal;setAnimalID(I)V", shift = At.Shift.AFTER)
    )
    private void plz$carryOwner(String newtype, CallbackInfo ci, @Local IsoAnimal newAnimal) {
        PLZAnimalOwner.carryOver(this.parent, newAnimal);
    }
}
