package com.dex.genkits;

import com.dex.gencore.GenCorePlugin;
import com.dex.gencore.api.GenMenuApi;
import com.dex.gencore.feature.ItemSpec;
import com.dex.gencore.config.Cfg;
import com.dex.gencore.config.Types;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.ArrayList;
import java.util.List;

/**
 * Pika kits given automatically: the starter kit on the first join of a season (copper gear, a bow, food, a coal
 * generator) and the respawn kit after every death (leather armor, a stone sword, food). {@code starter-kit} /
 * {@code respawn-kit} of config.yml (GenKits).
 */
public final class StarterKits implements Listener {

    /** Season data: the starter kit was given (wiped with the season). */
    public static final String GIVEN = "starter-kit";

    private final GenKitsPlugin plugin;

    public StarterKits(GenKitsPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        if (!plugin.cfg().bool("starter-kit.enabled", true)) return;
        // GenBots' bots: no starter kit (GenItems dresses them)
        if (p.hasMetadata("genbots-bot")) return;
        if (given(p)) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline() || given(p)) return;
            GenMenuApi.playerData(p.getUniqueId(), GIVEN, System.currentTimeMillis());
            // silent: no chat line for the starter kit (owner, 14/11)
            give(p, "starter-kit");
        }, 20L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent event) {
        Player p = event.getPlayer();
        if (!plugin.cfg().bool("respawn-kit.enabled", true)) return;
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (p.isOnline() && !p.isDead()) give(p, "respawn-kit");
        });
    }

    /** Armor into empty armor slots, the rest into the inventory (dropped when full). */
    private void give(Player p, String path) {
        Cfg items = plugin.cfg().section(path + ".items");
        if (items == null) return;
        PlayerInventory inv = p.getInventory();
        List<ItemStack> rest = new ArrayList<>();
        for (String k : items.keys()) {
            ItemStack it = make(items.section(k));
            if (it == null) continue;
            it = com.dex.gencore.api.GenMenuApi.gear(it, path, p.getUniqueId());
            EquipmentSlot slot = it.getType().getEquipmentSlot();
            if (slot.isArmor() && isEmpty(inv.getItem(slot))) inv.setItem(slot, it);
            else rest.add(it);
        }
        for (ItemStack it : rest) {
            inv.addItem(it).values().forEach(left -> p.getWorld().dropItemNaturally(p.getLocation(), left));
        }
    }

    private static boolean isEmpty(ItemStack it) {
        return it == null || it.getType().isAir();
    }

    private ItemStack make(Cfg c) {
        if (c == null) return null;
        ItemStack item;
        // a GenItems template: gi: '<TYPE>:<id>' (an entry the server wrote by hand with material / genpvp-* wins)
        if (c.has("gi") && !c.fileHas("material") && !c.fileHas("genpvp-pickaxe") && !c.fileHas("genpvp-generator")) {
            String[] t = c.str("gi", "").split(":", 2);
            return t.length < 2 ? null : GenMenuApi.gearTemplate(t[0], t[1]);
        }
        if (c.has("genpvp-pickaxe")) {
            Types.Pickaxe pick = core().types().pickaxe(c.str("genpvp-pickaxe", ""));
            if (pick == null) return null;
            item = core().items().pickaxe(pick);
        } else if (c.has("genpvp-generator")) {
            Types.Generator gen = core().types().generator(c.str("genpvp-generator", ""));
            if (gen == null) return null;
            return core().items().generator(gen, gen.durability());
        } else {
            return ItemSpec.make(c);
        }
        Cfg en = c.section("enchants");
        if (en != null) {
            for (String k : en.keys()) {
                var e = com.dex.gencore.feature.ItemSpec.enchantment(k);
                if (e != null) item.addUnsafeEnchantment(e, en.integer(k, 1));
            }
            core().itemStyle().restyle(item);
        }
        return item;
    }

    private static boolean given(org.bukkit.entity.Player p) {
        String v = GenMenuApi.playerData(p.getUniqueId(), GIVEN);
        return v != null && !v.isEmpty() && !v.equals("0");
    }

    private static GenCorePlugin core() {
        return GenCorePlugin.instance();
    }
}
