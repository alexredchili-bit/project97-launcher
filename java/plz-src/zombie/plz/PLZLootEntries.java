package zombie.plz;

import java.util.HashMap;
import zombie.inventory.ItemPickerJava;

/** The loot tables hold millions of entries that repeat the same item and chance; equal ones become one object. */
public final class PLZLootEntries {
    private static final HashMap<String, HashMap<Float, ItemPickerJava.ItemPickerItem>> shared = new HashMap<>();

    private PLZLootEntries() {
    }

    public static Object share(Object entry) {
        if (!PLZPerf.SHARED_LOOT_ENTRIES || !(entry instanceof ItemPickerJava.ItemPickerItem item)) {
            return entry;
        }
        ItemPickerJava.ItemPickerItem first = shared.computeIfAbsent(item.itemName, k -> new HashMap<>(4)).putIfAbsent(item.chance, item);
        return first == null ? item : first;
    }

    public static void parsed() {
        shared.clear();
    }
}
