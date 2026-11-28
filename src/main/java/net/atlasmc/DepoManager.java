package net.atlasmc;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandMap;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static net.atlasmc.AtlasMC.color;

/**
 * /depo : Kişisel depo. Slot sayısı rütbeye göre:
 *   varsayılan 8, VIP 15, VIP+ 25, MVIP 40, MVIP+ / Kurucu / Yönetici tam (54).
 * Slot yetkisi: (1) LuckPerms izni "atlasmc.depo.<sayı>" / "atlasmc.depo.full",
 *               (2) config'teki depo.groups listesi (LuckPerms grup üyeliği), (3) operatörler tam.
 * Kilitli slotlar kırmızı camla gösterilir. Eşyalar oyuncu başına ayrı dosyada saklanır.
 */
public class DepoManager implements CommandExecutor, Listener {

    private static final int SIZE = 54;

    private static class Holder implements InventoryHolder {
        Inventory inv;
        UUID owner;
        int limit;
        @Override public Inventory getInventory() { return inv; }
    }

    private final AtlasMC plugin;
    private final File dir;
    private final NamespacedKey lockKey;
    private final Map<UUID, UUID> openBy = new HashMap<>();
    private final Set<UUID> saving = new HashSet<>();

    public DepoManager(AtlasMC plugin) {
        this.plugin = plugin;
        this.dir = new File(plugin.getDataFolder(), "depo");
        this.dir.mkdirs();
        this.lockKey = new NamespacedKey(plugin, "depo_lock");
    }

    /**
     * Olayları ve /depo komutunu kaydeder. plugin.yml'de "depo" komutu yoksa komutu kendisi oluşturur,
     * yani plugin.yml'e dokunmak gerekmez. Extras.enable() içinden bir kez çağrılır.
     */
    public void hook() {
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        try {
            PluginCommand existing = plugin.getCommand("depo");
            if (existing != null) {
                existing.setExecutor(this);
                return;
            }
            Constructor<PluginCommand> ctor = PluginCommand.class.getDeclaredConstructor(String.class, Plugin.class);
            ctor.setAccessible(true);
            PluginCommand cmd = ctor.newInstance("depo", plugin);
            cmd.setDescription("Kişisel depo (slot sayısı rütbeye göre)");
            cmd.setAliases(List.of("depom", "storage"));
            cmd.setExecutor(this);
            CommandMap map = (CommandMap) plugin.getServer().getClass().getMethod("getCommandMap").invoke(plugin.getServer());
            map.register(plugin.getName(), cmd);
        } catch (Throwable t) {
            plugin.getLogger().warning("/depo komutu kaydedilemedi: " + t);
        }
    }

    // ---------- Slot hesabı ----------
    private Map<String, Integer> groups() {
        Map<String, Integer> m = new LinkedHashMap<>();
        ConfigurationSection s = plugin.getConfig().getConfigurationSection("depo.groups");
        if (s != null) {
            for (String k : s.getKeys(false)) m.put(k, s.getInt(k));
        } else {
            m.put("vip", 15);
            m.put("vipplus", 25);
            m.put("mvip", 40);
            m.put("mvipplus", 54);
            m.put("kurucu", 54);
            m.put("yonetici", 54);
        }
        return m;
    }

    /** "vipplus" için "vip-plus", "vip_plus", "vip+" gibi yazılışları da dener. */
    private boolean inGroup(Player p, String key) {
        String[] variants = {key, key.replace("plus", "-plus"), key.replace("plus", "_plus"), key.replace("plus", "+")};
        for (String v : variants) if (p.hasPermission("group." + v.toLowerCase())) return true;
        return false;
    }

    private int limitFor(Player p) {
        if (p.isOp() || p.hasPermission("atlasmc.depo.full")) return SIZE;
        int best = plugin.getConfig().getInt("depo.default-slots", 8);
        best = Math.max(best, Util.permNumber(p, "atlasmc.depo.", best));
        for (Map.Entry<String, Integer> g : groups().entrySet())
            if (g.getValue() > best && inGroup(p, g.getKey())) best = g.getValue();
        return Math.max(1, Math.min(SIZE, best));
    }

    // ---------- Dosya ----------
    private File fileOf(UUID id) {
        return new File(dir, id + ".yml");
    }

    private ItemStack[] load(UUID id) {
        ItemStack[] arr = new ItemStack[SIZE];
        File f = fileOf(id);
        if (!f.exists()) return arr;
        List<?> raw = YamlConfiguration.loadConfiguration(f).getList("items");
        if (raw == null) return arr;
        for (int i = 0; i < Math.min(SIZE, raw.size()); i++)
            if (raw.get(i) instanceof ItemStack) arr[i] = (ItemStack) raw.get(i);
        return arr;
    }

    private void save(UUID id, Inventory inv) {
        List<ItemStack> list = new ArrayList<>();
        for (int i = 0; i < SIZE; i++) {
            ItemStack it = inv.getItem(i);
            list.add(it == null || it.getType().isAir() || isLock(it) ? null : it);
        }
        YamlConfiguration y = new YamlConfiguration();
        y.set("items", list);
        try {
            y.save(fileOf(id));
        } catch (IOException ex) {
            plugin.getLogger().severe("Depo kaydedilemedi (" + id + "): " + ex.getMessage());
        }
    }

    // ---------- Kilitli slotlar ----------
    private boolean isLock(ItemStack it) {
        return it != null && it.hasItemMeta()
                && it.getItemMeta().getPersistentDataContainer().has(lockKey, PersistentDataType.BYTE);
    }

    private ItemStack lockPane() {
        ItemStack it = new ItemStack(Material.RED_STAINED_GLASS_PANE);
        ItemMeta m = it.getItemMeta();
        m.setDisplayName(color("&c&lKİLİTLİ SLOT"));
        m.setLore(List.of(color("&7Daha fazla slot için rütbeni yükselt."),
                color("&8VIP, VIP+, MVIP ve MVIP+ rütbeleri depoyu büyütür.")));
        m.getPersistentDataContainer().set(lockKey, PersistentDataType.BYTE, (byte) 1);
        it.setItemMeta(m);
        return it;
    }

    private void applyLocks(Inventory inv, int limit) {
        for (int i = limit; i < SIZE; i++) {
            ItemStack it = inv.getItem(i);
            if (it == null || it.getType().isAir()) inv.setItem(i, lockPane());
        }
    }

    /** Slot sayısı düşmüşse kilitli bölgedeki eşyaları boş açık slotlara taşır. */
    private void relocate(Inventory inv, int limit) {
        for (int i = limit; i < SIZE; i++) {
            ItemStack it = inv.getItem(i);
            if (it == null || it.getType().isAir() || isLock(it)) continue;
            for (int j = 0; j < limit; j++) {
                ItemStack t = inv.getItem(j);
                if (t == null || t.getType().isAir()) {
                    inv.setItem(j, it);
                    inv.setItem(i, null);
                    break;
                }
            }
        }
    }

    // ---------- Komut ----------
    @Override
    public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        if (!(s instanceof Player)) {
            s.sendMessage("Sadece oyuncular kullanabilir.");
            return true;
        }
        Player p = (Player) s;
        if (a.length == 0) {
            open(p, p.getUniqueId(), p.getName(), limitFor(p));
            return true;
        }
        if (!Util.admin(p)) {
            plugin.msg(p, "&cBaşkasının deposunu açamazsın.");
            return true;
        }
        OfflinePlayer t = Util.findPlayer(a[0]);
        if (t == null) {
            plugin.msg(p, "&cOyuncu bulunamadı.");
            return true;
        }
        open(p, t.getUniqueId(), t.getName() == null ? a[0] : t.getName(), SIZE);
        return true;
    }

    private void open(Player viewer, UUID owner, String ownerName, int limit) {
        UUID other = openBy.get(owner);
        if (other != null && !other.equals(viewer.getUniqueId())) {
            Player v = Bukkit.getPlayer(other);
            if (v != null && v.getOpenInventory().getTopInventory().getHolder() instanceof Holder) {
                plugin.msg(viewer, "&cBu depo şu an başkası tarafından açık.");
                return;
            }
        }
        Holder h = new Holder();
        h.owner = owner;
        h.limit = limit;
        boolean self = viewer.getUniqueId().equals(owner);
        h.inv = Bukkit.createInventory(h, SIZE, color("&8Depo &7(" + limit + "/" + SIZE + ")" + (self ? "" : " &8- " + ownerName)));
        ItemStack[] items = load(owner);
        for (int i = 0; i < SIZE; i++) if (items[i] != null) h.inv.setItem(i, items[i]);
        relocate(h.inv, limit);
        applyLocks(h.inv, limit);
        openBy.put(owner, viewer.getUniqueId());
        viewer.openInventory(h.inv);
    }

    // ---------- Tıklamalar ----------
    private void scheduleSave(Holder h) {
        if (!saving.add(h.owner)) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            saving.remove(h.owner);
            applyLocks(h.inv, h.limit);
            save(h.owner, h.inv);
        }, 5L);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder)) return;
        Holder h = (Holder) e.getInventory().getHolder();
        if (e.getClickedInventory() == e.getInventory()) {
            int s = e.getSlot();
            if (s >= h.limit) {
                ItemStack cur = e.getCurrentItem();
                boolean real = cur != null && !cur.getType().isAir() && !isLock(cur);
                ItemStack cursor = e.getCursor();
                ClickType ct = e.getClick();
                boolean empty = cursor == null || cursor.getType().isAir();
                boolean pickup = real && empty && (ct == ClickType.LEFT || ct == ClickType.RIGHT
                        || ct == ClickType.SHIFT_LEFT || ct == ClickType.SHIFT_RIGHT);
                if (!pickup) {
                    e.setCancelled(true);
                    return;
                }
            }
        }
        scheduleSave(h);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder)) return;
        Holder h = (Holder) e.getInventory().getHolder();
        for (int slot : e.getRawSlots()) {
            if (slot >= h.limit && slot < SIZE) {
                e.setCancelled(true);
                return;
            }
        }
        scheduleSave(h);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder)) return;
        Holder h = (Holder) e.getInventory().getHolder();
        save(h.owner, h.inv);
        openBy.remove(h.owner);
    }

    public void closeAll() {
        for (Player p : Bukkit.getOnlinePlayers())
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof Holder) p.closeInventory();
    }
}
