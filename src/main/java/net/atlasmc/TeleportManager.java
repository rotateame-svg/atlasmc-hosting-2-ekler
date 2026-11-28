package net.atlasmc;

import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;

public class TeleportManager implements CommandExecutor {

    private final AtlasMC plugin;
    private final File file;

    public TeleportManager(AtlasMC plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "smp.yml");
    }

    public void hook() {
        register("home");
        register("sethome");
        register("delhome");
    }

    private void register(String name) {
        PluginCommand cmd = plugin.getCommand(name);
        if (cmd != null) {
            cmd.setExecutor(this);
        }
    }

    private YamlConfiguration loadYml() {
        if (!file.exists()) {
            try {
                plugin.getDataFolder().mkdirs();
                file.createNewFile();
            } catch (IOException e) {
                plugin.getLogger().severe("smp.yml olusturulamadi: " + e.getMessage());
            }
        }
        return YamlConfiguration.loadConfiguration(file);
    }

    private void saveYml(YamlConfiguration y) {
        try {
            y.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("smp.yml kaydedilemedi: " + e.getMessage());
        }
    }

    private int limitOf(Player p) {
        if (p.isOp()) return 999;
        return Util.permNumber(p, "atlasmc.homes.", plugin.getConfig().getInt("home.default-limit", 2));
    }

    public void tp(Player p, Location loc, String label) {
        if (loc == null || loc.getWorld() == null) {
            plugin.msg(p, "&cHedef konum veya dünya bulunamadı.");
            return;
        }
        p.teleport(loc);
        plugin.msg(p, "&a" + label + " &7noktasına ışınlandın.");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("Bu komutu sadece oyuncular kullanabilir.");
            return true;
        }
        Player p = (Player) sender;
        String cmd = command.getName().toLowerCase();

        if (cmd.equals("sethome")) {
            String name = (args.length > 0 ? args[0] : "ev1").toLowerCase();
            if (!name.matches("[a-zA-Z0-9_-]{1,24}")) {
                plugin.msg(p, "&cGeçersiz ev ismi! Sadece harf, rakam, - ve _ kullan.");
                return true;
            }
            YamlConfiguration y = loadYml();
            String base = "homes." + p.getUniqueId();
            ConfigurationSection sec = y.getConfigurationSection(base);
            int count = (sec != null) ? sec.getKeys(false).size() : 0;
            boolean exists = sec != null && sec.contains(name);
            int limit = limitOf(p);

            if (!exists && count >= limit) {
                plugin.msg(p, "&cMaksimum ev limitine (" + limit + ") ulaştın.");
                return true;
            }
            if (sec == null) sec = y.createSection(base);
            Util.setLoc(sec, name, p.getLocation());
            saveYml(y);
            plugin.msg(p, "&a" + name + " &7isimli evin kaydedildi.");
            return true;
        }

        if (cmd.equals("delhome")) {
            if (args.length == 0) {
                plugin.msg(p, "&cKullanım: /delhome <isim>");
                return true;
            }
            String name = args[0].toLowerCase();
            YamlConfiguration y = loadYml();
            String path = "homes." + p.getUniqueId() + "." + name;
            if (!y.contains(path)) {
                plugin.msg(p, "&cBu isimde bir evin yok.");
                return true;
            }
            y.set(path, null);
            saveYml(y);
            plugin.msg(p, "&c" + name + " &7isimli evin silindi.");
            return true;
        }

        if (cmd.equals("home")) {
            String name = (args.length > 0 ? args[0] : "ev1").toLowerCase();
            YamlConfiguration y = loadYml();
            ConfigurationSection sec = y.getConfigurationSection("homes." + p.getUniqueId());
            if (sec == null || !sec.contains(name)) {
                plugin.msg(p, "&c" + name + " &7isimli ev bulunamadı.");
                return true;
            }
            Location loc = Util.getLoc(sec, name);
            tp(p, loc, "Ev (" + name + ")");
            return true;
        }

        return false;
    }
}
