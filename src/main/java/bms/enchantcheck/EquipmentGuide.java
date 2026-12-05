package bms.enchantcheck;
import java.util.*;
import java.util.function.Predicate;
import org.bukkit.Material;

/** Equipment labels derived from the same runtime rules as the checker. */
public final class EquipmentGuide {
  static String family(Material m){
    String n=m.name();
    for(String suffix:List.of("HELMET","CHESTPLATE","LEGGINGS","BOOTS","SWORD","PICKAXE","AXE","SHOVEL","HOE","SPEAR"))
      if(n.endsWith("_"+suffix))return switch(suffix){
        case "HELMET"->"Helmets";case "CHESTPLATE"->"Chestplates";case "LEGGINGS"->"Leggings";case "BOOTS"->"Boots";
        case "SWORD"->"Swords";case "PICKAXE"->"Pickaxes";case "AXE"->"Axes";case "SHOVEL"->"Shovels";case "HOE"->"Hoes";default->"Spears";
      };
    return VanillaGuide.name(n.toLowerCase(Locale.ROOT));
  }
  public static List<String> describe(Predicate<Material> accepts){
    Map<String,Integer> all=new LinkedHashMap<>(),allowed=new LinkedHashMap<>();
    for(Material m:Material.values()){
      if(m.name().startsWith("LEGACY_")||m.isAir()||!m.isItem())continue;
      String group=family(m);all.merge(group,1,Integer::sum);
      if(accepts.test(m))allowed.merge(group,1,Integer::sum);
    }
    List<String> labels=new ArrayList<>();
    var armor=List.of("Helmets","Chestplates","Leggings","Boots");
    if(armor.stream().allMatch(allowed::containsKey)){
      boolean partial=armor.stream().anyMatch(g->!allowed.get(g).equals(all.get(g)));
      labels.add("All armor pieces"+(partial?" (some materials)":""));armor.forEach(allowed::remove);
    }
    var order=List.of("Swords","Axes","Bow","Crossbow","Trident","Mace","Spears","Shield","Helmets","Chestplates","Leggings","Boots","Elytra","Pickaxes","Shovels","Hoes","Fishing Rod","Shears");
    for(String group:order)if(allowed.containsKey(group)){
      labels.add(group+(allowed.get(group).equals(all.get(group))?"":" (some materials)"));allowed.remove(group);
    }
    allowed.keySet().stream().sorted().forEach(g->labels.add(g+(allowed.get(g).equals(all.get(g))?"":" (some materials)")));
    if(labels.isEmpty())labels.add("No standard equipment configured; check a specific item.");
    return List.copyOf(labels);
  }
}
