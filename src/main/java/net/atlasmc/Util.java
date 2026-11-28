package net.atlasmc;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.permissions.PermissionAttachmentInfo;

public class Util {

    public static int permNumber(Player p, String prefix, int def) {
        int best = def;
        for (PermissionAttachmentInfo info : p.getEffectivePermissions()) {
            if (!info.getValue()) continue;
            String perm = info.getPermission().toLowerCase();
            if (perm.startsWith(prefix.toLowerCase())) {
                String suffix = perm.substring(prefix.length());
                try {
                    int val = Integer.parseInt(suffix);
                    if (val > best) best = val;
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return best;
    }

    public static void setLoc(ConfigurationSection sec, String path, Location loc) {
        if (loc == null || loc.getWorld() == null) {
            sec.set(path, null);
            return;
        }
        sec.set(path + ".world", loc.getWorld().getName());
        sec.set(path + ".x", loc.getX());
        sec.set(path + ".y", loc.getY());
        sec.set(path + ".z", loc.getZ());
        sec.set(path + ".yaw", (double) loc.getYaw());
        sec.set(path + ".pitch", (double) loc.getPitch());
    }

    public static Location getLoc(ConfigurationSection sec, String path) {
        ConfigurationSection s = sec.getConfigurationSection(path);
        if (s == null) return null;
        String worldName = s.getString("world");
        if (worldName == null) return null;
        World w = Bukkit.getWorld(worldName);
        if (w == null) return null;
        double x = s.getDouble("x");
        double y = s.getDouble("y");
        double z = s.getDouble("z");
        float yaw = (float) s.getDouble("yaw");
        float pitch = (float) s.getDouble("pitch");
        return new Location(w, x, y, z, yaw, pitch);
    }

    public static boolean admin(Player p) {
        return p.isOp() || p.hasPermission("atlasmc.admin");
    }

    @SuppressWarnings("deprecation")
    public static OfflinePlayer findPlayer(String name) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) return online;
        OfflinePlayer off = Bukkit.getOfflinePlayer(name);
        if (off.hasPlayedBefore() || off.isOnline()) return off;
        return null;
    }
}
