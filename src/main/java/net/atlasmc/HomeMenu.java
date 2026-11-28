package net.atlasmc;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.command.Command;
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
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import static net.atlasmc.AtlasMC.color;

/**
 * /home yazınca ev menüsü açılır: evlerin listelenir, sol tık ışınlar, Shift+Sağ tık siler,
 * boş slota tıklayınca bulunduğun yere ev kurar. "/home <isim>" eskisi gibi doğrudan ışınlar.
 * Evlerin verisi ve kuralları TeleportManager'dadır; bu sınıf sadece menüdür.
 */
public class HomeMenu implements CommandExecutor, Listener {

    private static class Holder implements InventoryHolder {
        Inventory inv;
        final Map<Integer, String> homes = new HashMap<>();
        final Set<Integer> empty = new HashSet<>();
        @Override public Inventory getInventory() { return inv; }
    }

    private final AtlasMC plugin;
    private final TeleportManager tp;
    private CommandExecutor original;

    public HomeMenu(AtlasMC plugin, TeleportManager tp) {
        this.plugin = plugin;
        this.tp = tp;
    }

    /** Olayları kaydeder ve /home komutunu devralır (isimle kullanımı eski yönetime devreder). */
    public void hook() {
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        PluginCommand pc = plugin.getCommand("home");
        if (pc == null) {
            plugin.getLogger().warning("/home komutu bulunamadı, ev menüsü kapalı.");
            return;
        }
        original = pc.getExecutor();
        pc.setExecutor(this);
    }

    @Override
    public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        if (!(s instanceof Player) || a.length > 0) {
            return original != null && original.onCommand(s, c, label, a);
        }
        open((Player) s);
        return true;
    }

    // ---------- Veri ----------
    private Map<String, Location> readHomes(Player p) {
        File f = new File(plugin.getDataFolder(), "smp.yml");
        YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
        ConfigurationSection hs = y.getConfigurationSection("homes." + p.getUniqueId());
        Map<String, Location> out = new TreeMap<>();
        if (hs != null) for (String k : hs.getKeys(false)) out.put(k, Util.getLoc(hs, k));
        return out;
    }

    private int limitOf(Player p) {
        if (p.isOp()) return 999;
        return Util.permNumber(p, "atlasmc.homes.", plugin.getConfig().getInt("home.default-limit", 2));
    }

    private static String nextName(Map<String, Location> homes) {
        for (int i = 1; i < 1000; i++) if (!homes.containsKey("ev" + i)) return "ev" + i;
        return "ev";
    }

    // ---------- Menü ----------
    private ItemStack icon(Material m, String name, List<String> lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.setDisplayName(color(name));
        List<String> l = new ArrayList<>();
        for (String s : lore) l.add(color(s));
        meta.setLore(l);
        it.setItemMeta(meta);
        return it;
    }

    private void open(Player p) {
        Map<String, Location> homes = readHomes(p);
        int limit = limitOf(p);
        boolean unlimited = limit >= 999;
        int shown = unlimited ? homes.size() + 1 : Math.max(limit, homes.size());
        shown = Math.max(1, Math.min(45, shown));
        int rows = (shown + 8) / 9;
        int size = (rows + 1) * 9;

        Holder h = new Holder();
        h.inv = Bukkit.createInventory(h, size, color("&8Evlerim &7(" + homes.size() + "/" + (unlimited ? "∞" : limit) + ")"));

        int slot = 0;
        for (Map.Entry<String, Location> e : homes.entrySet()) {
            if (slot >= 45) break;
            Location l = e.getValue();
            List<String> lore = new ArrayList<>();
            Material m;
            if (l == null || l.getWorld() == null) {
                m = Material.BARRIER;
                lore.add("&cBu evin dünyası şu an yüklü değil.");
            } else {
                switch (l.getWorld().getEnvironment()) {
                    case NETHER: m = Material.NETHERRACK; break;
                    case THE_END: m = Material.END_STONE; break;
                    default: m = Material.RED_BED; break;
                }
                lore.add("&7Dünya: &f" + l.getWorld().getName());
                lore.add("&7X: &f" + l.getBlockX() + " &7Y: &f" + l.getBlockY() + " &7Z: &f" + l.getBlockZ());
                lore.add("");
                lore.add("&a▸ Sol tık: &fışınlan");
            }
            lore.add("&c▸ Shift + Sağ tık: &fevi sil");
            h.inv.setItem(slot, icon(m, "&a&l" + e.getKey(), lore));
            h.homes.put(slot, e.getKey());
            slot++;
        }
        while (slot < shown) {
            h.inv.setItem(slot, icon(Material.LIGHT_GRAY_BED, "&7Boş ev slotu",
                    List.of("&a▸ Tıkla: &fbulunduğun yere ev kur", "&8veya /sethome <isim>")));
            h.empty.add(slot);
            slot++;
        }

        ItemStack glass = icon(Material.GRAY_STAINED_GLASS_PANE, " ", new ArrayList<>());
        for (int i = rows * 9; i < size; i++) h.inv.setItem(i, glass);
        h.inv.setItem(size - 5, icon(Material.BOOK, "&b&lEvlerim",
                List.of("&7Ev sayın: &e" + homes.size() + "&7/&e" + (unlimited ? "∞" : String.valueOf(limit)),
                        "", "&7Sol tık: &fışınlan", "&7Boş slot: &fev kur", "&7Shift + Sağ tık: &fevi sil",
                        "", "&8Daha fazla ev için rütbeni yükselt.")));
        p.openInventory(h.inv);
    }

    private void later(Runnable r) {
        Bukkit.getScheduler().runTask(plugin, r);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != e.getInventory()) return;
        Holder h = (Holder) e.getInventory().getHolder();
        Player p = (Player) e.getWhoClicked();
        int s = e.getSlot();

        if (h.homes.containsKey(s)) {
            final String name = h.homes.get(s);
            if (e.getClick() == ClickType.SHIFT_RIGHT) {
                later(() -> {
                    p.performCommand("delhome " + name);
                    later(() -> open(p));
                });
            } else if (e.getClick().isLeftClick()) {
                later(() -> {
                    Location l = readHomes(p).get(name);
                    if (l == null || l.getWorld() == null) {
                        plugin.msg(p, "&cBu evin dünyası şu an yüklü değil.");
                        return;
                    }
                    p.closeInventory();
                    tp.tp(p, l, "Ev (" + name + ")");
                });
            }
        } else if (h.empty.contains(s)) {
            later(() -> {
                p.performCommand("sethome " + nextName(readHomes(p)));
                later(() -> open(p));
            });
        }
    }
}
