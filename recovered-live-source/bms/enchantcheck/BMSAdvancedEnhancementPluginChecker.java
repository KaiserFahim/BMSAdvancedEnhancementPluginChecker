/*
 * Decompiled with CFR 0.152.
 */
package bms.enchantcheck;

import bms.enchantcheck.CheckRules;
import bms.enchantcheck.EquipmentGuide;
import bms.enchantcheck.PreviewPlan;
import bms.enchantcheck.VanillaGuide;
import java.io.File;
import java.lang.invoke.CallSite;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import net.advancedplugins.ae.api.AEAPI;
import net.advancedplugins.ae.enchanthandler.enchantments.AdvancedEnchantment;
import net.advancedplugins.ae.impl.utils.VanillaEnchants;
import net.advancedplugins.ae.utils.nbt.NBTapi;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryCreativeEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

public final class BMSAdvancedEnhancementPluginChecker
extends JavaPlugin
implements Listener,
CommandExecutor {
    static final int INPUT = 10;
    static final int PAGE_SIZE = 27;
    static final NamespacedKey GHOST = new NamespacedKey("bms_enchant_preview", "locked_gui_copy");
    final Map<String, List<String>> equipmentLabels = new HashMap<String, List<String>>();
    final Map<UUID, Session> sessions = new HashMap<UUID, Session>();
    final Map<UUID, Long> opened = new HashMap<UUID, Long>();

    public void onEnable() {
        this.saveDefaultConfig();
        for (String string : List.of("engui", "bmsenchantnpc", "bmsenchantaudit")) {
            this.getCommand(string).setExecutor((CommandExecutor)this);
        }
        Bukkit.getPluginManager().registerEvents((Listener)this, (Plugin)this);
        Bukkit.getScheduler().runTaskTimer((Plugin)this, () -> {
            for (Player player : Bukkit.getOnlinePlayers()) {
                this.cleanGhosts(player);
            }
        }, 10L, 10L);
        this.getLogger().info("BMS Advanced Enhancement Plugin Checker enabled. Preview copies only; remote permission bmsenchants.gui; free NPC access.");
    }

    public void onDisable() {
        for (UUID uUID : new ArrayList<UUID>(this.sessions.keySet())) {
            Player player = Bukkit.getPlayer((UUID)uUID);
            if (player == null) continue;
            player.closeInventory();
        }
        this.sessions.clear();
        for (UUID uUID : Bukkit.getOnlinePlayers()) {
            this.cleanGhosts((Player)uUID);
        }
    }

    YamlConfiguration aeConfig() {
        return YamlConfiguration.loadConfiguration((File)new File(this.getDataFolder().getParentFile(), "AdvancedEnchantments/config.yml"));
    }

    /*
     * Enabled force condition propagation
     * Lifted jumps to return sites
     */
    boolean nearNpc(Player player) {
        YamlConfiguration yamlConfiguration = YamlConfiguration.loadConfiguration((File)new File(this.getDataFolder().getParentFile(), "LivingNPC/characters/" + this.getConfig().getString("npc-id", "enchantments") + "/character.yml"));
        World world = Bukkit.getWorld((String)yamlConfiguration.getString("world", "spawn"));
        if (world == null) return false;
        if (!world.equals((Object)player.getWorld())) return false;
        Location location = new Location(world, yamlConfiguration.getDouble("x"), yamlConfiguration.getDouble("y"), yamlConfiguration.getDouble("z"));
        if (!(player.getLocation().distanceSquared(location) <= 64.0)) return false;
        return true;
    }

    public boolean onCommand(CommandSender commandSender, Command command, String string, String[] stringArray) {
        if (command.getName().equals("bmsenchantaudit")) {
            if (!commandSender.hasPermission("bmsenchants.admin")) {
                return true;
            }
            if (stringArray.length > 0 && stringArray[0].equals("reload")) {
                this.reloadConfig();
                this.equipmentLabels.clear();
                commandSender.sendMessage("BMS Advanced Enhancement Plugin Checker configuration reloaded.");
            } else {
                this.audit(commandSender);
            }
            return true;
        }
        if (command.getName().equals("bmsenchantnpc")) {
            if (!(commandSender instanceof ConsoleCommandSender) || stringArray.length != 1) {
                return true;
            }
            Player player = Bukkit.getPlayerExact((String)stringArray[0]);
            if (player != null && this.nearNpc(player)) {
                this.open(player);
            }
            return true;
        }
        if (!(commandSender instanceof Player)) {
            commandSender.sendMessage("Use /engui in game.");
            return true;
        }
        Player player = (Player)commandSender;
        if (!player.hasPermission("bmsenchants.gui")) {
            player.sendMessage("\u00a7eUse the Enchantments NPC for free access. \u00a77Remote /engui access requires your rank's permission.");
            return true;
        }
        this.open(player);
        return true;
    }

    void open(Player player) {
        long l = System.currentTimeMillis();
        if (l - this.opened.getOrDefault(player.getUniqueId(), 0L) < 700L) {
            return;
        }
        this.opened.put(player.getUniqueId(), l);
        if (player.getItemOnCursor() != null && !player.getItemOnCursor().getType().isAir()) {
            player.sendMessage("\u00a7ePut the item on your cursor back in your inventory first.");
            return;
        }
        player.closeInventory();
        this.cleanGhosts(player);
        Session session = new Session(player.getUniqueId(), BMSAdvancedEnhancementPluginChecker.color(this.getConfig().getString("menu-title", "BMS Enchantments")));
        this.sessions.put(player.getUniqueId(), session);
        this.render(player, session);
        player.openInventory(session.inventory);
    }

    static String color(String string) {
        return ChatColor.translateAlternateColorCodes((char)'&', (String)Objects.toString(string, ""));
    }

    static String plain(String string) {
        return ChatColor.stripColor((String)BMSAdvancedEnhancementPluginChecker.color(string));
    }

    static ItemStack ghost(ItemStack itemStack) {
        ItemStack itemStack2 = itemStack.clone();
        ItemMeta itemMeta = itemStack2.getItemMeta();
        if (itemMeta != null) {
            itemMeta.getPersistentDataContainer().set(GHOST, PersistentDataType.BYTE, (Object)1);
            itemStack2.setItemMeta(itemMeta);
        }
        return itemStack2;
    }

    static boolean isGhost(ItemStack itemStack) {
        return itemStack != null && itemStack.hasItemMeta() && itemStack.getItemMeta().getPersistentDataContainer().has(GHOST, PersistentDataType.BYTE);
    }

    static ItemStack icon(Material material, String string, List<String> list) {
        ItemStack itemStack = new ItemStack(material);
        ItemMeta itemMeta = itemStack.getItemMeta();
        itemMeta.setDisplayName(BMSAdvancedEnhancementPluginChecker.color(string));
        itemMeta.setLore(list.stream().map(BMSAdvancedEnhancementPluginChecker::color).toList());
        itemStack.setItemMeta(itemMeta);
        return BMSAdvancedEnhancementPluginChecker.ghost(itemStack);
    }

    static ItemStack analysis(ItemStack itemStack) {
        ItemStack itemStack2 = itemStack.clone();
        ItemMeta itemMeta = itemStack2.getItemMeta();
        if (itemMeta != null && !itemMeta.hasLore()) {
            itemMeta.setLore(List.of("\u00a70"));
            itemStack2.setItemMeta(itemMeta);
        }
        return itemStack2;
    }

    static void wrap(List<String> list, String string, String string2) {
        for (String string3 : BMSAdvancedEnhancementPluginChecker.plain(string).split("\\n|\\|")) {
            StringBuilder stringBuilder = new StringBuilder();
            for (String string4 : string3.split("\\s+")) {
                if (stringBuilder.length() + string4.length() > 43 && stringBuilder.length() > 0) {
                    list.add(string2 + String.valueOf(stringBuilder));
                    stringBuilder.setLength(0);
                }
                if (stringBuilder.length() > 0) {
                    stringBuilder.append(' ');
                }
                stringBuilder.append(string4);
            }
            if (stringBuilder.length() <= 0) continue;
            list.add(string2 + String.valueOf(stringBuilder));
        }
    }

    void cleanGhosts(Player player) {
        for (int i = 0; i < player.getInventory().getSize(); ++i) {
            if (!BMSAdvancedEnhancementPluginChecker.isGhost(player.getInventory().getItem(i))) continue;
            player.getInventory().setItem(i, null);
        }
        if (BMSAdvancedEnhancementPluginChecker.isGhost(player.getItemOnCursor())) {
            player.setItemOnCursor(null);
        }
    }

    int permissionLimit(Player player) {
        if (player.isOp()) {
            return 0;
        }
        for (int i = 30; i > 0; --i) {
            if (!player.hasPermission("ae.limit." + i)) continue;
            return i;
        }
        return 0;
    }

    CheckRules.Capacity capacity(Player player, Session session, State state, YamlConfiguration yamlConfiguration) {
        ItemStack itemStack = BMSAdvancedEnhancementPluginChecker.analysis(session.snapshot);
        int n = NBTapi.getEnchantments((ItemStack)itemStack).size();
        int n2 = AEAPI.getEnchantmentsOnItem((ItemStack)itemStack).size();
        int n3 = n + state.custom().size() - n2;
        CheckRules.Capacity capacity = CheckRules.capacity(yamlConfiguration.getBoolean("slots.enabled", true), n, NBTapi.getFreeSlots((ItemStack)itemStack), this.permissionLimit(player));
        return new CheckRules.Capacity(capacity.limited(), n3, capacity.total(), capacity.limited() ? Math.max(0, capacity.total() - n3) : Integer.MAX_VALUE);
    }

    State state(Session session) {
        return this.state(session, null);
    }

    State state(Session session, String string) {
        if (session.snapshot == null) {
            return new State(new LinkedHashMap<String, Integer>(), new LinkedHashMap<Enchantment, Integer>());
        }
        LinkedHashMap<String, Integer> linkedHashMap = new LinkedHashMap<String, Integer>(AEAPI.getEnchantmentsOnItem((ItemStack)BMSAdvancedEnhancementPluginChecker.analysis(session.snapshot)));
        LinkedHashMap<Enchantment, Integer> linkedHashMap2 = new LinkedHashMap<Enchantment, Integer>(session.snapshot.getEnchantments());
        ItemMeta object2 = session.snapshot.getItemMeta();
        if (object2 instanceof EnchantmentStorageMeta) {
            EnchantmentStorageMeta enchantmentStorageMeta = (EnchantmentStorageMeta)object2;
            linkedHashMap2.putAll(enchantmentStorageMeta.getStoredEnchants());
        }
        for (Map.Entry entry : session.plan.entries().entrySet()) {
            String string2;
            if (((String)entry.getKey()).equals(string)) continue;
            if (((String)entry.getKey()).startsWith("c:")) {
                string2 = ((String)entry.getKey()).substring(2);
                AdvancedEnchantment advancedEnchantment = AEAPI.getEnchantmentInstance((String)string2);
                if (advancedEnchantment == null) continue;
                for (String string3 : advancedEnchantment.getRemovedEnchants()) {
                    linkedHashMap.remove(string3);
                }
                linkedHashMap.put(string2, (Integer)entry.getValue());
                continue;
            }
            string2 = (Enchantment)Registry.ENCHANTMENT.get(NamespacedKey.fromString((String)((String)entry.getKey()).substring(2)));
            if (string2 == null) continue;
            linkedHashMap2.put((Enchantment)string2, (Integer)entry.getValue());
        }
        return new State(linkedHashMap, linkedHashMap2);
    }

    String restriction(ItemStack itemStack, YamlConfiguration yamlConfiguration) {
        if (!yamlConfiguration.getBoolean("enchantLimitation.enabled", true)) {
            return null;
        }
        String string = BMSAdvancedEnhancementPluginChecker.color(yamlConfiguration.getString("enchantLimitation.lore", "&c&lUnmodifiable"));
        if (!string.isEmpty() && itemStack.hasItemMeta() && itemStack.getItemMeta().hasLore() && itemStack.getItemMeta().getLore().stream().anyMatch(string2 -> string2.contains(string))) {
            return "This item is marked Unmodifiable for custom enchants.";
        }
        String string3 = yamlConfiguration.getString("enchantLimitation.NBT-tag", "");
        return !string3.isBlank() && NBTapi.containsExternal((String)string3, (ItemStack)itemStack) ? "Custom enchanting is blocked by an item protection tag." : null;
    }

    List<Row> rows(Player player, Session session, YamlConfiguration yamlConfiguration) {
        boolean bl = session.mode == 2 && session.snapshot != null;
        State state = bl ? this.state(session) : new State(Map.of(), Map.of());
        HashMap hashMap = bl ? AEAPI.getEnchantmentsOnItem((ItemStack)BMSAdvancedEnhancementPluginChecker.analysis(session.snapshot)) : Map.of();
        CheckRules.Capacity capacity = bl ? this.capacity(player, session, state, yamlConfiguration) : null;
        ArrayList<Row> arrayList = new ArrayList<Row>();
        if (session.category == 0) {
            for (String string : AEAPI.getAllEnchantments()) {
                AdvancedEnchantment advancedEnchantment = AEAPI.getEnchantmentInstance((String)string);
                if (advancedEnchantment == null || !advancedEnchantment.isEnabled() || bl && !AEAPI.isApplicable((Material)session.snapshot.getType(), (String)string)) continue;
                String string2 = "c:" + string;
                int n = state.custom().getOrDefault(string, 0);
                int n2 = bl ? session.plan.level(string2) : 0;
                int n3 = hashMap.getOrDefault(string, 0);
                ArrayList<String> arrayList2 = new ArrayList<String>();
                ArrayList<String> arrayList3 = new ArrayList<String>();
                if (bl) {
                    boolean bl2;
                    Object object2;
                    String string3 = this.restriction(BMSAdvancedEnhancementPluginChecker.analysis(session.snapshot), yamlConfiguration);
                    if (string3 != null) {
                        arrayList2.add(string3);
                    }
                    if (n >= advancedEnchantment.getHighestLevel() && n2 == 0) {
                        arrayList2.add("Already at the maximum level.");
                    }
                    if (n3 > 0 && n < advancedEnchantment.getHighestLevel() && !yamlConfiguration.getBoolean("combining.upgrade", true)) {
                        arrayList2.add("Applying a higher custom book level is disabled.");
                    }
                    for (String string4 : state.custom().keySet()) {
                        if (string4.equals(string) || (object2 = AEAPI.getEnchantmentInstance((String)string4)) == null || !advancedEnchantment.isBlacklisted((AdvancedEnchantment)object2) && !object2.isBlacklisted(advancedEnchantment) && !object2.getRemovedEnchants().contains(string)) continue;
                        arrayList2.add("Conflicts with " + object2.getDisplayNoColor() + ".");
                    }
                    for (Enchantment enchantment : state.vanilla().keySet()) {
                        if (!advancedEnchantment.isBlacklisted(enchantment)) continue;
                        arrayList2.add("Conflicts with vanilla " + VanillaGuide.name(enchantment.getKey().getKey()) + ".");
                    }
                    State state2 = n2 > 0 ? this.state(session, string2) : state;
                    for (Object object2 : advancedEnchantment.getRequiredEnchants().entrySet()) {
                        Enchantment enchantment;
                        int n4 = state2.custom().getOrDefault(object2.getKey(), 0);
                        if (n4 == 0 && (enchantment = VanillaEnchants.displayNameToEnchant((String)((String)object2.getKey()), (boolean)false)) != null) {
                            n4 = state2.vanilla().getOrDefault(enchantment, 0);
                        }
                        if (!CheckRules.needsLevel(n4, (Integer)object2.getValue())) continue;
                        arrayList2.add("Requires " + (String)object2.getKey() + (String)((Integer)object2.getValue() > 0 ? " level " + String.valueOf(object2.getValue()) : "") + ".");
                    }
                    if (!CheckRules.hasSpace(capacity, n > 0, bl2 = advancedEnchantment.getRemovedEnchants().stream().anyMatch(state.custom()::containsKey))) {
                        arrayList2.add("No custom slots left in this preview.");
                    }
                    object2 = advancedEnchantment.getRemovedEnchants().iterator();
                    while (object2.hasNext()) {
                        String string5 = (String)object2.next();
                        if (!state.custom().containsKey(string5) && !hashMap.containsKey(string5)) continue;
                        arrayList3.add("Applying this replaces " + string5 + ".");
                    }
                }
                if (advancedEnchantment.getDisabledWorlds().contains(player.getWorld().getName()) || yamlConfiguration.getStringList("disable-enchants." + player.getWorld().getName()).contains(string)) {
                    arrayList3.add("Effect disabled in your current world.");
                }
                if (advancedEnchantment.isNewOnly()) {
                    arrayList3.add("Configured as new-only in AdvancedEnchantments.");
                }
                arrayList.add(new Row(string2, advancedEnchantment.getDisplayNoColor(), advancedEnchantment, null, n, n3, n2, advancedEnchantment.getHighestLevel(), arrayList2, arrayList3));
            }
        } else {
            for (Enchantment enchantment : Registry.ENCHANTMENT) {
                if (!enchantment.getKey().getNamespace().equals("minecraft") || bl && !enchantment.canEnchantItem(session.snapshot)) continue;
                String string = "v:" + String.valueOf(enchantment.getKey());
                int n = state.vanilla().getOrDefault(enchantment, 0);
                int n5 = bl ? session.snapshot.getEnchantmentLevel(enchantment) : 0;
                int n6 = bl ? session.plan.level(string) : 0;
                ArrayList<String> arrayList4 = new ArrayList<String>();
                ArrayList<String> arrayList5 = new ArrayList<String>();
                if (bl) {
                    if (n >= enchantment.getMaxLevel() && n6 == 0) {
                        arrayList4.add("Already at the maximum level.");
                    }
                    for (Enchantment enchantment2 : state.vanilla().keySet()) {
                        if (enchantment2 == enchantment || !enchantment.conflictsWith(enchantment2) && !enchantment2.conflictsWith(enchantment)) continue;
                        arrayList4.add("Conflicts with " + VanillaGuide.name(enchantment2.getKey().getKey()) + ".");
                    }
                    for (String string6 : state.custom().keySet()) {
                        AdvancedEnchantment advancedEnchantment = AEAPI.getEnchantmentInstance((String)string6);
                        if (advancedEnchantment == null || !advancedEnchantment.isBlacklisted(enchantment)) continue;
                        arrayList4.add("Conflicts with custom " + advancedEnchantment.getDisplayNoColor() + ".");
                    }
                }
                if (enchantment.isCursed()) {
                    arrayList5.add("Curse: consider the drawback before choosing it.");
                }
                if (enchantment.isTreasure()) {
                    arrayList5.add("Treasure enchantment; normal enchanting-table access may be restricted.");
                }
                arrayList.add(new Row(string, VanillaGuide.name(enchantment.getKey().getKey()), null, enchantment, n, n5, n6, enchantment.getMaxLevel(), arrayList4, arrayList5));
            }
        }
        arrayList.sort(Comparator.comparing(row -> !row.available()).thenComparing(Row::name, String.CASE_INSENSITIVE_ORDER));
        return arrayList;
    }

    List<String> equipment(Row row) {
        return this.equipmentLabels.computeIfAbsent(row.key(), string -> EquipmentGuide.describe(material -> row.isCustom() ? AEAPI.isApplicable((Material)material, (String)string.substring(2)) : row.vanilla().canEnchantItem(new ItemStack(material))));
    }

    void render(Player player, Session session) {
        Object object;
        Object object2;
        Object object3;
        Object object4;
        YamlConfiguration yamlConfiguration;
        Inventory inventory = session.inventory;
        inventory.clear();
        for (int i = 0; i < 54; ++i) {
            inventory.setItem(i, BMSAdvancedEnhancementPluginChecker.icon(Material.GRAY_STAINED_GLASS_PANE, " ", List.of()));
        }
        inventory.setItem(49, BMSAdvancedEnhancementPluginChecker.icon(Material.BARRIER, "&cClose", List.of("&7Your real item stays in your inventory.")));
        if (session.mode == 0) {
            inventory.setItem(20, BMSAdvancedEnhancementPluginChecker.icon(Material.ENCHANTED_BOOK, "&b&lEnchantments", List.of("&7Browse every enabled server enchantment.", "&7Separate custom and vanilla categories.", "&7See equipment, effects and maximum levels.")));
            inventory.setItem(24, BMSAdvancedEnhancementPluginChecker.icon(Material.ANVIL, "&d&lEnchantment Checker", List.of("&7Select an item to check compatibility.", "&7Add hypothetical books to a preview.", "&7See conflicts and remaining custom slots.", "&aYour real item and books are never used.")));
            return;
        }
        inventory.setItem(0, BMSAdvancedEnhancementPluginChecker.icon(Material.ARROW, "&bMain menu", List.of("&7Enchantments / Enchantment Checker")));
        inventory.setItem(1, BMSAdvancedEnhancementPluginChecker.icon(session.category == 0 ? Material.LIME_STAINED_GLASS_PANE : Material.ENCHANTED_BOOK, "&bCustom enchantments", List.of("&7AdvancedEnchantments installed on this server.")));
        inventory.setItem(2, BMSAdvancedEnhancementPluginChecker.icon(session.category == 1 ? Material.LIME_STAINED_GLASS_PANE : Material.BOOK, "&bVanilla enchantments", List.of("&7Normal Minecraft enchantments and books.")));
        String[] stringArray = new String[]{"All compatible", "Available", "On item / preview", "Blocked"};
        inventory.setItem(4, BMSAdvancedEnhancementPluginChecker.icon(Material.HOPPER, "&eFilter: " + stringArray[session.filter], List.of("&7Click to change the filter.")));
        inventory.setItem(8, BMSAdvancedEnhancementPluginChecker.icon(Material.BOOK, "&bHow the preview works", List.of("&7Click an inventory item to inspect a copy.", "&7With an item selected, click a real enchanted", "&7book below to simulate it without using it.", "&7Left-click a result: add / increase one level.", "&7Shift-left: preview its maximum level.", "&7Right-click a result: remove its simulation.", "&8No enchanting, costs or item transfer occurs.", "&8Anvil XP and book success rates are not simulated.")));
        if (session.mode == 2) {
            inventory.setItem(50, BMSAdvancedEnhancementPluginChecker.icon(Material.REDSTONE, "&eReset simulated enchants", List.of("&7Clear the plan; keep the item selected.")));
            if (session.snapshot == null) {
                inventory.setItem(10, BMSAdvancedEnhancementPluginChecker.icon(Material.LIGHT_BLUE_STAINED_GLASS_PANE, "&b&lItem preview slot", List.of("&7Click a sword, armour piece or tool below.", "&7Your real item remains in your inventory.")));
                inventory.setItem(13, BMSAdvancedEnhancementPluginChecker.icon(Material.SPYGLASS, "&bSelect an item", List.of("&7Compatible books will appear below.")));
                session.shown = List.of();
                return;
            }
            inventory.setItem(10, BMSAdvancedEnhancementPluginChecker.ghost(session.snapshot));
            yamlConfiguration = this.aeConfig();
            object4 = this.state(session);
            object3 = this.capacity(player, session, (State)object4, yamlConfiguration);
            ArrayList<String> arrayList = new ArrayList<String>(List.of("&7Custom enchants used in preview: &f" + ((CheckRules.Capacity)object3).used(), "&7Custom slot limit: &f" + String.valueOf(((CheckRules.Capacity)object3).limited() ? Integer.valueOf(((CheckRules.Capacity)object3).total()) : "Unlimited"), "&7Custom slots left: &f" + String.valueOf(((CheckRules.Capacity)object3).limited() ? Integer.valueOf(((CheckRules.Capacity)object3).free()) : "Unlimited"), "&7Vanilla enchants in preview: &f" + ((State)object4).vanilla().size(), "&7Planned additions / upgrades: &f" + session.plan.size(), " ", "&7Vanilla enchants have no shared slot limit.", "&7Conflicting enchants cannot be combined.", "&7Available options are alternatives; they", "&7may not all fit together in one build."));
            if (this.permissionLimit(player) > 0) {
                arrayList.add("&eRank limit: ae.limit." + this.permissionLimit(player));
            }
            inventory.setItem(12, BMSAdvancedEnhancementPluginChecker.icon(Material.COMPARATOR, "&b&lPreview summary", arrayList));
            ArrayList<String> arrayList2 = new ArrayList<String>(List.of("&dSIMULATION ONLY \u2014 cannot be taken.", "&7Only listed changes are being previewed.", " "));
            object2 = session.plan.entries().entrySet().iterator();
            while (object2.hasNext()) {
                object = (Map.Entry)object2.next();
                arrayList2.add("&f" + this.choiceName((String)object.getKey()) + " " + String.valueOf(object.getValue()));
            }
            if (session.plan.size() == 0) {
                arrayList2.add("&7No simulated changes yet.");
            }
            ArrayList<String> arrayList3 = (object = (object2 = session.snapshot.clone()).getItemMeta()).hasLore() ? new ArrayList<String>(object.getLore()) : new ArrayList();
            arrayList3.addAll(arrayList2.stream().map(BMSAdvancedEnhancementPluginChecker::color).toList());
            object.setLore(arrayList3);
            object2.setItemMeta((ItemMeta)object);
            inventory.setItem(14, BMSAdvancedEnhancementPluginChecker.ghost((ItemStack)object2));
            inventory.setItem(16, BMSAdvancedEnhancementPluginChecker.icon(Material.PAPER, "&dSelected preview changes", arrayList2));
        } else {
            inventory.setItem(13, BMSAdvancedEnhancementPluginChecker.icon(Material.ENCHANTING_TABLE, "&b&lEnchantment catalogue", List.of("&7Browse all enabled server enchantments.", "&7Hover over a book for equipment and effects.", "&7Use the Checker to test an item and plan.")));
        }
        yamlConfiguration = this.aeConfig();
        object4 = this.rows(player, session, yamlConfiguration);
        object3 = object4.stream().filter(row -> session.filter == 0 || session.filter == 1 && row.available() || session.filter == 2 && (row.current() > 0 || row.selected() > 0) || session.filter == 3 && !row.available()).toList();
        int n = Math.max(1, (object3.size() + 27 - 1) / 27);
        session.page = Math.min(session.page, n - 1);
        session.shown = new ArrayList<Row>(object3.subList(Math.min(session.page * 27, object3.size()), Math.min((session.page + 1) * 27, object3.size())));
        for (int i = 0; i < session.shown.size(); ++i) {
            object2 = session.shown.get(i);
            object = new ArrayList<CallSite>(List.of("&7Category: &f" + (String)(((Row)object2).isCustom() ? "Custom / " + BMSAdvancedEnhancementPluginChecker.plain(((Row)object2).custom().getGroup().getDisplayName()) : "Vanilla"), "&7Maximum level: &f" + ((Row)object2).max()));
            object.add((CallSite)((Object)"&bApplies to:"));
            BMSAdvancedEnhancementPluginChecker.wrap((List<String>)object, String.join((CharSequence)", ", this.equipment((Row)object2)), "&f");
            if (this.equipment((Row)object2).stream().anyMatch(string -> string.contains("some materials"))) {
                object.add("&8Use the Checker for your exact item material.");
            }
            if (session.mode == 2) {
                object.add("&7Originally on item: &f" + ((Row)object2).original());
                object.add("&7Level in preview: &f" + ((Row)object2).current());
                if (((Row)object2).selected() > 0) {
                    object.add("&dSelected simulation: level " + ((Row)object2).selected());
                }
            }
            object.add(" ");
            int n2 = ((Row)object2).selected() > 0 ? ((Row)object2).selected() : (((Row)object2).current() > 0 ? ((Row)object2).current() : ((Row)object2).max());
            BMSAdvancedEnhancementPluginChecker.wrap((List<String>)object, ((Row)object2).isCustom() ? ((Row)object2).custom().getLevelDescriptionOrFallback(n2) : VanillaGuide.description(((Row)object2).vanilla().getKey().getKey(), n2), "&7");
            object.add(" ");
            if (session.mode == 2) {
                if (((Row)object2).available()) {
                    object.add(((Row)object2).selected() > 0 ? "&dSelected in your preview" : "&aAvailable for this preview");
                }
                for (String string2 : ((Row)object2).blocked()) {
                    BMSAdvancedEnhancementPluginChecker.wrap((List<String>)object, string2, "&c");
                }
            }
            for (String string2 : ((Row)object2).notes()) {
                BMSAdvancedEnhancementPluginChecker.wrap((List<String>)object, string2, "&e");
            }
            if (session.mode == 2) {
                object.addAll(List.of(" ", "&bLeft: +1 level \u2022 Shift-left: max", "&bRight: undo this simulated change"));
            } else {
                object.add("&8Catalogue only. No books are given.");
            }
            String string3 = ((Row)object2).selected() > 0 ? "&d" : (((Row)object2).available() ? "&a" : "&c");
            inventory.setItem(18 + i, BMSAdvancedEnhancementPluginChecker.icon(((Row)object2).available() ? Material.ENCHANTED_BOOK : Material.BOOK, (String)string3 + ((Row)object2).name(), (List<String>)object));
        }
        if (object3.isEmpty()) {
            inventory.setItem(31, BMSAdvancedEnhancementPluginChecker.icon(Material.PAPER, "&eNo matching enchantments", List.of("&7Change category, filter, or selected item.")));
        }
        inventory.setItem(45, BMSAdvancedEnhancementPluginChecker.icon(Material.ARROW, "&bPrevious page", List.of("&7Page " + (session.page + 1) + " / " + n)));
        inventory.setItem(53, BMSAdvancedEnhancementPluginChecker.icon(Material.ARROW, "&bNext page", List.of("&7Page " + (session.page + 1) + " / " + n)));
    }

    String choiceName(String string) {
        if (string.startsWith("c:")) {
            AdvancedEnchantment advancedEnchantment = AEAPI.getEnchantmentInstance((String)string.substring(2));
            return advancedEnchantment == null ? string : advancedEnchantment.getDisplayNoColor();
        }
        return VanillaGuide.name(string.substring(string.indexOf(58, 2) + 1));
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    Row findRow(Player player, Session session, String string) {
        int n = session.category;
        session.category = string.startsWith("c:") ? 0 : 1;
        try {
            Row row2 = this.rows(player, session, this.aeConfig()).stream().filter(row -> row.key().equals(string)).findFirst().orElse(null);
            return row2;
        }
        finally {
            session.category = n;
        }
    }

    boolean choose(Player player, Session session, String string, int n, boolean bl) {
        Row row = this.findRow(player, session, string);
        if (row == null) {
            if (bl) {
                player.sendMessage("\u00a7cThat enchantment is not compatible with this item.");
            }
            return false;
        }
        if (!row.available()) {
            if (bl) {
                player.sendMessage("\u00a7c" + String.join((CharSequence)" ", row.blocked()));
            }
            return false;
        }
        if (n <= row.current() || n > row.max()) {
            if (bl) {
                player.sendMessage("\u00a7eThat level does not upgrade the preview, or exceeds the maximum.");
            }
            return false;
        }
        session.plan.choose(string, n);
        if (row.isCustom()) {
            for (String string2 : row.custom().getRemovedEnchants()) {
                session.plan.remove("c:" + string2);
            }
        }
        this.prune(player, session);
        if (bl) {
            player.sendMessage("\u00a7dPreview: " + row.name() + " " + n + ". \u00a77No item or book was used.");
        }
        return true;
    }

    void prune(Player player, Session session) {
        boolean bl;
        do {
            bl = false;
            for (String string : new ArrayList<String>(session.plan.entries().keySet())) {
                Row row = this.findRow(player, session, string);
                if (row != null && row.available()) continue;
                session.plan.remove(string);
                bl = true;
            }
        } while (bl);
    }

    boolean bookPreview(Player player, Session session, ItemStack itemStack) {
        EnchantmentStorageMeta enchantmentStorageMeta;
        if (session.snapshot == null) {
            return false;
        }
        boolean bl = false;
        boolean bl2 = false;
        Object object = itemStack.getItemMeta();
        if (object instanceof EnchantmentStorageMeta && !(enchantmentStorageMeta = (EnchantmentStorageMeta)object).getStoredEnchants().isEmpty()) {
            bl = true;
            for (Map.Entry entry : enchantmentStorageMeta.getStoredEnchants().entrySet()) {
                String string = "v:" + String.valueOf(((Enchantment)entry.getKey()).getKey());
                Row row = this.findRow(player, session, string);
                int n = (Integer)entry.getValue();
                if (row != null && row.current() == n) {
                    n = Math.min(row.max(), n + 1);
                }
                bl2 |= this.choose(player, session, string, n, true);
            }
        }
        if (AEAPI.isCustomEnchantBook((ItemStack)(enchantmentStorageMeta = BMSAdvancedEnhancementPluginChecker.analysis(itemStack)))) {
            bl = true;
            object = AEAPI.getBookEnchantment((ItemStack)enchantmentStorageMeta);
            int n = AEAPI.getBookEnchantmentLevel((ItemStack)enchantmentStorageMeta);
            if (object != null) {
                bl2 |= this.choose(player, session, "c:" + (String)object, n, true);
            }
        }
        if (bl) {
            if (!bl2) {
                player.sendMessage("\u00a7eThis book added no changes to the preview. See the blocked reasons.");
            }
            return true;
        }
        return false;
    }

    static boolean supportedClick(ClickType clickType) {
        return Set.of(ClickType.LEFT, ClickType.RIGHT, ClickType.SHIFT_LEFT, ClickType.SHIFT_RIGHT).contains(clickType);
    }

    @EventHandler(priority=EventPriority.LOWEST)
    public void click(InventoryClickEvent inventoryClickEvent) {
        InventoryHolder inventoryHolder = inventoryClickEvent.getView().getTopInventory().getHolder();
        if (!(inventoryHolder instanceof Session)) {
            return;
        }
        Session session = (Session)inventoryHolder;
        inventoryClickEvent.setCancelled(true);
        HumanEntity humanEntity = inventoryClickEvent.getWhoClicked();
        if (!(humanEntity instanceof Player && session.owner.equals((inventoryHolder = (Player)humanEntity).getUniqueId()) && this.sessions.get(inventoryHolder.getUniqueId()) == session && BMSAdvancedEnhancementPluginChecker.supportedClick(inventoryClickEvent.getClick()))) {
            return;
        }
        try {
            int n = inventoryClickEvent.getRawSlot();
            if (n >= 54 && inventoryClickEvent.getClickedInventory() == inventoryHolder.getInventory()) {
                if (session.mode != 2) {
                    return;
                }
                ItemStack itemStack = inventoryClickEvent.getCurrentItem();
                if (itemStack == null || itemStack.getType().isAir() || BMSAdvancedEnhancementPluginChecker.isGhost(itemStack)) {
                    return;
                }
                if (!this.bookPreview((Player)inventoryHolder, session, itemStack)) {
                    session.select(itemStack);
                    inventoryHolder.sendMessage("\u00a7bInspecting a protected copy. \u00a77Your real item stays in your inventory.");
                }
            } else {
                if (n == 49) {
                    Bukkit.getScheduler().runTask((Plugin)this, () -> BMSAdvancedEnhancementPluginChecker.lambda$click$0((Player)inventoryHolder));
                    return;
                }
                if (session.mode == 0) {
                    if (n == 20) {
                        session.mode = 1;
                    } else if (n == 24) {
                        session.mode = 2;
                    } else {
                        return;
                    }
                    session.page = 0;
                    session.filter = 0;
                } else if (n == 0) {
                    session.mode = 0;
                    session.page = 0;
                } else if (n == 1 || n == 2) {
                    session.category = n - 1;
                    session.page = 0;
                } else if (n == 4) {
                    session.filter = (session.filter + 1) % 4;
                    session.page = 0;
                } else if (n == 45) {
                    session.page = Math.max(0, session.page - 1);
                } else if (n == 53) {
                    ++session.page;
                } else if (n == 50 && session.mode == 2) {
                    session.plan.clear();
                    session.page = 0;
                } else if (n == 10 && session.mode == 2) {
                    session.snapshot = null;
                    session.plan.clear();
                    session.page = 0;
                } else if (n >= 18 && n < 45 && n - 18 < session.shown.size() && session.mode == 2 && session.snapshot != null) {
                    Row row = session.shown.get(n - 18);
                    if (inventoryClickEvent.isRightClick()) {
                        session.plan.remove(row.key());
                        this.prune((Player)inventoryHolder, session);
                    } else {
                        this.choose((Player)inventoryHolder, session, row.key(), inventoryClickEvent.isShiftClick() ? row.max() : row.current() + 1, true);
                    }
                } else {
                    return;
                }
            }
            this.render((Player)inventoryHolder, session);
        }
        catch (Exception exception) {
            this.getLogger().severe("Preview failed; originals remain untouched: " + String.valueOf(exception));
            Bukkit.getScheduler().runTask((Plugin)this, () -> BMSAdvancedEnhancementPluginChecker.lambda$click$1((Player)inventoryHolder));
        }
    }

    @EventHandler(priority=EventPriority.HIGHEST)
    public void lockClick(InventoryClickEvent inventoryClickEvent) {
        if (inventoryClickEvent.getView().getTopInventory().getHolder() instanceof Session) {
            inventoryClickEvent.setCancelled(true);
        }
    }

    @EventHandler(priority=EventPriority.LOWEST)
    public void dragEarly(InventoryDragEvent inventoryDragEvent) {
        if (inventoryDragEvent.getView().getTopInventory().getHolder() instanceof Session) {
            inventoryDragEvent.setCancelled(true);
        }
    }

    @EventHandler(priority=EventPriority.HIGHEST)
    public void dragLate(InventoryDragEvent inventoryDragEvent) {
        if (inventoryDragEvent.getView().getTopInventory().getHolder() instanceof Session) {
            inventoryDragEvent.setCancelled(true);
        }
    }

    @EventHandler(priority=EventPriority.HIGHEST)
    public void creative(InventoryCreativeEvent inventoryCreativeEvent) {
        if (inventoryCreativeEvent.getView().getTopInventory().getHolder() instanceof Session || BMSAdvancedEnhancementPluginChecker.isGhost(inventoryCreativeEvent.getCursor())) {
            inventoryCreativeEvent.setCancelled(true);
        }
    }

    @EventHandler(priority=EventPriority.HIGHEST)
    public void drop(PlayerDropItemEvent playerDropItemEvent) {
        if (BMSAdvancedEnhancementPluginChecker.isGhost(playerDropItemEvent.getItemDrop().getItemStack())) {
            playerDropItemEvent.setCancelled(true);
            playerDropItemEvent.getItemDrop().remove();
        }
    }

    @EventHandler
    public void close(InventoryCloseEvent inventoryCloseEvent) {
        InventoryHolder inventoryHolder = inventoryCloseEvent.getInventory().getHolder();
        if (inventoryHolder instanceof Session) {
            Session session = (Session)inventoryHolder;
            inventoryHolder = inventoryCloseEvent.getPlayer();
            if (inventoryHolder instanceof Player) {
                Player player = (Player)inventoryHolder;
                if (this.sessions.get(player.getUniqueId()) == session) {
                    this.sessions.remove(player.getUniqueId());
                }
                this.cleanGhosts(player);
            }
        }
    }

    @EventHandler
    public void quit(PlayerQuitEvent playerQuitEvent) {
        this.sessions.remove(playerQuitEvent.getPlayer().getUniqueId());
        this.opened.remove(playerQuitEvent.getPlayer().getUniqueId());
        this.cleanGhosts(playerQuitEvent.getPlayer());
    }

    @EventHandler
    public void join(PlayerJoinEvent playerJoinEvent) {
        this.cleanGhosts(playerJoinEvent.getPlayer());
    }

    @EventHandler(priority=EventPriority.HIGHEST)
    public void death(PlayerDeathEvent playerDeathEvent) {
        this.sessions.remove(playerDeathEvent.getEntity().getUniqueId());
        playerDeathEvent.getDrops().removeIf(BMSAdvancedEnhancementPluginChecker::isGhost);
    }

    Player syntheticPlayer() {
        World world = Bukkit.getWorld((String)this.getConfig().getString("audit-world", "spawn"));
        if (world == null) {
            world = (World)Bukkit.getWorlds().getFirst();
        }
        World world2 = world;
        ItemStack[] itemStackArray = new ItemStack[41];
        itemStackArray[0] = new ItemStack(Material.BOW);
        PlayerInventory playerInventory = (PlayerInventory)Proxy.newProxyInstance(PlayerInventory.class.getClassLoader(), new Class[]{PlayerInventory.class}, (object, method, objectArray) -> switch (method.getName()) {
            case "getSize" -> Integer.valueOf(41);
            case "getType" -> InventoryType.PLAYER;
            case "getItem" -> itemStackArray[(Integer)objectArray[0]];
            case "getContents" -> (ItemStack[])itemStackArray.clone();
            default -> throw new IllegalStateException("Audit attempted real inventory mutation: " + method.getName());
        });
        return (Player)Proxy.newProxyInstance(Player.class.getClassLoader(), new Class[]{Player.class}, (object, method, objectArray) -> switch (method.getName()) {
            case "getUniqueId" -> UUID.fromString("85fb4720-a48c-4ee4-9408-4d2203fafca9");
            case "getName" -> "SyntheticCheckerTest";
            case "getWorld" -> world2;
            case "getInventory" -> playerInventory;
            case "getItemOnCursor" -> new ItemStack(Material.AIR);
            case "hasPermission", "isOp" -> false;
            case "sendMessage" -> null;
            case "toString" -> "Synthetic checker player";
            default -> throw new IllegalStateException("Audit attempted player interaction: " + method.getName());
        });
    }

    InventoryView syntheticView(Player player, Session session) {
        return (InventoryView)Proxy.newProxyInstance(InventoryView.class.getClassLoader(), new Class[]{InventoryView.class}, (object, method, objectArray) -> switch (method.getName()) {
            case "getTopInventory" -> session.inventory;
            case "getBottomInventory" -> player.getInventory();
            case "getPlayer" -> player;
            case "getType" -> InventoryType.CHEST;
            case "convertSlot" -> Integer.valueOf((Integer)objectArray[0] < 54 ? (Integer)objectArray[0] : (Integer)objectArray[0] - 54);
            case "getInventory" -> {
                if ((Integer)objectArray[0] < 0) {
                    yield null;
                }
                if ((Integer)objectArray[0] < 54) {
                    yield session.inventory;
                }
                yield player.getInventory();
            }
            case "getCursor" -> new ItemStack(Material.AIR);
            case "getTitle", "getOriginalTitle" -> "Synthetic checker test";
            case "getItem" -> {
                if ((Integer)objectArray[0] < 54) {
                    yield session.inventory.getItem(((Integer)objectArray[0]).intValue());
                }
                yield player.getInventory().getItem((Integer)objectArray[0] - 54);
            }
            case "countSlots" -> Integer.valueOf(90);
            case "getSlotType" -> InventoryType.SlotType.CONTAINER;
            default -> throw new IllegalStateException("Audit attempted native inventory transfer: " + method.getName());
        });
    }

    static void require(boolean bl, String string) {
        if (!bl) {
            throw new IllegalStateException(string);
        }
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    void audit(CommandSender commandSender) {
        try {
            InventoryClickEvent inventoryClickEvent;
            ClickType clickType3;
            Object object;
            Object object2;
            Object[] objectArray2;
            Player player = this.syntheticPlayer();
            int n = 0;
            String[][] stringArrayArray = List.of(Material.BOW, Material.DIAMOND_SWORD, Material.DIAMOND_HELMET, Material.DIAMOND_PICKAXE, Material.CROSSBOW).iterator();
            while (stringArrayArray.hasNext()) {
                Material object52 = stringArrayArray.next();
                ItemStack itemStack = new ItemStack(object52);
                byte[] enchantmentStorageMeta = itemStack.serializeAsBytes();
                objectArray2 = new Session(player.getUniqueId());
                objectArray2.mode = 2;
                objectArray2.select(itemStack);
                for (int i = 0; i < 2; ++i) {
                    int string2 = 0;
                    while (string2 < 4) {
                        objectArray2.category = i;
                        objectArray2.filter = string2++;
                        this.render(player, (Session)objectArray2);
                        objectArray2.page = 1;
                        this.render(player, (Session)objectArray2);
                        n += 2;
                    }
                }
                BMSAdvancedEnhancementPluginChecker.require(Arrays.equals(enchantmentStorageMeta, itemStack.serializeAsBytes()) && Arrays.equals(enchantmentStorageMeta, objectArray2.snapshot.serializeAsBytes()), "Original or snapshot changed");
                for (ItemStack itemStack2 : objectArray2.inventory.getContents()) {
                    if (itemStack2 == null) continue;
                    BMSAdvancedEnhancementPluginChecker.require(BMSAdvancedEnhancementPluginChecker.isGhost(itemStack2), "Unmarked GUI item");
                }
            }
            for (Object[] objectArray2 : stringArrayArray = new String[][]{{"infinity", "mending", "BOW"}, {"mending", "infinity", "BOW"}, {"silk_touch", "fortune", "DIAMOND_PICKAXE"}, {"sharpness", "smite", "DIAMOND_SWORD"}, {"multishot", "piercing", "CROSSBOW"}, {"protection", "fire_protection", "DIAMOND_HELMET"}}) {
                object2 = new Session(player.getUniqueId());
                ((Session)object2).mode = 2;
                ((Session)object2).select(new ItemStack(Material.valueOf((String)objectArray2[2])));
                String string2 = "v:minecraft:" + objectArray2[0];
                String string3 = "v:minecraft:" + objectArray2[1];
                BMSAdvancedEnhancementPluginChecker.require(this.choose(player, (Session)object2, string2, 1, false), "First vanilla selection failed: " + string2);
                BMSAdvancedEnhancementPluginChecker.require(!this.findRow(player, (Session)object2, string3).available(), "Conflict not blocked: " + string3);
                ((Session)object2).plan.remove(string2);
                BMSAdvancedEnhancementPluginChecker.require(this.findRow(player, (Session)object2, string3).available(), "Conflict did not clear: " + string3);
            }
            Session session = new Session(player.getUniqueId());
            session.mode = 2;
            session.select(new ItemStack(Material.BOW));
            ItemStack itemStack = new ItemStack(Material.ENCHANTED_BOOK);
            EnchantmentStorageMeta enchantmentStorageMeta = (EnchantmentStorageMeta)itemStack.getItemMeta();
            enchantmentStorageMeta.addStoredEnchant((Enchantment)Registry.ENCHANTMENT.get(NamespacedKey.minecraft((String)"infinity")), 1, false);
            itemStack.setItemMeta((ItemMeta)enchantmentStorageMeta);
            objectArray2 = itemStack.serializeAsBytes();
            BMSAdvancedEnhancementPluginChecker.require(this.bookPreview(player, session, itemStack) && session.plan.level("v:minecraft:infinity") == 1, "Real-book preview failed");
            BMSAdvancedEnhancementPluginChecker.require(Arrays.equals((byte[])objectArray2, itemStack.serializeAsBytes()), "Real book was modified");
            BMSAdvancedEnhancementPluginChecker.require(!this.findRow(player, session, "v:minecraft:mending").available(), "Book preview did not update conflicts");
            object2 = new Session(player.getUniqueId());
            ((Session)object2).mode = 2;
            ((Session)object2).select(new ItemStack(Material.DIAMOND_SWORD));
            YamlConfiguration yamlConfiguration = this.aeConfig();
            CheckRules.Capacity capacity = this.capacity(player, (Session)object2, this.state((Session)object2), yamlConfiguration);
            Row row2 = this.rows(player, (Session)object2, yamlConfiguration).stream().filter(Row::available).findFirst().orElseThrow();
            BMSAdvancedEnhancementPluginChecker.require(this.choose(player, (Session)object2, row2.key(), 1, false), "Custom simulation failed");
            CheckRules.Capacity capacity2 = this.capacity(player, (Session)object2, this.state((Session)object2), yamlConfiguration);
            BMSAdvancedEnhancementPluginChecker.require(capacity2.used() == capacity.used() + 1 && capacity2.free() == capacity.free() - 1, "Preview slot count failed");
            ItemStack itemStack3 = AEAPI.applyOrb((ItemStack)BMSAdvancedEnhancementPluginChecker.analysis(new ItemStack(Material.DIAMOND_SWORD)), (int)13);
            ((Session)object2).select(itemStack3);
            BMSAdvancedEnhancementPluginChecker.require(this.capacity(player, (Session)object2, this.state((Session)object2), yamlConfiguration).total() == 13, "Orb limit failed");
            int n2 = 0;
            Session session2 = new Session(player.getUniqueId());
            session2.mode = 1;
            for (int i = 0; i < 2; ++i) {
                session2.category = i;
                for (Row row3 : this.rows(player, session2, this.aeConfig())) {
                    BMSAdvancedEnhancementPluginChecker.require(!this.equipment(row3).isEmpty(), "Missing equipment label: " + row3.key());
                    ++n2;
                }
                this.render(player, session2);
                for (Row row4 : session2.shown) {
                    object = session2.inventory.getItem(18 + session2.shown.indexOf(row4)).getItemMeta().getLore();
                    BMSAdvancedEnhancementPluginChecker.require(object.stream().anyMatch(string -> BMSAdvancedEnhancementPluginChecker.plain(string).equals("Applies to:")), "Equipment not rendered");
                }
            }
            for (Map.Entry<String, String> entry : Map.of("feather_falling", "Boots", "infinity", "Bow", "protection", "All armor pieces").entrySet()) {
                Row row5 = this.rows(player, session2, this.aeConfig()).stream().filter(row -> row.key().equals("v:minecraft:" + (String)object6.getKey())).findFirst().orElseThrow();
                BMSAdvancedEnhancementPluginChecker.require(this.equipment(row5).contains(entry.getValue()), "Wrong equipment for " + entry.getKey() + ": " + String.valueOf(this.equipment(row5)));
            }
            int n3 = 0;
            for (Enchantment enchantment : Registry.ENCHANTMENT) {
                if (!enchantment.getKey().getNamespace().equals("minecraft")) continue;
                BMSAdvancedEnhancementPluginChecker.require(VanillaGuide.DESCRIPTIONS.containsKey(enchantment.getKey().getKey()), "Missing vanilla description: " + String.valueOf(enchantment.getKey()));
                ++n3;
            }
            for (ClickType clickType2 : List.of(ClickType.NUMBER_KEY, ClickType.SWAP_OFFHAND, ClickType.MIDDLE, ClickType.DOUBLE_CLICK, ClickType.DROP, ClickType.CONTROL_DROP, ClickType.CREATIVE)) {
                BMSAdvancedEnhancementPluginChecker.require(!BMSAdvancedEnhancementPluginChecker.supportedClick(clickType2), "Unsafe click accepted: " + String.valueOf(clickType2));
            }
            Session session3 = new Session(player.getUniqueId());
            session3.mode = 2;
            session3.select(player.getInventory().getItem(0));
            InventoryView inventoryView = this.syntheticView(player, session3);
            object = player.getInventory().getItem(0).serializeAsBytes();
            this.sessions.put(player.getUniqueId(), session3);
            try {
                InventoryClickEvent inventoryClickEvent2;
                for (ClickType clickType3 : List.of(ClickType.NUMBER_KEY, ClickType.SWAP_OFFHAND, ClickType.MIDDLE, ClickType.DOUBLE_CLICK, ClickType.DROP, ClickType.CONTROL_DROP, ClickType.CREATIVE)) {
                    inventoryClickEvent2 = new InventoryClickEvent(inventoryView, InventoryType.SlotType.CONTAINER, 10, clickType3, InventoryAction.UNKNOWN, 0);
                    this.click(inventoryClickEvent2);
                    this.lockClick(inventoryClickEvent2);
                    BMSAdvancedEnhancementPluginChecker.require(inventoryClickEvent2.isCancelled(), "Unsafe event not cancelled");
                }
                inventoryClickEvent = new InventoryClickEvent(inventoryView, InventoryType.SlotType.CONTAINER, 54, ClickType.SHIFT_LEFT, InventoryAction.MOVE_TO_OTHER_INVENTORY);
                this.click(inventoryClickEvent);
                BMSAdvancedEnhancementPluginChecker.require(inventoryClickEvent.isCancelled(), "Shift-click escaped");
                clickType3 = new InventoryDragEvent(inventoryView, new ItemStack(Material.AIR), new ItemStack(Material.DIAMOND, 2), false, Map.of(10, new ItemStack(Material.DIAMOND)));
                this.dragEarly((InventoryDragEvent)clickType3);
                this.dragLate((InventoryDragEvent)clickType3);
                BMSAdvancedEnhancementPluginChecker.require(clickType3.isCancelled(), "Drag escaped");
                inventoryClickEvent2 = new InventoryCreativeEvent(inventoryView, InventoryType.SlotType.CONTAINER, 10, new ItemStack(Material.DIAMOND));
                this.creative((InventoryCreativeEvent)inventoryClickEvent2);
                BMSAdvancedEnhancementPluginChecker.require(inventoryClickEvent2.isCancelled(), "Creative copy escaped");
                this.close(new InventoryCloseEvent(inventoryView));
                this.close(new InventoryCloseEvent(inventoryView));
                BMSAdvancedEnhancementPluginChecker.require(Arrays.equals((byte[])object, player.getInventory().getItem(0).serializeAsBytes()), "Real item changed during event tests");
            }
            finally {
                this.sessions.remove(player.getUniqueId());
            }
            inventoryClickEvent = Bukkit.getPluginCommand((String)"engui");
            clickType3 = Bukkit.getPluginCommand((String)"enchantgui");
            BMSAdvancedEnhancementPluginChecker.require(inventoryClickEvent != null && clickType3 != null && inventoryClickEvent.getPlugin() == this && clickType3.getPlugin() == this, "Command ownership conflict");
            this.onCommand((CommandSender)player, (Command)inventoryClickEvent, "engui", new String[0]);
            this.onCommand((CommandSender)player, (Command)this.getCommand("bmsenchantnpc"), "bmsenchantnpc", new String[]{"SyntheticCheckerTest"});
            BMSAdvancedEnhancementPluginChecker.require(!this.sessions.containsKey(player.getUniqueId()), "Permission bypass opened a menu");
            commandSender.sendMessage("BMS PREVIEW AUDIT PASS: equipmentLabels=" + n2 + " equipmentExamples=true syntheticMenus=" + n + " vanillaDescriptions=" + n3 + " conflictPairs=6 customSlots=true orb13=true originalsUnchanged=true allGhostsMarked=true unsafeClickDragCreativeShiftAndDoubleCloseEventsBlocked=true unauthorizedRemoteAndNpcBlocked=true noRealPlayerItemsUsed=true");
        }
        catch (Throwable throwable) {
            this.getLogger().log(Level.SEVERE, "Preview audit failed", throwable);
            commandSender.sendMessage("BMS PREVIEW AUDIT FAILED: " + String.valueOf(throwable));
        }
    }

    private static /* synthetic */ void lambda$click$1(Player player) {
        player.closeInventory();
    }

    private static /* synthetic */ void lambda$click$0(Player player) {
        player.closeInventory();
    }

    static final class Session
    implements InventoryHolder {
        final UUID owner;
        final Inventory inventory;
        final PreviewPlan plan = new PreviewPlan();
        ItemStack snapshot;
        int mode;
        int category;
        int filter;
        int page;
        List<Row> shown = List.of();

        Session(UUID uUID) {
            this(uUID, "BMS Enchantments");
        }

        Session(UUID uUID, String string) {
            this.owner = uUID;
            this.inventory = Bukkit.createInventory((InventoryHolder)this, (int)54, (String)string);
        }

        public Inventory getInventory() {
            return this.inventory;
        }

        void select(ItemStack itemStack) {
            this.snapshot = itemStack.clone();
            this.snapshot.setAmount(1);
            this.plan.clear();
            this.page = 0;
        }
    }

    record State(Map<String, Integer> custom, Map<Enchantment, Integer> vanilla) {
    }

    record Row(String key, String name, AdvancedEnchantment custom, Enchantment vanilla, int current, int original, int selected, int max, List<String> blocked, List<String> notes) {
        boolean available() {
            return this.blocked.isEmpty();
        }

        boolean isCustom() {
            return this.custom != null;
        }
    }
}

