package plz.mixin;

import java.io.File;
import java.util.Locale;
import java.util.Set;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import zombie.Lua.ModStorage;

@Mixin(ModStorage.class)
abstract class ModStorageMixin {
    // The Discord bot, launcher, perf probe and box backups all read these files under Zomboid/Lua.
    @Unique
    private static final Set<String> PLZ_LEGACY_ROOT_MODS = Set.of(
        "projectlifezoidcore", "plz_factions", "plz_mdt", "plz_skateboards", "plz_tailoring"
    );

    @ModifyArg(
        method = "forMod",
        at = @At(value = "INVOKE", target = "Lzombie/Lua/ModStorage;<init>(Ljava/lang/String;Ljava/io/File;Ljava/io/File;)V"),
        index = 1
    )
    private static File plz$keepLegacyRoot(String modId, File root, File legacyRoot) {
        return PLZ_LEGACY_ROOT_MODS.contains(modId.toLowerCase(Locale.ROOT)) ? legacyRoot : root;
    }
}
