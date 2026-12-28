package plz.mixin.client.lowmem;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import zombie.core.textures.TextureID;
import zombie.fileSystem.FileSystem;
import zombie.plz.access.PLZTextureIDParamsAccess;

@Mixin(TextureID.TextureIDAssetParams.class)
abstract class TextureID_TextureIDAssetParamsMixin implements PLZTextureIDParamsAccess {
    @Shadow
    FileSystem.SubTexture subTexture;

    @Shadow
    int flags;

    @Override
    public void plzSetFlags(int flags) {
        this.flags = flags;
    }

    @Override
    public int plzFlags() {
        return this.flags;
    }

    @Override
    public String plzPackName() {
        return this.subTexture == null ? null : this.subTexture.packName;
    }

    @Override
    public String plzPageName() {
        return this.subTexture == null ? null : this.subTexture.pageName;
    }
}
