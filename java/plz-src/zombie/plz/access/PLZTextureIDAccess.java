package zombie.plz.access;

import zombie.core.textures.ImageData;
import zombie.plz.PLZTexturePager;

public interface PLZTextureIDAccess {
    PLZTexturePager.Page plzPage();

    void plzAdopt(PLZTexturePager.Page page, int width, int height);

    void plzTakeOverLater(PLZTexturePager.Page page);

    ImageData plzLimit(ImageData image, int flags);

    ImageData plzLimit(ImageData image);

    void plzUploadImage(ImageData image, int flags);

    void plzSetUploaded(int glId, int internalFormat);

    int plzGlId();

    int plzMinFilter();

    int plzMagFilter();

    void plzClearGlId();
}
