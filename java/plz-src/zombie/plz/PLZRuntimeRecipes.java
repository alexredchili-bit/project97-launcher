package zombie.plz;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.regex.Pattern;
import zombie.debug.DebugLog;
import zombie.entity.components.crafting.recipe.CraftRecipeManager;
import zombie.entity.components.resources.ResourceType;
import zombie.plz.access.PLZScriptManagerAccess;
import zombie.scripting.ScriptLoadMode;
import zombie.scripting.ScriptManager;
import zombie.scripting.ScriptParser;
import zombie.scripting.entity.components.crafting.CraftRecipe;
import zombie.scripting.entity.components.crafting.InputScript;
import zombie.scripting.entity.components.crafting.OutputScript;
import zombie.scripting.objects.ScriptModule;

public final class PLZRuntimeRecipes {
    public static final int MAX_TEXT = 65536;
    private static final String TAG = "craftRecipe";
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{1,64}");
    private static final LinkedHashMap<String, CraftRecipe> live = new LinkedHashMap<>();

    private PLZRuntimeRecipes() {
    }

    private static final class Built {
        final ScriptModule module;
        final String name;
        final String fullType;
        final String text;
        final CraftRecipe recipe;

        Built(ScriptModule module, String name, String body, CraftRecipe recipe) {
            this.module = module;
            this.name = name;
            this.fullType = module.name + "." + name;
            this.text = "module " + module.name + " {\n" + body + "\n}";
            this.recipe = recipe;
        }

        String reportLine() {
            return "ok:" + this.fullType + "\n" + this.text;
        }
    }

    public static ArrayList<String> check(String text) {
        return run(text, false);
    }

    public static ArrayList<String> apply(String text) {
        return run(text, true);
    }

    public static boolean remove(String fullType) {
        CraftRecipe recipe = live.remove(fullType);
        if (recipe == null) {
            return false;
        }

        unregister(recipe, fullType);
        CraftRecipeManager.Init();
        DebugLog.log("PLZ: runtime recipe removed " + fullType);
        return true;
    }

    public static ArrayList<String> names() {
        return new ArrayList<>(live.keySet());
    }

    private static ArrayList<String> run(String text, boolean commit) {
        ArrayList<String> report = new ArrayList<>();
        ArrayList<Built> built = new ArrayList<>();
        if (text == null || text.isBlank()) {
            report.add("err:The recipe text is empty.");
            return report;
        }

        if (text.length() > MAX_TEXT) {
            report.add("err:The recipe text is longer than " + MAX_TEXT + " characters.");
            return report;
        }

        for (String moduleToken : ScriptParser.parseTokens(ScriptParser.stripComments(text))) {
            parseModule(moduleToken.trim(), built, report);
        }

        if (report.isEmpty() && built.isEmpty()) {
            report.add("err:No craftRecipe blocks were found.");
        }

        if (!report.isEmpty() || !commit) {
            if (report.isEmpty()) {
                for (Built entry : built) {
                    report.add(entry.reportLine());
                }
            }

            return report;
        }

        for (Built entry : built) {
            CraftRecipe old = live.remove(entry.fullType);
            if (old != null) {
                unregister(old, entry.fullType);
            }

            entry.module.craftRecipes.getScriptMap().put(entry.name, entry.recipe);
            entry.module.craftRecipes.getScriptList().add(entry.recipe);
            collection().getFullTypeToScriptMap().put(entry.fullType, entry.recipe);
            live.put(entry.fullType, entry.recipe);
            report.add(entry.reportLine());
        }

        CraftRecipeManager.Init();
        DebugLog.log("PLZ: runtime recipes applied, live now " + live.keySet());
        return report;
    }

    private static void parseModule(String token, ArrayList<Built> built, ArrayList<String> report) {
        if (!token.startsWith("module")) {
            report.add("err:Everything must sit inside a module block, like module Base { ... }.");
            return;
        }

        int open = token.indexOf('{');
        int close = token.lastIndexOf('}');
        if (open < 0 || close <= open) {
            report.add("err:A module block is not closed.");
            return;
        }

        String moduleName = token.substring("module".length(), open).trim();
        ScriptModule module = ScriptManager.instance.moduleMap.get(moduleName);
        if (module == null || module.disabled) {
            report.add("err:There is no script module called " + moduleName + ".");
            return;
        }

        for (String inner : ScriptParser.parseTokens(token.substring(open + 1, close))) {
            String body = inner.trim();
            if (!body.startsWith(TAG)) {
                String kind = body.split("[\\s{]", 2)[0];
                report.add("err:Only craftRecipe blocks can be uploaded, found " + kind + ".");
                continue;
            }

            String name = body.split("[{}]", 2)[0].substring(TAG.length()).trim();
            if (!NAME.matcher(name).matches()) {
                report.add("err:Recipe name \"" + name + "\" may only use letters, digits and underscores.");
                continue;
            }

            String problem = build(module, name, body, built);
            if (problem != null) {
                report.add("err:" + name + ": " + problem);
            }
        }
    }

    private static String build(ScriptModule module, String name, String body, ArrayList<Built> built) {
        String fullType = module.name + "." + name;
        for (Built entry : built) {
            if (entry.fullType.equals(fullType)) {
                return "it is in the upload twice.";
            }
        }

        CraftRecipe existing = module.craftRecipes.getScriptMap().get(name);
        if (existing != null && live.get(fullType) != existing) {
            return "a recipe that ships with the game or a mod already has this name.";
        }

        CraftRecipe recipe = new CraftRecipe();
        try {
            recipe.setModule(module);
            recipe.InitLoadPP(name);
            recipe.Load(name, body);
            recipe.calculateScriptVersion();
            recipe.OnScriptsLoaded(ScriptLoadMode.Reload);
            recipe.OnLoadedAfterLua();
            recipe.OnPostWorldDictionaryInit();
        } catch (Exception ex) {
            return ex.getMessage() != null ? ex.getMessage() : ex.toString();
        }

        String problem = resolveProblem(recipe);
        if (problem != null) {
            return problem;
        }

        built.add(new Built(module, name, body, recipe));
        return null;
    }

    private static String resolveProblem(CraftRecipe recipe) {
        if (!recipe.isEnabled() || recipe.getObsolete()) {
            return "it is disabled or marked obsolete.";
        }

        if (recipe.getInputs().isEmpty() || recipe.getOutputs().isEmpty()) {
            return "it needs at least one input and one output.";
        }

        for (InputScript input : recipe.getInputs()) {
            if (input.getResourceType() == ResourceType.Item && input.getPossibleInputItems().isEmpty()) {
                return "an input names no item that exists: " + input.getOriginalLine();
            }
        }

        for (OutputScript output : recipe.getOutputs()) {
            if (output.getResourceType() == ResourceType.Item && output.getPossibleResultItems().isEmpty()) {
                return "an output names no item that exists: " + output.getOriginalLine();
            }
        }

        return null;
    }

    private static void unregister(CraftRecipe recipe, String fullType) {
        ScriptModule module = recipe.getModule();
        module.craftRecipes.getScriptMap().remove(recipe.getScriptObjectName());
        module.craftRecipes.getScriptList().remove(recipe);
        collection().getFullTypeToScriptMap().remove(fullType);
    }

    private static zombie.scripting.ScriptBucketCollection<CraftRecipe> collection() {
        return ((PLZScriptManagerAccess) (Object) ScriptManager.instance).plzCraftRecipes();
    }
}
