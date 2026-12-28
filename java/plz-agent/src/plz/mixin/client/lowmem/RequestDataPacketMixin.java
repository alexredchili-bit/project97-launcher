package plz.mixin.client.lowmem;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.nio.ByteBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import zombie.network.GameClient;
import zombie.network.GameServer;
import zombie.network.packets.RequestDataPacket;
import zombie.plz.PLZPerf;

@Mixin(RequestDataPacket.class)
abstract class RequestDataPacketMixin {
    // A client only ever copies one received packet in here, and the network buffer it comes from is 1,000,000 bytes.
    @Unique
    private static final int plz$ONE_PACKET = 1000000;

    @WrapOperation(method = "allocateLargeFileBB", at = @At(value = "INVOKE", target = "Ljava/nio/ByteBuffer;allocate(I)Ljava/nio/ByteBuffer;"))
    private ByteBuffer plz$onePacket(int size, Operation<ByteBuffer> original) {
        return original.call(PLZPerf.COMPACT_DATA && GameClient.client && !GameServer.server ? plz$ONE_PACKET : size);
    }
}
