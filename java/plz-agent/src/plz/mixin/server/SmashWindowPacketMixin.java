package plz.mixin.server;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import zombie.core.raknet.UdpConnection;
import zombie.iso.objects.IsoWindow;
import zombie.network.packets.actions.SmashWindowPacket;
import zombie.plz.PLZConductWatch;

@Mixin(SmashWindowPacket.class)
abstract class SmashWindowPacketMixin {
    // Gunfire and thrown items break the glass on the attacker's client; this packet is all the server ever sees.
    @WrapOperation(
        method = "processServer",
        at = @At(value = "INVOKE", target = "Lzombie/iso/objects/IsoWindow;smashWindow(Z)V")
    )
    private void plz$recordWindowBroken(
        IsoWindow window, boolean remote, Operation<Void> original, @Local(argsOnly = true) UdpConnection connection
    ) {
        boolean wasIntact = !window.isDestroyed();
        original.call(window, remote);
        if (wasIntact && window.isDestroyed() && connection != null) {
            PLZConductWatch.onWindowBroken(connection.getUserName(), window, null);
        }
    }
}
