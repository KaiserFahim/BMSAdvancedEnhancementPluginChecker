package bms.enchantcheck;

import java.io.File;
import java.lang.reflect.Proxy;
import java.util.*;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import net.advancedplugins.ae.api.AEAPI;
import net.advancedplugins.ae.enchanthandler.enchantments.AdvancedEnchantment;
import net.advancedplugins.ae.utils.nbt.NBTapi;
import net.advancedplugins.ae.impl.utils.VanillaEnchants;

/** No item custody: the inventory item is never removed, returned, enchanted or consumed. */
public final class BMSAdvancedEnhancementPluginChecker extends JavaPlugin implements Listener,CommandExecutor {
  static final int INPUT=10,PAGE_SIZE=27;
  static final NamespacedKey GHOST=new NamespacedKey("bms_enchant_preview","locked_gui_copy");
  final Map<String,List<String>> equipmentLabels=new HashMap<>();
  final Map<UUID,Session> sessions=new HashMap<>();final Map<UUID,Long> opened=new HashMap<>();
  static final class Session implements InventoryHolder {
    final UUID owner;final Inventory inventory;final PreviewPlan plan=new PreviewPlan();
    ItemStack snapshot;int mode,category,filter,page;List<Row> shown=List.of();
    Session(UUID id){this(id,"BMS Enchantments");}
    Session(UUID id,String title){owner=id;inventory=Bukkit.createInventory(this,54,title);}
    public Inventory getInventory(){return inventory;}
    void select(ItemStack original){snapshot=original.clone();snapshot.setAmount(1);plan.clear();page=0;}
  }
  record State(Map<String,Integer> custom,Map<Enchantment,Integer> vanilla){}
  record Row(String key,String name,AdvancedEnchantment custom,Enchantment vanilla,int current,int original,int selected,int max,List<String> blocked,List<String> notes){
    boolean available(){return blocked.isEmpty();}boolean isCustom(){return custom!=null;}
  }
  public void onEnable(){
    saveDefaultConfig();for(String cmd:List.of("engui","bmsenchantnpc","bmsenchantaudit"))getCommand(cmd).setExecutor(this);
    Bukkit.getPluginManager().registerEvents(this,this);
    Bukkit.getScheduler().runTaskTimer(this,()->{for(Player p:Bukkit.getOnlinePlayers())cleanGhosts(p);},10,10);
    getLogger().info("BMS Advanced Enhancement Plugin Checker enabled. Preview copies only; remote permission bmsenchants.gui; free NPC access.");
  }
  public void onDisable(){for(UUID id:new ArrayList<>(sessions.keySet())){Player p=Bukkit.getPlayer(id);if(p!=null)p.closeInventory();}sessions.clear();for(Player p:Bukkit.getOnlinePlayers())cleanGhosts(p);}
  YamlConfiguration aeConfig(){return YamlConfiguration.loadConfiguration(new File(getDataFolder().getParentFile(),"AdvancedEnchantments/config.yml"));}
  boolean nearNpc(Player p){var c=YamlConfiguration.loadConfiguration(new File(getDataFolder().getParentFile(),"LivingNPC/characters/"+getConfig().getString("npc-id","enchantments")+"/character.yml"));World w=Bukkit.getWorld(c.getString("world","spawn"));return w!=null&&w.equals(p.getWorld())&&p.getLocation().distanceSquared(new Location(w,c.getDouble("x"),c.getDouble("y"),c.getDouble("z")))<=64;}
  public boolean onCommand(CommandSender sender,Command cmd,String label,String[] args){
    if(cmd.getName().equals("bmsenchantaudit")){
      if(!sender.hasPermission("bmsenchants.admin"))return true;
      if(args.length>0&&args[0].equals("reload")){reloadConfig();equipmentLabels.clear();sender.sendMessage("BMS Advanced Enhancement Plugin Checker configuration reloaded.");}else audit(sender);return true;
    }
    if(cmd.getName().equals("bmsenchantnpc")){
      if(!(sender instanceof ConsoleCommandSender)||args.length!=1)return true;
      Player p=Bukkit.getPlayerExact(args[0]);if(p!=null&&nearNpc(p))open(p);return true;
    }
    if(!(sender instanceof Player p)){sender.sendMessage("Use /engui in game.");return true;}
    if(!p.hasPermission("bmsenchants.gui")){p.sendMessage("§eUse the Enchantments NPC for free access. §7Remote /engui access requires your rank's permission.");return true;}
    open(p);return true;
  }
  void open(Player p){
    long now=System.currentTimeMillis();if(now-opened.getOrDefault(p.getUniqueId(),0L)<700)return;opened.put(p.getUniqueId(),now);
    if(p.getItemOnCursor()!=null&&!p.getItemOnCursor().getType().isAir()){p.sendMessage("§ePut the item on your cursor back in your inventory first.");return;}
    p.closeInventory();cleanGhosts(p);Session s=new Session(p.getUniqueId(),color(getConfig().getString("menu-title","BMS Enchantments")));sessions.put(p.getUniqueId(),s);render(p,s);p.openInventory(s.inventory);
  }
  static String color(String s){return ChatColor.translateAlternateColorCodes('&',Objects.toString(s,""));}
  static String plain(String s){return ChatColor.stripColor(color(s));}
  static ItemStack ghost(ItemStack item){ItemStack copy=item.clone();ItemMeta m=copy.getItemMeta();if(m!=null){m.getPersistentDataContainer().set(GHOST,PersistentDataType.BYTE,(byte)1);copy.setItemMeta(m);}return copy;}
  static boolean isGhost(ItemStack item){return item!=null&&item.hasItemMeta()&&item.getItemMeta().getPersistentDataContainer().has(GHOST,PersistentDataType.BYTE);}
  static ItemStack icon(Material material,String name,List<String> lore){ItemStack i=new ItemStack(material);ItemMeta m=i.getItemMeta();m.setDisplayName(color(name));m.setLore(lore.stream().map(BMSAdvancedEnhancementPluginChecker::color).toList());i.setItemMeta(m);return ghost(i);}
  static ItemStack analysis(ItemStack original){ItemStack c=original.clone();ItemMeta m=c.getItemMeta();if(m!=null&&!m.hasLore()){m.setLore(List.of("§0"));c.setItemMeta(m);}return c;}
  static void wrap(List<String> out,String text,String prefix){for(String part:plain(text).split("\\n|\\|")){StringBuilder line=new StringBuilder();for(String word:part.split("\\s+")){if(line.length()+word.length()>43&&line.length()>0){out.add(prefix+line);line.setLength(0);}if(line.length()>0)line.append(' ');line.append(word);}if(line.length()>0)out.add(prefix+line);}}
  void cleanGhosts(Player p){
    for(int i=0;i<p.getInventory().getSize();i++)if(isGhost(p.getInventory().getItem(i)))p.getInventory().setItem(i,null);
    if(isGhost(p.getItemOnCursor()))p.setItemOnCursor(null);
  }
  int permissionLimit(Player p){if(p.isOp())return 0;for(int i=30;i>0;i--)if(p.hasPermission("ae.limit."+i))return i;return 0;}
  CheckRules.Capacity capacity(Player p,Session s,State state,YamlConfiguration cfg){
    ItemStack original=analysis(s.snapshot);int baseUsed=NBTapi.getEnchantments(original).size();int baseUnique=AEAPI.getEnchantmentsOnItem(original).size();
    int used=baseUsed+state.custom().size()-baseUnique;
    var base=CheckRules.capacity(cfg.getBoolean("slots.enabled",true),baseUsed,NBTapi.getFreeSlots(original),permissionLimit(p));
    return new CheckRules.Capacity(base.limited(),used,base.total(),base.limited()?Math.max(0,base.total()-used):Integer.MAX_VALUE);
  }
  State state(Session s){return state(s,null);}
  State state(Session s,String skip){
    if(s.snapshot==null)return new State(new LinkedHashMap<>(),new LinkedHashMap<>());
    Map<String,Integer> custom=new LinkedHashMap<>(AEAPI.getEnchantmentsOnItem(analysis(s.snapshot)));Map<Enchantment,Integer> vanilla=new LinkedHashMap<>(s.snapshot.getEnchantments());
    if(s.snapshot.getItemMeta() instanceof EnchantmentStorageMeta meta)vanilla.putAll(meta.getStoredEnchants());
    for(var entry:s.plan.entries().entrySet()){
      if(entry.getKey().equals(skip))continue;
      if(entry.getKey().startsWith("c:")){String id=entry.getKey().substring(2);var e=AEAPI.getEnchantmentInstance(id);if(e==null)continue;for(String remove:e.getRemovedEnchants())custom.remove(remove);custom.put(id,entry.getValue());}
      else {Enchantment e=Registry.ENCHANTMENT.get(NamespacedKey.fromString(entry.getKey().substring(2)));if(e!=null)vanilla.put(e,entry.getValue());}
    }
    return new State(custom,vanilla);
  }
  String restriction(ItemStack item,YamlConfiguration cfg){
    if(!cfg.getBoolean("enchantLimitation.enabled",true))return null;
    String needle=color(cfg.getString("enchantLimitation.lore","&c&lUnmodifiable"));
    if(!needle.isEmpty()&&item.hasItemMeta()&&item.getItemMeta().hasLore()&&item.getItemMeta().getLore().stream().anyMatch(l->l.contains(needle)))return "This item is marked Unmodifiable for custom enchants.";
    String tag=cfg.getString("enchantLimitation.NBT-tag","");return !tag.isBlank()&&NBTapi.containsExternal(tag,item)?"Custom enchanting is blocked by an item protection tag.":null;
  }
  List<Row> rows(Player p,Session s,YamlConfiguration cfg){
    boolean checker=s.mode==2&&s.snapshot!=null;State state=checker?state(s):new State(Map.of(),Map.of());Map<String,Integer> original=checker?AEAPI.getEnchantmentsOnItem(analysis(s.snapshot)):Map.of();
    CheckRules.Capacity cap=checker?capacity(p,s,state,cfg):null;List<Row> out=new ArrayList<>();
    if(s.category==0)for(String id:AEAPI.getAllEnchantments()){
      var e=AEAPI.getEnchantmentInstance(id);if(e==null||!e.isEnabled()||checker&&!AEAPI.isApplicable(s.snapshot.getType(),id))continue;
      String key="c:"+id;int current=state.custom().getOrDefault(id,0),selected=checker?s.plan.level(key):0,base=original.getOrDefault(id,0);List<String> blocked=new ArrayList<>(),notes=new ArrayList<>();
      if(checker){
        String reason=restriction(analysis(s.snapshot),cfg);if(reason!=null)blocked.add(reason);
        if(current>=e.getHighestLevel()&&selected==0)blocked.add("Already at the maximum level.");
        if(base>0&&current<e.getHighestLevel()&&!cfg.getBoolean("combining.upgrade",true))blocked.add("Applying a higher custom book level is disabled.");
        for(String old:state.custom().keySet()){
          if(old.equals(id))continue;var other=AEAPI.getEnchantmentInstance(old);
          if(other!=null&&(e.isBlacklisted(other)||other.isBlacklisted(e)||other.getRemovedEnchants().contains(id)))blocked.add("Conflicts with "+other.getDisplayNoColor()+".");
        }
        for(Enchantment v:state.vanilla().keySet())if(e.isBlacklisted(v))blocked.add("Conflicts with vanilla "+VanillaGuide.name(v.getKey().getKey())+".");
        State requirementsState=selected>0?state(s,key):state;
        for(var req:e.getRequiredEnchants().entrySet()){
          int actual=requirementsState.custom().getOrDefault(req.getKey(),0);if(actual==0){Enchantment v=VanillaEnchants.displayNameToEnchant(req.getKey(),false);if(v!=null)actual=requirementsState.vanilla().getOrDefault(v,0);}
          if(CheckRules.needsLevel(actual,req.getValue()))blocked.add("Requires "+req.getKey()+(req.getValue()>0?" level "+req.getValue():"")+".");
        }
        boolean replaces=e.getRemovedEnchants().stream().anyMatch(state.custom()::containsKey);
        if(!CheckRules.hasSpace(cap,current>0,replaces))blocked.add("No custom slots left in this preview.");
        for(String removed:e.getRemovedEnchants())if(state.custom().containsKey(removed)||original.containsKey(removed))notes.add("Applying this replaces "+removed+".");
      }
      if(e.getDisabledWorlds().contains(p.getWorld().getName())||cfg.getStringList("disable-enchants."+p.getWorld().getName()).contains(id))notes.add("Effect disabled in your current world.");
      if(e.isNewOnly())notes.add("Configured as new-only in AdvancedEnchantments.");
      out.add(new Row(key,e.getDisplayNoColor(),e,null,current,base,selected,e.getHighestLevel(),blocked,notes));
    }
    else for(Enchantment e:Registry.ENCHANTMENT){
      if(!e.getKey().getNamespace().equals("minecraft")||checker&&!e.canEnchantItem(s.snapshot))continue;
      String key="v:"+e.getKey();int current=state.vanilla().getOrDefault(e,0),base=checker?s.snapshot.getEnchantmentLevel(e):0,selected=checker?s.plan.level(key):0;List<String> blocked=new ArrayList<>(),notes=new ArrayList<>();
      if(checker){
        if(current>=e.getMaxLevel()&&selected==0)blocked.add("Already at the maximum level.");
        for(Enchantment other:state.vanilla().keySet())if(other!=e&&(e.conflictsWith(other)||other.conflictsWith(e)))blocked.add("Conflicts with "+VanillaGuide.name(other.getKey().getKey())+".");
        for(String id:state.custom().keySet()){var c=AEAPI.getEnchantmentInstance(id);if(c!=null&&c.isBlacklisted(e))blocked.add("Conflicts with custom "+c.getDisplayNoColor()+".");}
      }
      if(e.isCursed())notes.add("Curse: consider the drawback before choosing it.");
      if(e.isTreasure())notes.add("Treasure enchantment; normal enchanting-table access may be restricted.");
      out.add(new Row(key,VanillaGuide.name(e.getKey().getKey()),null,e,current,base,selected,e.getMaxLevel(),blocked,notes));
    }
    out.sort(Comparator.comparing((Row r)->!r.available()).thenComparing(Row::name,String.CASE_INSENSITIVE_ORDER));return out;
  }
  List<String> equipment(Row row){
    return equipmentLabels.computeIfAbsent(row.key(),key->EquipmentGuide.describe(type->row.isCustom()?AEAPI.isApplicable(type,key.substring(2)):row.vanilla().canEnchantItem(new ItemStack(type))));
  }
  void render(Player p,Session s){
    Inventory inv=s.inventory;inv.clear();for(int i=0;i<54;i++)inv.setItem(i,icon(Material.GRAY_STAINED_GLASS_PANE," ",List.of()));
    inv.setItem(49,icon(Material.BARRIER,"&cClose",List.of("&7Your real item stays in your inventory.")));
    if(s.mode==0){
      inv.setItem(20,icon(Material.ENCHANTED_BOOK,"&b&lEnchantments",List.of("&7Browse every enabled server enchantment.","&7Separate custom and vanilla categories.","&7See equipment, effects and maximum levels.")));
      inv.setItem(24,icon(Material.ANVIL,"&d&lEnchantment Checker",List.of("&7Select an item to check compatibility.","&7Add hypothetical books to a preview.","&7See conflicts and remaining custom slots.","&aYour real item and books are never used.")));
      return;
    }
    inv.setItem(0,icon(Material.ARROW,"&bMain menu",List.of("&7Enchantments / Enchantment Checker")));
    inv.setItem(1,icon(s.category==0?Material.LIME_STAINED_GLASS_PANE:Material.ENCHANTED_BOOK,"&bCustom enchantments",List.of("&7AdvancedEnchantments installed on this server.")));
    inv.setItem(2,icon(s.category==1?Material.LIME_STAINED_GLASS_PANE:Material.BOOK,"&bVanilla enchantments",List.of("&7Normal Minecraft enchantments and books.")));
    String[] filters={"All compatible","Available","On item / preview","Blocked"};
    inv.setItem(4,icon(Material.HOPPER,"&eFilter: "+filters[s.filter],List.of("&7Click to change the filter.")));
    inv.setItem(8,icon(Material.BOOK,"&bHow the preview works",List.of("&7Click an inventory item to inspect a copy.","&7With an item selected, click a real enchanted","&7book below to simulate it without using it.","&7Left-click a result: add / increase one level.","&7Shift-left: preview its maximum level.","&7Right-click a result: remove its simulation.","&8No enchanting, costs or item transfer occurs.","&8Anvil XP and book success rates are not simulated.")));
    if(s.mode==2){
      inv.setItem(50,icon(Material.REDSTONE,"&eReset simulated enchants",List.of("&7Clear the plan; keep the item selected.")));
      if(s.snapshot==null){inv.setItem(INPUT,icon(Material.LIGHT_BLUE_STAINED_GLASS_PANE,"&b&lItem preview slot",List.of("&7Click a sword, armour piece or tool below.","&7Your real item remains in your inventory.")));inv.setItem(13,icon(Material.SPYGLASS,"&bSelect an item",List.of("&7Compatible books will appear below.")));s.shown=List.of();return;}
      inv.setItem(INPUT,ghost(s.snapshot));YamlConfiguration cfg=aeConfig();State state=state(s);var cap=capacity(p,s,state,cfg);
      List<String> lore=new ArrayList<>(List.of("&7Custom enchants used in preview: &f"+cap.used(),"&7Custom slot limit: &f"+(cap.limited()?cap.total():"Unlimited"),"&7Custom slots left: &f"+(cap.limited()?cap.free():"Unlimited"),"&7Vanilla enchants in preview: &f"+state.vanilla().size(),"&7Planned additions / upgrades: &f"+s.plan.size()," ","&7Vanilla enchants have no shared slot limit.","&7Conflicting enchants cannot be combined.","&7Available options are alternatives; they","&7may not all fit together in one build."));
      if(permissionLimit(p)>0)lore.add("&eRank limit: ae.limit."+permissionLimit(p));
      inv.setItem(12,icon(Material.COMPARATOR,"&b&lPreview summary",lore));
      List<String> plan=new ArrayList<>(List.of("&dSIMULATION ONLY — cannot be taken.","&7Only listed changes are being previewed."," "));
      for(var choice:s.plan.entries().entrySet())plan.add("&f"+choiceName(choice.getKey())+" "+choice.getValue());if(s.plan.size()==0)plan.add("&7No simulated changes yet.");
      ItemStack result=s.snapshot.clone();ItemMeta meta=result.getItemMeta();List<String> outputLore=meta.hasLore()?new ArrayList<>(meta.getLore()):new ArrayList<>();outputLore.addAll(plan.stream().map(BMSAdvancedEnhancementPluginChecker::color).toList());meta.setLore(outputLore);result.setItemMeta(meta);inv.setItem(14,ghost(result));
      inv.setItem(16,icon(Material.PAPER,"&dSelected preview changes",plan));
    }else inv.setItem(13,icon(Material.ENCHANTING_TABLE,"&b&lEnchantment catalogue",List.of("&7Browse all enabled server enchantments.","&7Hover over a book for equipment and effects.","&7Use the Checker to test an item and plan.")));
    YamlConfiguration cfg=aeConfig();List<Row> all=rows(p,s,cfg);
    List<Row> filtered=all.stream().filter(r->s.filter==0||s.filter==1&&r.available()||s.filter==2&&(r.current()>0||r.selected()>0)||s.filter==3&&!r.available()).toList();
    int pages=Math.max(1,(filtered.size()+PAGE_SIZE-1)/PAGE_SIZE);s.page=Math.min(s.page,pages-1);s.shown=new ArrayList<>(filtered.subList(Math.min(s.page*PAGE_SIZE,filtered.size()),Math.min((s.page+1)*PAGE_SIZE,filtered.size())));
    for(int i=0;i<s.shown.size();i++){
      Row r=s.shown.get(i);List<String> lore=new ArrayList<>(List.of("&7Category: &f"+(r.isCustom()?"Custom / "+plain(r.custom().getGroup().getDisplayName()):"Vanilla"),"&7Maximum level: &f"+r.max()));
      lore.add("&bApplies to:");wrap(lore,String.join(", ",equipment(r)),"&f");
      if(equipment(r).stream().anyMatch(x->x.contains("some materials")))lore.add("&8Use the Checker for your exact item material.");
      if(s.mode==2){lore.add("&7Originally on item: &f"+r.original());lore.add("&7Level in preview: &f"+r.current());if(r.selected()>0)lore.add("&dSelected simulation: level "+r.selected());}
      lore.add(" ");int descLevel=r.selected()>0?r.selected():r.current()>0?r.current():r.max();
      wrap(lore,r.isCustom()?r.custom().getLevelDescriptionOrFallback(descLevel):VanillaGuide.description(r.vanilla().getKey().getKey(),descLevel),"&7");lore.add(" ");
      if(s.mode==2){if(r.available())lore.add(r.selected()>0?"&dSelected in your preview":"&aAvailable for this preview");for(String reason:r.blocked())wrap(lore,reason,"&c");}
      for(String note:r.notes())wrap(lore,note,"&e");
      if(s.mode==2)lore.addAll(List.of(" ","&bLeft: +1 level • Shift-left: max","&bRight: undo this simulated change"));else lore.add("&8Catalogue only. No books are given.");
      String prefix=r.selected()>0?"&d":r.available()?"&a":"&c";
      inv.setItem(18+i,icon(r.available()?Material.ENCHANTED_BOOK:Material.BOOK,prefix+r.name(),lore));
    }
    if(filtered.isEmpty())inv.setItem(31,icon(Material.PAPER,"&eNo matching enchantments",List.of("&7Change category, filter, or selected item.")));
    inv.setItem(45,icon(Material.ARROW,"&bPrevious page",List.of("&7Page "+(s.page+1)+" / "+pages)));
    inv.setItem(53,icon(Material.ARROW,"&bNext page",List.of("&7Page "+(s.page+1)+" / "+pages)));
  }
  String choiceName(String key){if(key.startsWith("c:")){var e=AEAPI.getEnchantmentInstance(key.substring(2));return e==null?key:e.getDisplayNoColor();}return VanillaGuide.name(key.substring(key.indexOf(':',2)+1));}
  Row findRow(Player p,Session s,String key){int old=s.category;s.category=key.startsWith("c:")?0:1;try{return rows(p,s,aeConfig()).stream().filter(r->r.key().equals(key)).findFirst().orElse(null);}finally{s.category=old;}}
  boolean choose(Player p,Session s,String key,int level,boolean tell){
    Row row=findRow(p,s,key);if(row==null){if(tell)p.sendMessage("§cThat enchantment is not compatible with this item.");return false;}
    if(!row.available()){if(tell)p.sendMessage("§c"+String.join(" ",row.blocked()));return false;}
    if(level<=row.current()||level>row.max()){if(tell)p.sendMessage("§eThat level does not upgrade the preview, or exceeds the maximum.");return false;}
    s.plan.choose(key,level);
    if(row.isCustom())for(String removed:row.custom().getRemovedEnchants())s.plan.remove("c:"+removed);
    prune(p,s);if(tell)p.sendMessage("§dPreview: "+row.name()+" "+level+". §7No item or book was used.");return true;
  }
  void prune(Player p,Session s){
    boolean changed;do{changed=false;for(String key:new ArrayList<>(s.plan.entries().keySet())){Row r=findRow(p,s,key);if(r==null||!r.available()){s.plan.remove(key);changed=true;}}}while(changed);
  }
  boolean bookPreview(Player p,Session s,ItemStack book){
    if(s.snapshot==null)return false;boolean recognized=false,added=false;
    if(book.getItemMeta() instanceof EnchantmentStorageMeta meta&&!meta.getStoredEnchants().isEmpty()){
      recognized=true;for(var entry:meta.getStoredEnchants().entrySet()){
        String key="v:"+entry.getKey().getKey();Row row=findRow(p,s,key);int level=entry.getValue();
        if(row!=null&&row.current()==level)level=Math.min(row.max(),level+1);added|=choose(p,s,key,level,true);
      }
    }
    ItemStack copy=analysis(book);if(AEAPI.isCustomEnchantBook(copy)){
      recognized=true;String id=AEAPI.getBookEnchantment(copy);int level=AEAPI.getBookEnchantmentLevel(copy);if(id!=null)added|=choose(p,s,"c:"+id,level,true);
    }
    if(recognized){if(!added)p.sendMessage("§eThis book added no changes to the preview. See the blocked reasons.");return true;}return false;
  }
  static boolean supportedClick(ClickType click){return Set.of(ClickType.LEFT,ClickType.RIGHT,ClickType.SHIFT_LEFT,ClickType.SHIFT_RIGHT).contains(click);}
  @EventHandler(priority=EventPriority.LOWEST) public void click(InventoryClickEvent e){
    if(!(e.getView().getTopInventory().getHolder() instanceof Session s))return;e.setCancelled(true);
    if(!(e.getWhoClicked() instanceof Player p)||!s.owner.equals(p.getUniqueId())||sessions.get(p.getUniqueId())!=s||!supportedClick(e.getClick()))return;
    try{
      int slot=e.getRawSlot();
      if(slot>=54&&e.getClickedInventory()==p.getInventory()){
        if(s.mode!=2)return;ItemStack item=e.getCurrentItem();if(item==null||item.getType().isAir()||isGhost(item))return;
        if(!bookPreview(p,s,item)){s.select(item);p.sendMessage("§bInspecting a protected copy. §7Your real item stays in your inventory.");}
      }else if(slot==49){Bukkit.getScheduler().runTask(this,()->p.closeInventory());return;}
      else if(s.mode==0){if(slot==20)s.mode=1;else if(slot==24)s.mode=2;else return;s.page=0;s.filter=0;}
      else if(slot==0){s.mode=0;s.page=0;}
      else if(slot==1||slot==2){s.category=slot-1;s.page=0;}
      else if(slot==4){s.filter=(s.filter+1)%4;s.page=0;}
      else if(slot==45)s.page=Math.max(0,s.page-1);
      else if(slot==53)s.page++;
      else if(slot==50&&s.mode==2){s.plan.clear();s.page=0;}
      else if(slot==INPUT&&s.mode==2){s.snapshot=null;s.plan.clear();s.page=0;}
      else if(slot>=18&&slot<45&&slot-18<s.shown.size()&&s.mode==2&&s.snapshot!=null){
        Row row=s.shown.get(slot-18);
        if(e.isRightClick()){s.plan.remove(row.key());prune(p,s);}
        else choose(p,s,row.key(),e.isShiftClick()?row.max():row.current()+1,true);
      }else return;
      render(p,s);
    }catch(Exception ex){getLogger().severe("Preview failed; originals remain untouched: "+ex);Bukkit.getScheduler().runTask(this,()->p.closeInventory());}
  }
  @EventHandler(priority=EventPriority.HIGHEST) public void lockClick(InventoryClickEvent e){if(e.getView().getTopInventory().getHolder() instanceof Session)e.setCancelled(true);}
  @EventHandler(priority=EventPriority.LOWEST) public void dragEarly(InventoryDragEvent e){if(e.getView().getTopInventory().getHolder() instanceof Session)e.setCancelled(true);}
  @EventHandler(priority=EventPriority.HIGHEST) public void dragLate(InventoryDragEvent e){if(e.getView().getTopInventory().getHolder() instanceof Session)e.setCancelled(true);}
  @EventHandler(priority=EventPriority.HIGHEST) public void creative(InventoryCreativeEvent e){if(e.getView().getTopInventory().getHolder() instanceof Session||isGhost(e.getCursor()))e.setCancelled(true);}
  @EventHandler(priority=EventPriority.HIGHEST) public void drop(PlayerDropItemEvent e){if(isGhost(e.getItemDrop().getItemStack())){e.setCancelled(true);e.getItemDrop().remove();}}
  @EventHandler public void close(InventoryCloseEvent e){if(e.getInventory().getHolder() instanceof Session s&&e.getPlayer() instanceof Player p){if(sessions.get(p.getUniqueId())==s)sessions.remove(p.getUniqueId());cleanGhosts(p);}}
  @EventHandler public void quit(PlayerQuitEvent e){sessions.remove(e.getPlayer().getUniqueId());opened.remove(e.getPlayer().getUniqueId());cleanGhosts(e.getPlayer());}
  @EventHandler public void join(PlayerJoinEvent e){cleanGhosts(e.getPlayer());}
  @EventHandler(priority=EventPriority.HIGHEST) public void death(PlayerDeathEvent e){sessions.remove(e.getEntity().getUniqueId());e.getDrops().removeIf(BMSAdvancedEnhancementPluginChecker::isGhost);}
  Player syntheticPlayer(){
    World world=Bukkit.getWorld(getConfig().getString("audit-world","spawn"));if(world==null)world=Bukkit.getWorlds().getFirst();World selected=world;
    ItemStack[] items=new ItemStack[41];items[0]=new ItemStack(Material.BOW);
    PlayerInventory inventory=(PlayerInventory)Proxy.newProxyInstance(PlayerInventory.class.getClassLoader(),new Class[]{PlayerInventory.class},(proxy,method,args)->switch(method.getName()){
      case "getSize"->41;case "getType"->InventoryType.PLAYER;case "getItem"->items[(Integer)args[0]];case "getContents"->items.clone();
      default->throw new IllegalStateException("Audit attempted real inventory mutation: "+method.getName());
    });
    return (Player)Proxy.newProxyInstance(Player.class.getClassLoader(),new Class[]{Player.class},(proxy,method,args)->switch(method.getName()){
      case "getUniqueId"->UUID.fromString("85fb4720-a48c-4ee4-9408-4d2203fafca9");case "getName"->"SyntheticCheckerTest";case "getWorld"->selected;
      case "getInventory"->inventory;case "getItemOnCursor"->new ItemStack(Material.AIR);
      case "hasPermission","isOp"->false;case "sendMessage"->null;case "toString"->"Synthetic checker player";
      default->throw new IllegalStateException("Audit attempted player interaction: "+method.getName());
    });
  }
  InventoryView syntheticView(Player p,Session s){
    return (InventoryView)Proxy.newProxyInstance(InventoryView.class.getClassLoader(),new Class[]{InventoryView.class},(proxy,method,args)->switch(method.getName()){
      case "getTopInventory"->s.inventory;case "getBottomInventory"->p.getInventory();case "getPlayer"->p;case "getType"->InventoryType.CHEST;
      case "convertSlot"->(Integer)args[0]<54?(Integer)args[0]:(Integer)args[0]-54;
      case "getInventory"->(Integer)args[0]<0?null:(Integer)args[0]<54?s.inventory:p.getInventory();
      case "getCursor"->new ItemStack(Material.AIR);case "getTitle","getOriginalTitle"->"Synthetic checker test";
      case "getItem"->(Integer)args[0]<54?s.inventory.getItem((Integer)args[0]):p.getInventory().getItem((Integer)args[0]-54);
      case "countSlots"->90;case "getSlotType"->InventoryType.SlotType.CONTAINER;
      default->throw new IllegalStateException("Audit attempted native inventory transfer: "+method.getName());
    });
  }
  static void require(boolean value,String reason){if(!value)throw new IllegalStateException(reason);}
  void audit(CommandSender sender){
    try{
      Player p=syntheticPlayer();int syntheticMenus=0;
      for(Material type:List.of(Material.BOW,Material.DIAMOND_SWORD,Material.DIAMOND_HELMET,Material.DIAMOND_PICKAXE,Material.CROSSBOW)){
        ItemStack original=new ItemStack(type);byte[] bytes=original.serializeAsBytes();Session s=new Session(p.getUniqueId());s.mode=2;s.select(original);
        for(int category=0;category<2;category++)for(int filter=0;filter<4;filter++){s.category=category;s.filter=filter;render(p,s);s.page=1;render(p,s);syntheticMenus+=2;}
        require(Arrays.equals(bytes,original.serializeAsBytes())&&Arrays.equals(bytes,s.snapshot.serializeAsBytes()),"Original or snapshot changed");
        for(ItemStack icon:s.inventory.getContents())if(icon!=null)require(isGhost(icon),"Unmarked GUI item");
      }
      String[][] pairs={{"infinity","mending","BOW"},{"mending","infinity","BOW"},{"silk_touch","fortune","DIAMOND_PICKAXE"},{"sharpness","smite","DIAMOND_SWORD"},{"multishot","piercing","CROSSBOW"},{"protection","fire_protection","DIAMOND_HELMET"}};
      for(String[] pair:pairs){Session s=new Session(p.getUniqueId());s.mode=2;s.select(new ItemStack(Material.valueOf(pair[2])));String first="v:minecraft:"+pair[0],second="v:minecraft:"+pair[1];require(choose(p,s,first,1,false),"First vanilla selection failed: "+first);require(!findRow(p,s,second).available(),"Conflict not blocked: "+second);s.plan.remove(first);require(findRow(p,s,second).available(),"Conflict did not clear: "+second);}
      Session bookSession=new Session(p.getUniqueId());bookSession.mode=2;bookSession.select(new ItemStack(Material.BOW));
      ItemStack realBook=new ItemStack(Material.ENCHANTED_BOOK);EnchantmentStorageMeta bookMeta=(EnchantmentStorageMeta)realBook.getItemMeta();bookMeta.addStoredEnchant(Registry.ENCHANTMENT.get(NamespacedKey.minecraft("infinity")),1,false);realBook.setItemMeta(bookMeta);byte[] bookBefore=realBook.serializeAsBytes();
      require(bookPreview(p,bookSession,realBook)&&bookSession.plan.level("v:minecraft:infinity")==1,"Real-book preview failed");require(Arrays.equals(bookBefore,realBook.serializeAsBytes()),"Real book was modified");require(!findRow(p,bookSession,"v:minecraft:mending").available(),"Book preview did not update conflicts");
      Session custom=new Session(p.getUniqueId());custom.mode=2;custom.select(new ItemStack(Material.DIAMOND_SWORD));var cfg=aeConfig();var before=capacity(p,custom,state(custom),cfg);Row compatible=rows(p,custom,cfg).stream().filter(Row::available).findFirst().orElseThrow();require(choose(p,custom,compatible.key(),1,false),"Custom simulation failed");var after=capacity(p,custom,state(custom),cfg);require(after.used()==before.used()+1&&after.free()==before.free()-1,"Preview slot count failed");
      ItemStack orb=AEAPI.applyOrb(analysis(new ItemStack(Material.DIAMOND_SWORD)),13);custom.select(orb);require(capacity(p,custom,state(custom),cfg).total()==13,"Orb limit failed");
      int equipmentCount=0;Session catalogue=new Session(p.getUniqueId());catalogue.mode=1;
      for(int category=0;category<2;category++){
        catalogue.category=category;for(Row row:rows(p,catalogue,aeConfig())){require(!equipment(row).isEmpty(),"Missing equipment label: "+row.key());equipmentCount++;}
        render(p,catalogue);for(Row row:catalogue.shown){var lore=catalogue.inventory.getItem(18+catalogue.shown.indexOf(row)).getItemMeta().getLore();require(lore.stream().anyMatch(x->plain(x).equals("Applies to:")),"Equipment not rendered");}
      }
      for(var sample:Map.of("feather_falling","Boots","infinity","Bow","protection","All armor pieces").entrySet()){
        Row row=rows(p,catalogue,aeConfig()).stream().filter(r->r.key().equals("v:minecraft:"+sample.getKey())).findFirst().orElseThrow();
        require(equipment(row).contains(sample.getValue()),"Wrong equipment for "+sample.getKey()+": "+equipment(row));
      }
      int vanilla=0;for(Enchantment e:Registry.ENCHANTMENT)if(e.getKey().getNamespace().equals("minecraft")){require(VanillaGuide.DESCRIPTIONS.containsKey(e.getKey().getKey()),"Missing vanilla description: "+e.getKey());vanilla++;}
      for(ClickType type:List.of(ClickType.NUMBER_KEY,ClickType.SWAP_OFFHAND,ClickType.MIDDLE,ClickType.DOUBLE_CLICK,ClickType.DROP,ClickType.CONTROL_DROP,ClickType.CREATIVE))require(!supportedClick(type),"Unsafe click accepted: "+type);
      Session locked=new Session(p.getUniqueId());locked.mode=2;locked.select(p.getInventory().getItem(0));InventoryView view=syntheticView(p,locked);byte[] inventoryBefore=p.getInventory().getItem(0).serializeAsBytes();
      sessions.put(p.getUniqueId(),locked);
      try{
        for(ClickType type:List.of(ClickType.NUMBER_KEY,ClickType.SWAP_OFFHAND,ClickType.MIDDLE,ClickType.DOUBLE_CLICK,ClickType.DROP,ClickType.CONTROL_DROP,ClickType.CREATIVE)){
          InventoryClickEvent event=new InventoryClickEvent(view,InventoryType.SlotType.CONTAINER,INPUT,type,InventoryAction.UNKNOWN,0);click(event);lockClick(event);require(event.isCancelled(),"Unsafe event not cancelled");
        }
        InventoryClickEvent bottom=new InventoryClickEvent(view,InventoryType.SlotType.CONTAINER,54,ClickType.SHIFT_LEFT,InventoryAction.MOVE_TO_OTHER_INVENTORY);click(bottom);require(bottom.isCancelled(),"Shift-click escaped");
        InventoryDragEvent drag=new InventoryDragEvent(view,new ItemStack(Material.AIR),new ItemStack(Material.DIAMOND,2),false,Map.of(INPUT,new ItemStack(Material.DIAMOND)));dragEarly(drag);dragLate(drag);require(drag.isCancelled(),"Drag escaped");
        InventoryCreativeEvent creativeEvent=new InventoryCreativeEvent(view,InventoryType.SlotType.CONTAINER,INPUT,new ItemStack(Material.DIAMOND));creative(creativeEvent);require(creativeEvent.isCancelled(),"Creative copy escaped");
        close(new InventoryCloseEvent(view));close(new InventoryCloseEvent(view));require(Arrays.equals(inventoryBefore,p.getInventory().getItem(0).serializeAsBytes()),"Real item changed during event tests");
      }finally{sessions.remove(p.getUniqueId());}
      var remote=Bukkit.getPluginCommand("engui");var alias=Bukkit.getPluginCommand("enchantgui");require(remote!=null&&alias!=null&&remote.getPlugin()==this&&alias.getPlugin()==this,"Command ownership conflict");
      onCommand(p,remote,"engui",new String[0]);onCommand(p,getCommand("bmsenchantnpc"),"bmsenchantnpc",new String[]{"SyntheticCheckerTest"});require(!sessions.containsKey(p.getUniqueId()),"Permission bypass opened a menu");
      sender.sendMessage("BMS PREVIEW AUDIT PASS: equipmentLabels="+equipmentCount+" equipmentExamples=true syntheticMenus="+syntheticMenus+" vanillaDescriptions="+vanilla+" conflictPairs=6 customSlots=true orb13=true originalsUnchanged=true allGhostsMarked=true unsafeClickDragCreativeShiftAndDoubleCloseEventsBlocked=true unauthorizedRemoteAndNpcBlocked=true noRealPlayerItemsUsed=true");
    }catch(Throwable ex){getLogger().log(java.util.logging.Level.SEVERE,"Preview audit failed",ex);sender.sendMessage("BMS PREVIEW AUDIT FAILED: "+ex);}
  }
}
