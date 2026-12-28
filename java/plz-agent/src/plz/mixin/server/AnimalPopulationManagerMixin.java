package plz.mixin.server;

import java.util.ArrayList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import zombie.characters.animals.AnimalPopulationManager;
import zombie.characters.animals.IsoAnimal;
import zombie.debug.DebugLog;
import zombie.iso.IsoChunk;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoMovingObject;
import zombie.plz.PLZFixes;
import zombie.plz.access.PLZIsoAnimalAccess;

@Mixin(AnimalPopulationManager.class)
abstract class AnimalPopulationManagerMixin {
    // One half-built animal throws out of every unload attempt, so its cell and all cells after it never unload or save.
    @Inject(method = "removeChunkFromWorld", at = @At("HEAD"))
    private void plz$dropHalfBuiltAnimals(IsoChunk chunk, CallbackInfo ci) {
        if (!PLZFixes.on(PLZFixes.ANIMAL_UPDATE_GUARD)) {
            return;
        }

        for (int z = chunk.getMinLevel(); z <= chunk.getMaxLevel(); z++) {
            for (int y = 0; y < 8; y++) {
                for (int x = 0; x < 8; x++) {
                    IsoGridSquare square = chunk.getGridSquare(x, y, z);
                    if (square != null && !square.getMovingObjects().isEmpty()) {
                        this.plz$dropFrom(square);
                    }
                }
            }
        }
    }

    @Unique
    private void plz$dropFrom(IsoGridSquare square) {
        ArrayList<IsoMovingObject> moving = square.getMovingObjects();
        for (int i = moving.size() - 1; i >= 0; i--) {
            if (moving.get(i) instanceof IsoAnimal animal && animal.getData() == null) {
                moving.remove(i);
                ((PLZIsoAnimalAccess) animal).plzDetachFromWorld();
                PLZFixes.hit(PLZFixes.ANIMAL_UPDATE_GUARD);
                DebugLog.log("PLZFixes: removed a half-built animal at " + square.getX() + "," + square.getY() + "," + square.getZ()
                    + " before its chunk unloads");
            }
        }
    }
}
