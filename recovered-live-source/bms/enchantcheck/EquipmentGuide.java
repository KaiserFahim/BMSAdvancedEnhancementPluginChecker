/*
 * Decompiled with CFR 0.152.
 */
package bms.enchantcheck;

import bms.enchantcheck.VanillaGuide;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import org.bukkit.Material;

public final class EquipmentGuide {
    static String family(Material material) {
        String string = material.name();
        for (String string2 : List.of("HELMET", "CHESTPLATE", "LEGGINGS", "BOOTS", "SWORD", "PICKAXE", "AXE", "SHOVEL", "HOE", "SPEAR")) {
            if (!string.endsWith("_" + string2)) continue;
            return switch (string2) {
                case "HELMET" -> "Helmets";
                case "CHESTPLATE" -> "Chestplates";
                case "LEGGINGS" -> "Leggings";
                case "BOOTS" -> "Boots";
                case "SWORD" -> "Swords";
                case "PICKAXE" -> "Pickaxes";
                case "AXE" -> "Axes";
                case "SHOVEL" -> "Shovels";
                case "HOE" -> "Hoes";
                default -> "Spears";
            };
        }
        return VanillaGuide.name(string.toLowerCase(Locale.ROOT));
    }

    public static List<String> describe(Predicate<Material> predicate) {
        LinkedHashMap<String, Integer> linkedHashMap = new LinkedHashMap<String, Integer>();
        LinkedHashMap<String, Integer> linkedHashMap2 = new LinkedHashMap<String, Integer>();
        for (Material material : Material.values()) {
            if (material.name().startsWith("LEGACY_") || material.isAir() || !material.isItem()) continue;
            String string2 = EquipmentGuide.family(material);
            linkedHashMap.merge(string2, 1, Integer::sum);
            if (!predicate.test(material)) continue;
            linkedHashMap2.merge(string2, 1, Integer::sum);
        }
        ArrayList arrayList = new ArrayList();
        List<String> list = List.of("Helmets", "Chestplates", "Leggings", "Boots");
        if (list.stream().allMatch(linkedHashMap2::containsKey)) {
            int n = list.stream().anyMatch(string -> !((Integer)linkedHashMap2.get(string)).equals(linkedHashMap.get(string))) ? 1 : 0;
            arrayList.add("All armor pieces" + (n != 0 ? " (some materials)" : ""));
            list.forEach(linkedHashMap2::remove);
        }
        List<String> list2 = List.of("Swords", "Axes", "Bow", "Crossbow", "Trident", "Mace", "Spears", "Shield", "Helmets", "Chestplates", "Leggings", "Boots", "Elytra", "Pickaxes", "Shovels", "Hoes", "Fishing Rod", "Shears");
        for (String string2 : list2) {
            if (!linkedHashMap2.containsKey(string2)) continue;
            arrayList.add(string2 + (((Integer)linkedHashMap2.get(string2)).equals(linkedHashMap.get(string2)) ? "" : " (some materials)"));
            linkedHashMap2.remove(string2);
        }
        linkedHashMap2.keySet().stream().sorted().forEach(string -> arrayList.add(string + (((Integer)linkedHashMap2.get(string)).equals(linkedHashMap.get(string)) ? "" : " (some materials)")));
        if (arrayList.isEmpty()) {
            arrayList.add("No standard equipment configured; check a specific item.");
        }
        return List.copyOf(arrayList);
    }
}

