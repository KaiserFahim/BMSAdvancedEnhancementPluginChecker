package bms.enchantcheck;
import java.util.*;
/** Only hypothetical enchantment IDs and levels are stored; never real items or books. */
public final class PreviewPlan {
  private final LinkedHashMap<String,Integer> choices=new LinkedHashMap<>();
  public Map<String,Integer> entries(){return Collections.unmodifiableMap(choices);}
  public int level(String id){return choices.getOrDefault(id,0);}
  public void choose(String id,int level){if(level<1)throw new IllegalArgumentException("Positive level required");choices.put(id,level);}
  public void remove(String id){choices.remove(id);}
  public void clear(){choices.clear();}
  public int size(){return choices.size();}
}
