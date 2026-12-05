/*
 * Decompiled with CFR 0.152.
 */
package bms.enchantcheck;

import java.util.Map;

public final class VanillaGuide {
    public static final Map<String, String> DESCRIPTIONS = Map.ofEntries(Map.entry("aqua_affinity", "Removes the underwater block-mining speed penalty."), Map.entry("bane_of_arthropods", "Adds damage against arthropods and briefly slows them."), Map.entry("binding_curse", "Prevents removing equipped cursed armour normally until death or breakage."), Map.entry("blast_protection", "Reduces explosion damage and explosion knockback."), Map.entry("breach", "Reduces how effectively the target's armour protects against mace attacks."), Map.entry("channeling", "Calls lightning when a thrown trident hits a suitable target during a thunderstorm."), Map.entry("density", "Adds mace smash damage for each block fallen."), Map.entry("depth_strider", "Reduces movement slowdown while moving underwater."), Map.entry("efficiency", "Increases mining speed when using a suitable tool."), Map.entry("feather_falling", "Reduces damage from falling and ender-pearl landings."), Map.entry("fire_aspect", "Sets targets on fire when struck with the enchanted weapon."), Map.entry("fire_protection", "Reduces fire damage and the time spent burning."), Map.entry("flame", "Makes arrows fired from a bow ignite targets."), Map.entry("fortune", "Improves the amount or chance of eligible mined block drops."), Map.entry("frost_walker", "Creates temporary ice while walking over water; protects against magma-block damage."), Map.entry("impaling", "Adds trident damage against aquatic mobs in Java Edition."), Map.entry("infinity", "Fires normal arrows without consuming them while at least one normal arrow is carried. Special arrows are not infinite."), Map.entry("knockback", "Pushes struck targets farther away."), Map.entry("looting", "Increases eligible mob drop amounts and rare-drop chances."), Map.entry("loyalty", "Returns a thrown trident after it hits something."), Map.entry("luck_of_the_sea", "Improves treasure chances and reduces junk chances when fishing."), Map.entry("lunge", "Propels the wielder forward during a spear jab, using hunger and weapon durability."), Map.entry("lure", "Shortens the wait before a fish bites."), Map.entry("mending", "Uses collected experience to repair an eligible held or equipped item instead of adding that experience to the player."), Map.entry("multishot", "Fires three crossbow projectiles for one projectile consumed; costs extra durability."), Map.entry("piercing", "Allows crossbow arrows to pass through multiple targets and shields."), Map.entry("power", "Increases bow-arrow damage."), Map.entry("projectile_protection", "Reduces eligible projectile damage."), Map.entry("protection", "Reduces most damage types while the enchanted armour is worn."), Map.entry("punch", "Increases knockback from bow arrows."), Map.entry("quick_charge", "Reduces the time needed to load a crossbow."), Map.entry("respiration", "Extends underwater breathing time and helps resist drowning damage."), Map.entry("riptide", "Propels the wielder with the trident while in water or rain, replacing the normal throw."), Map.entry("sharpness", "Adds damage to melee weapon attacks."), Map.entry("silk_touch", "Makes eligible mined blocks drop themselves instead of their usual drops."), Map.entry("smite", "Adds melee damage against undead mobs."), Map.entry("soul_speed", "Increases walking speed on soul sand and soul soil; can consume boot durability."), Map.entry("sweeping_edge", "Increases damage dealt to secondary targets by sword sweep attacks."), Map.entry("swift_sneak", "Increases movement speed while sneaking."), Map.entry("thorns", "Can damage attackers when the enchanted armour is struck, costing extra durability."), Map.entry("unbreaking", "Gives an item a chance to avoid durability consumption, making it last longer."), Map.entry("vanishing_curse", "Causes the item to disappear on death instead of dropping when inventory is not kept."), Map.entry("wind_burst", "Launches the wielder upward after a successful mace smash attack."));

    public static String name(String string) {
        StringBuilder stringBuilder = new StringBuilder();
        for (String string2 : string.split("_")) {
            if (stringBuilder.length() > 0) {
                stringBuilder.append(' ');
            }
            stringBuilder.append(Character.toUpperCase(string2.charAt(0))).append(string2.substring(1));
        }
        return stringBuilder.toString();
    }

    public static String description(String string, int n) {
        String string2 = DESCRIPTIONS.getOrDefault(string, "This enchantment is supplied by the server's enchantment registry.");
        return string2 + (String)(switch (string) {
            case "sharpness" -> " At level " + n + ": +" + (0.5 * (double)n + 0.5) + " attack damage.";
            case "power" -> " At level " + n + ": +" + 25 * (n + 1) + "% arrow damage.";
            case "density" -> " At level " + n + ": +" + 0.5 * (double)n + " damage per block fallen.";
            case "breach" -> " At level " + n + ": " + 15 * n + "% reduction in armour effectiveness.";
            default -> "";
        });
    }
}

