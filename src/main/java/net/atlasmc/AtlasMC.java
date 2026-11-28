package net.atlasmc;

import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;

public class AtlasMC extends JavaPlugin {

    private TeleportManager teleportManager;
    private HomeMenu homeMenu;
    private DepoManager depoManager;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        this.teleportManager = new TeleportManager(this);
        this.teleportManager.hook();

        this.homeMenu = new HomeMenu(this, teleportManager);
        this.homeMenu.hook();

        this.depoManager = new DepoManager(this);
        this.depoManager.hook();

        getLogger().info("AtlasMC aktif edildi.");
    }

    @Override
    public void onDisable() {
        if (depoManager != null) {
            depoManager.closeAll();
        }
        getLogger().info("AtlasMC devre disi birakildi.");
    }

    public static String color(String text) {
        if (text == null) return "";
        return ChatColor.translateAlternateColorCodes('&', text);
    }

    public void msg(CommandSender sender, String message) {
        String prefix = getConfig().getString("prefix", "&8[&bAtlasMC&8]&r ");
        sender.sendMessage(color(prefix + message));
    }

    public TeleportManager getTeleportManager() {
        return teleportManager;
    }

    public HomeMenu getHomeMenu() {
        return homeMenu;
    }

    public DepoManager getDepoManager() {
        return depoManager;
    }
}
