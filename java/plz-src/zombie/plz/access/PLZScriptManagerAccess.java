package zombie.plz.access;

import zombie.scripting.ScriptBucketCollection;
import zombie.scripting.entity.components.crafting.CraftRecipe;

public interface PLZScriptManagerAccess {
    ScriptBucketCollection<CraftRecipe> plzCraftRecipes();
}
