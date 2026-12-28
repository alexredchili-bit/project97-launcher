package zombie.plz;

import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import zombie.characters.IsoGameCharacter;
import zombie.characters.IsoPlayer;
import zombie.core.skinnedmodel.population.ClothingItem;
import zombie.core.skinnedmodel.visual.ItemVisual;
import zombie.core.skinnedmodel.visual.ItemVisuals;

public final class PLZHelmetHair {
    private static final Set<String> FEMALE = Set.of(
        "kate", "long2", "long2curly", "katecurly", "ponytailbraids", "clementine", "lucian", "ots", "b_shanti", "f_mitsuru",
        "f_mitsuruponytail", "f_jeanette", "f_power", "f_powertied", "f_taurie", "f_yaki_verylongparted", "f_yaki_tiedhalfdown",
        "f_yaki_lowponytail", "f_yaki_crofthair", "f_yaki_rochefort", "f_yaki_cheerleader", "f_yaki_sidebraid",
        "f_yaki_doublebraids", "f_yaki_pigtails", "f_yaki_yaki", "f_ttrp_betsy", "f_ttrp_cassie", "f_ttrp_cheerleader",
        "f_ttrp_jessica", "f_ttrp_jinx", "f_ttrp_lara", "f_ttrp_luna", "f_ttrp_lydia", "f_ttrp_penelope", "f_ttrp_persephone",
        "f_ttrp_taki", "f_ttrp_arabella", "f_ttrp_cranberry", "f_ttrp_cutiepie", "f_ttrp_doublebun", "f_ttrp_freya",
        "f_ttrp_iona", "f_ttrp_ponyland", "f_ttrp_uvlak4", "f_ttrp_alma", "f_ttrp_caroline", "f_ttrp_celeste", "f_ttrp_loretta",
        "f_ttrp_ruth", "f_ttrp_teresa", "f_ttrp_wednesday", "f_ttrp_hopper", "f_ttrp_aponi", "f_ttrp_eden"
    );

    private static final Set<String> MALE = Set.of(
        "mullet", "mulletcurly", "ponytailbraids", "lucian", "ots", "m_redfield", "m_goth", "m_rickshow", "m_hero", "m_herotail",
        "m_redfieldlow", "m_alanwake", "m_jeanette", "m_overeyeshaggy", "m_overeyeshaggyg1", "m_overeyeshaggyleftg1", "m_power",
        "m_powertied", "m_taurie", "m_yaki_verylongparted", "m_yaki_crofthair", "m_yaki_braidedponytail", "m_yaki_yaki",
        "m_yaki_pigtails", "m_yaki_doublebraids", "m_yaki_jessica", "m_yaki_lowponytail", "m_yaki_rochefort",
        "m_yaki_cheerleader", "m_yaki_sidebraid", "m_yaki_tiedhalfdown", "m_yaki_dreadlocks", "m_ttrp_longleftpart",
        "m_ttrp_pulledtail", "m_ttrp_skatercut", "m_ttrp_slickback", "m_ttrp_pony", "m_ttrp_sephiroth", "m_ttrp_radz"
    );

    // Helmets and caps whose item type does not say so.
    private static final Set<String> NAMED_OTHERWISE = Set.of(
        "hat_army", "hat_armywwii", "hat_armydesert", "hat_armydesertnew", "hat_swat", "hat_fireman", "hat_golfhat",
        "hat_golfhattint", "neuralhat", "hat_tacticalblue", "hat_tacticalgray", "hat_tacticalgreen", "hat_riot_tactical",
        "hat_riot_prison", "hat_crash_tactical"
    );

    private static final Set<String> SHOWING = ConcurrentHashMap.newKeySet();

    private PLZHelmetHair() {
    }

    public static void setShowing(String username, boolean showing) {
        if (username == null || username.isEmpty()) {
            return;
        }
        if (showing) {
            SHOWING.add(username);
        } else {
            SHOWING.remove(username);
        }
    }

    public static boolean isShowing(String username) {
        return username != null && SHOWING.contains(username);
    }

    public static void clearAll() {
        SHOWING.clear();
    }

    public static boolean isApproved(boolean female, String hairName) {
        return hairName != null && (female ? FEMALE : MALE).contains(hairName.toLowerCase(Locale.ROOT));
    }

    public static boolean isHelmet(String itemType) {
        if (itemType == null) {
            return false;
        }
        String name = itemType.substring(itemType.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        return name.contains("helm") && !name.contains("cloak")
            || name.contains("hardhat")
            || name.startsWith("hat_") && name.contains("cap")
            || name.endsWith("cap")
            || name.contains("cap_")
            || NAMED_OTHERWISE.contains(name);
    }

    // MedievalZ gives these hoods no hat category, so only the name tells.
    private static boolean isHoodOverHelmet(String itemType) {
        return itemType != null && itemType.toLowerCase(Locale.ROOT).endsWith("cloak_uphelm");
    }

    public static boolean keepsHair(IsoGameCharacter chr, boolean female, String hairName, ItemVisuals worn) {
        if (SHOWING.isEmpty() || !(chr instanceof IsoPlayer player) || !isShowing(player.getUsername()) || !isApproved(female, hairName)) {
            return false;
        }
        ItemVisuals visuals = worn;
        if (visuals == null) {
            visuals = new ItemVisuals();
            chr.getItemVisuals(visuals);
        }
        String[] types = new String[visuals.size()];
        String[] categories = new String[visuals.size()];
        for (int i = 0; i < types.length; i++) {
            ItemVisual visual = visuals.get(i);
            ClothingItem clothing = visual.getClothingItem();
            types[i] = visual.getItemType();
            if (clothing != null && clothing.isHat()) {
                categories[i] = clothing.hatCategory;
            }
        }
        return helmetDecides(types, categories);
    }

    /** False when a hood or balaclava is worn too, as that still has to hide the hair. */
    static boolean helmetDecides(String[] types, String[] categories) {
        boolean helmet = false;
        for (int i = 0; i < types.length; i++) {
            if (isHoodOverHelmet(types[i])) {
                return false;
            }
            if (categories[i] == null) {
                continue;
            }
            if (isHelmet(types[i])) {
                helmet = true;
            } else if (categories[i].toLowerCase(Locale.ROOT).startsWith("nohair")) {
                return false;
            }
        }
        return helmet;
    }
}
