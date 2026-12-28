package plz.mixin.client.lowmem;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import zombie.plz.access.PLZTexturePackPageAccess;

@Mixin(targets = "zombie.fileSystem.TexturePackDevice$Page")
abstract class TexturePackDevice_PageMixin implements PLZTexturePackPageAccess {
    @Unique
    private long plz$size;

    @Override
    public long plzSize() {
        return this.plz$size;
    }

    @Override
    public void plzSetSize(long size) {
        this.plz$size = size;
    }
}
