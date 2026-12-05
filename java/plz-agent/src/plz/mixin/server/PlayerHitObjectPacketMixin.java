package plz.mixin.server;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import zombie.characters.IsoGameCharacter;
import zombie.characters.IsoPlayer;
import zombie.core.raknet.UdpConnection;
import zombie.inventory.types.HandWeapon;
import zombie.iso.IsoObject;
import zombie.iso.objects.IsoWindow;
import zombie.network.fields.hit.Thumpable;
import zombie.network.packets.hit.PlayerHit;
import zombie.network.packets.hit.PlayerHitObjectPacket;
import zombie.plz.PLZConductWatch;

@Mixin(PlayerHitObjectPacket.class)
abstract class PlayerHitObjectPacketMixin extends PlayerHit {
    @Shadow
    @Final
    protected Thumpable thumpable;

    // map.txt is a ZLogger file emptied at 10MB; PLZConductWatch keeps the same line for good.
    @Inject(
        method = "log",
        at = @At(value = "INVOKE", target = "Lzombie/core/logger/ZLogger;write(Ljava/lang/String;)V", shift = At.Shift.AFTER)
    )
    private void plz$recordDestroyed(UdpConnection connection, CallbackInfo ci) {
        PLZConductWatch.onObjectDestroyed(
            connection, this.thumpable.getIsoObject(), this.thumpable.getName(), this.weapon.getWeapon().getName()
        );
    }

    // A melee hit breaks the glass here on the server without a map.txt line; only right-click Smash Window had one.
    @WrapOperation(
        method = "process",
        at = @At(
            value = "INVOKE",
            target = "Lzombie/iso/IsoObject;WeaponHit(Lzombie/characters/IsoGameCharacter;Lzombie/inventory/types/HandWeapon;)V"
        )
    )
    private void plz$recordWindowBroken(
        IsoObject object, IsoGameCharacter owner, HandWeapon weapon, Operation<Void> original
    ) {
        boolean wasIntact = object instanceof IsoWindow window && !window.isDestroyed();
        original.call(object, owner, weapon);
        if (wasIntact && ((IsoWindow)object).isDestroyed() && owner instanceof IsoPlayer player) {
            PLZConductWatch.onWindowBroken(player.getUsername(), object, weapon == null ? null : weapon.getName());
        }
    }
}
