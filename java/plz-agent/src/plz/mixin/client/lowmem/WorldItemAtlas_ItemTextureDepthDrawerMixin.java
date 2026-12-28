package plz.mixin.client.lowmem;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.ArrayList;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import zombie.core.ShaderHelper;
import zombie.core.SpriteRenderer;
import zombie.core.opengl.GLStateRenderThread;
import zombie.core.opengl.VBORenderer;
import zombie.core.textures.Texture;
import zombie.core.textures.TextureDraw;
import zombie.plz.access.PLZItemDrawerAccess;

@Mixin(targets = "zombie.core.skinnedmodel.model.WorldItemAtlas$ItemTextureDepthDrawer")
abstract class WorldItemAtlas_ItemTextureDepthDrawerMixin extends TextureDraw.GenericDrawer implements PLZItemDrawerAccess {
    @Unique
    private static boolean plz$batching;

    @Unique
    private static int plz$depthTexture;

    @Unique
    private ArrayList<TextureDraw.GenericDrawer> plz$behind;

    @Override
    public void plzAppend(Object drawer) {
        if (this.plz$behind == null) {
            this.plz$behind = new ArrayList<>();
        }
        this.plz$behind.add((TextureDraw.GenericDrawer) drawer);
    }

    @Inject(method = "render()V", at = @At("HEAD"), cancellable = true)
    private void plz$renderAll(CallbackInfo ci) {
        if (plz$batching || this.plz$behind == null || this.plz$behind.isEmpty()) {
            return;
        }
        ci.cancel();
        plz$batching = true;
        plz$depthTexture = -1;
        try {
            this.render();
            for (int i = 0; i < this.plz$behind.size(); i++) {
                this.plz$behind.get(i).render();
            }
        } finally {
            plz$batching = false;
            if (plz$depthTexture != -1) {
                VBORenderer.getInstance().flush();
                plz$leave();
            }
        }
    }

    // Only one depth atlas can be bound per flush, so a different one sends what is queued first.
    @WrapOperation(method = "render()V", at = @At(value = "INVOKE", target = "Lzombie/core/textures/Texture;getID()I"))
    private int plz$switchDepth(Texture depth, Operation<Integer> original) {
        int id = original.call(depth);
        if (plz$batching) {
            if (plz$depthTexture != -1 && plz$depthTexture != id) {
                VBORenderer.getInstance().flush();
                GL13.glActiveTexture(33985);
                GL11.glEnable(3553);
            }
            plz$depthTexture = id;
        }
        return id;
    }

    @Inject(method = "render()V", at = @At(value = "INVOKE", target = "Lzombie/core/opengl/VBORenderer;flush()V"), cancellable = true)
    private void plz$flushLater(CallbackInfo ci) {
        if (plz$batching) {
            ci.cancel();
        }
    }

    @Inject(method = "postRender", at = @At("HEAD"))
    private void plz$releaseAll(CallbackInfo ci) {
        if (this.plz$behind != null) {
            for (int i = 0; i < this.plz$behind.size(); i++) {
                this.plz$behind.get(i).postRender();
            }
            this.plz$behind.clear();
        }
    }

    // What vanilla does after every single item.
    @Unique
    private static void plz$leave() {
        GL13.glActiveTexture(33985);
        GL11.glBindTexture(3553, 0);
        GL11.glDisable(3553);
        GL13.glActiveTexture(33984);
        ShaderHelper.glUseProgramObjectARB(0);
        Texture.lastTextureID = -1;
        SpriteRenderer.ringBuffer.restoreBoundTextures = true;
        GLStateRenderThread.restore();
    }
}
