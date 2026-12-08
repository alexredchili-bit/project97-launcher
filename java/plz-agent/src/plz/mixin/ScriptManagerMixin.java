package plz.mixin;

import java.util.ArrayList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import plz.agent.LuaPublic;
import zombie.plz.PLZRuntimeRecipes;
import zombie.plz.access.PLZScriptManagerAccess;
import zombie.scripting.ScriptBucketCollection;
import zombie.scripting.ScriptManager;
import zombie.scripting.entity.components.crafting.CraftRecipe;

@Mixin(ScriptManager.class)
abstract class ScriptManagerMixin implements PLZScriptManagerAccess {
    @Shadow
    @Final
    private ScriptBucketCollection<CraftRecipe> craftRecipes;

    @Override
    public ScriptBucketCollection<CraftRecipe> plzCraftRecipes() {
        return this.craftRecipes;
    }

    @Unique
    @LuaPublic
    private static ArrayList<String> plzRecipeCheck(String text) {
        return PLZRuntimeRecipes.check(text);
    }

    @Unique
    @LuaPublic
    private static ArrayList<String> plzRecipeApply(String text) {
        return PLZRuntimeRecipes.apply(text);
    }

    @Unique
    @LuaPublic
    private static boolean plzRecipeRemove(String fullType) {
        return PLZRuntimeRecipes.remove(fullType);
    }

    @Unique
    @LuaPublic
    private static ArrayList<String> plzRecipeNames() {
        return PLZRuntimeRecipes.names();
    }
}
