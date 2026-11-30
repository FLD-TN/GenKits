package com.dex.genkits;

import com.dex.gencore.GenCorePlugin;
import com.dex.gencore.api.GenMenuApi;
import com.dex.gencore.config.Cfg;
import com.dex.gencore.gui.Icons;
import com.dex.gencore.util.Sounds;
import com.dex.gencore.util.Text;
import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.UUID;

/**
 * GenKits: the Kits and Classes tabs of the main menu (kits.yml), the starter kit of a season's first join and the
 * respawn kit (config.yml). Used to be part of GenCore; its files are taken over on the first start.
 */
public final class GenKitsPlugin extends JavaPlugin {

    private volatile Cfg cfg;
    private volatile Cfg kits;
    private volatile Cfg gui;
    private volatile Cfg messages;

    @Override
    public void onEnable() {
        importFromGenCore();
        load();
        getServer().getPluginManager().registerEvents(new StarterKits(this), this);
        String group = cfg.str("menu.group", "loadout");
        GenMenuApi.registerTab(group, new KitTab(this, "kits", "kit"));
        GenMenuApi.registerTab(group, new KitTab(this, "classes", "class"));
        GenMenuApi.kitPreviews(id -> {
            Cfg k = kits.section("kits." + id);
            if (k == null) return null;
            // previewItems: also the 'show' entries of kits given by commands (Gói Bùa = 8 Hộp Bùa)
            return new GenMenuApi.KitPreview(k.str("name", id), Icons.material(k.str("icon", "CHEST"), Material.CHEST),
                    KitTab.previewItems(k));
        });
        var cmd = getCommand("genkits");
        if (cmd != null) {
            cmd.setExecutor((s, c, l, a) -> {
                if (!s.hasPermission("genkits.admin")) return true;
                if (a.length > 0 && a[0].equalsIgnoreCase("reload")) {
                    load();
                    say(s, "&#7CFC9A✔ Đã tải lại kits.yml, config.yml, gui.yml, messages.yml");
                } else if (a.length >= 3 && a[0].equalsIgnoreCase("give")) {
                    // Gói quà (Soul Shop): the kit's items once, without unlocking it or any cooldown
                    org.bukkit.entity.Player target = org.bukkit.Bukkit.getPlayerExact(a[1]);
                    Cfg k = kits.section("kits." + a[2].toLowerCase(java.util.Locale.ROOT));
                    if (target == null || k == null) {
                        say(s, "&#FF6B6B✘ Người chơi không online hoặc không có gói &f" + a[2]);
                        return true;
                    }
                    KitTab.giveOnce(target, a[2].toLowerCase(java.util.Locale.ROOT), k);
                    say(s, "&#7CFC9A✔ Đã phát đồ của gói &f" + a[2] + " &#7CFC9Acho &f" + target.getName());
                } else {
                    say(s, "&#FFD166/genkits reload &7| &e/genkits give <người> <gói> &7- phát đồ của gói 1 lần");
                }
                return true;
            });
        }
    }

    @Override
    public void onDisable() {
        try {
            GenMenuApi.unregisterTab("kits");
            GenMenuApi.unregisterTab("classes");
            GenMenuApi.kitPreviews(null);
        } catch (RuntimeException ignored) {
            // GenCore already gone
        }
    }

    private void load() {
        // owner 27/11/2026: no copper sword / pickaxe / armour in the starter kit (bought free in GenTutorial)
        Retire.run(this, "config.yml", List.of("starter-kit.items.helmet", "starter-kit.items.chestplate",
                "starter-kit.items.leggings", "starter-kit.items.boots", "starter-kit.items.sword", "starter-kit.items.pickaxe"));
        cfg = Cfg.load(this, "config.yml");
        Retire.run(this, "kits.yml", List.of("kits.boss", "kits.generatorplus", "kits.upgrader.show"));
        kits = Cfg.load(this, "kits.yml");
        gui = Cfg.load(this, "gui.yml");
        messages = Cfg.load(this, "messages.yml");
    }

    /**
     * First start next to a GenCore that still had the kits: its kits.yml, the starter / respawn kits of its
     * config.yml, the kit texts of its gui.yml and messages.yml become GenKits' files (only to fill what GenKits
     * does not have yet).
     */
    private void importFromGenCore() {
        File core = new File(getDataFolder().getParentFile(), "GenCore");
        if (!core.isDirectory()) return;
        if (!getDataFolder().exists() && !getDataFolder().mkdirs()) return;
        try {
            File oldKits = new File(core, "kits.yml");
            File kitsFile = new File(getDataFolder(), "kits.yml");
            if (oldKits.isFile() && !kitsFile.exists()) Files.copy(oldKits.toPath(), kitsFile.toPath());
        } catch (IOException ex) {
            getLogger().warning("Cannot copy GenCore/kits.yml: " + ex.getMessage());
        }
        copySections(new File(core, "config.yml"), "config.yml", List.of("starter-kit", "respawn-kit"));
        copySections(new File(core, "gui.yml"), "gui.yml", List.of("kits", "classes", "tabs.kits", "tabs.classes"));
        copySections(new File(core, "messages.yml"), "messages.yml",
                List.of("kit-not-owned", "kit-once", "kit-cooldown", "kit-no-room", "kit-taken"));
    }

    private void copySections(File from, String name, List<String> paths) {
        File to = new File(getDataFolder(), name);
        if (!from.isFile() || to.exists()) return;
        YamlConfiguration old = YamlConfiguration.loadConfiguration(from);
        boolean any = false;
        for (String p : paths) any |= old.contains(p);
        if (!any) return;
        saveResource(name, false);
        YamlConfiguration mine = YamlConfiguration.loadConfiguration(to);
        for (String p : paths) {
            if (!old.contains(p)) continue;
            Object v = old.get(p);
            // the owner's version replaces the jar's whole section
            mine.set(p, null);
            if (v instanceof ConfigurationSection s) {
                for (String k : s.getKeys(true)) if (!s.isConfigurationSection(k)) mine.set(p + "." + k, s.get(k));
            } else {
                mine.set(p, v);
            }
        }
        try {
            mine.save(to);
            getLogger().info("Took " + paths + " of GenCore/" + name);
        } catch (IOException ex) {
            getLogger().warning("Cannot write " + name + ": " + ex.getMessage());
        }
    }

    // ------------------------------------------------------------------ access

    public Cfg cfg() {
        return cfg;
    }

    public Cfg kits() {
        return kits;
    }

    public Cfg gui() {
        return gui;
    }

    public Sounds sounds() {
        return GenCorePlugin.instance().sounds();
    }

    /** When the player last took a kit (ms), 0 = never (wiped with the season). */
    public long lastTaken(UUID player, String kit) {
        String v = GenMenuApi.playerData(player, "kit:" + kit);
        try {
            return v == null ? 0 : Long.parseLong(v);
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    public void send(Player p, String key, Object... ph) {
        String m = messages.str(key, "");
        if (!m.isEmpty()) p.sendMessage(Text.color((java.util.Set.of("&8&l(&#E09A00&lG&#E6AA1C&le&#ECB938&ln&#F3C954&lP&#F9D870&lv&#FFE88C&lP&8&l)&8 ", "&8(&#E09A00&lG&#E6AA1C&le&#ECB938&ln&#F3C954&lP&#F9D870&lv&#FFE88C&lP&8)&8 ", "&8(&#E09A00&lG&#E6AA1C&le&#ECB938&ln&#F3C954&lP&#F9D870&lv&#FFE88C&lP&8)  ", "&8(&#E09A00G&#E6AA1Ce&#ECB938n&#F3C954P&#F9D870v&#FFE88CP&8) ", "&8(&#E09A00G&#E6AA1CE&#ECB938N&#F3C954P&#F9D870V&#FFE88CP&8) ").contains(messages.str("prefix", "")) ? "&8(&#E09A00&lG&#E6AA1C&le&#ECB938&ln&#F3C954&lP&#F9D870&lv&#FFE88C&lP&8) " : messages.str("prefix", "")) + Text.fill(m, ph)));
    }

    private static void say(CommandSender s, String m) {
        s.sendMessage(Text.color(m));
    }
}
