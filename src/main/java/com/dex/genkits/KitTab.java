package com.dex.genkits;

import com.dex.gencore.GenCorePlugin;
import com.dex.gencore.api.GenMenuApi;
import com.dex.gencore.menu.MenuFrame;
import com.dex.gencore.menu.MenuTab;
import com.dex.gencore.config.Cfg;
import com.dex.gencore.gui.Icons;
import com.dex.gencore.season.WeekClock;
import com.dex.gencore.feature.ItemSpec;
import com.dex.gencore.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * {@code kits} / {@code classes} ({@code kits.yml}): the kits of one category ({@code category: kit|class}; a kit
 * with a {@code gencore.class.*} permission is a class). A kit needs its permission (rank kits, classes bought in
 * the Xu shop), has a cooldown or can be taken once per season. {@code slot} = a slot of the 54-slot menu (Pika
 * Kit Menu: daily rank kits 11-17, once kits 20-26), kits without one fill the free content slots. Left click takes
 * it, right click previews it in place.
 */
public final class KitTab implements MenuTab {

    private final GenKitsPlugin plugin;
    private final String id;
    private final String category;
    private final Map<UUID, String> preview = new HashMap<>();

    public KitTab(GenKitsPlugin plugin, String id, String category) {
        this.plugin = plugin;
        this.id = id;
        this.category = category;
    }

    private Cfg kits() {
        return plugin.kits();
    }

    private Cfg gui() {
        return plugin.gui();
    }

    @Override
    public String id() {
        return id;
    }

    @Override
    public ItemStack icon(Player viewer) {
        return Icons.of(gui(), "tabs." + id, category.equals("class") ? Material.CHEST_MINECART : Material.DIAMOND_SWORD);
    }

    @Override
    public String title(Player viewer) {
        return gui().str("tabs." + id + ".title", category.equals("class") ? "Classes" : "Kit Menu");
    }

    @Override
    public void left(Player viewer) {
        preview.remove(viewer.getUniqueId());
    }

    private String categoryOf(Cfg k) {
        String c = k.str("category", "");
        if (!c.isBlank()) return c.toLowerCase(Locale.ROOT);
        return k.str("permission", "").startsWith("gencore.class.") ? "class" : "kit";
    }

    private List<String> ids() {
        List<String> out = new ArrayList<>();
        for (String k : kits().keys("kits")) {
            Cfg c = kits().section("kits." + k);
            if (c != null && categoryOf(c).equals(category)) out.add(k);
        }
        return out;
    }

    /** Kits without a fixed {@code slot}: they fill the content area, page after page. */
    private List<String> flowing() {
        List<String> out = new ArrayList<>();
        for (String k : ids()) {
            Cfg c = kits().section("kits." + k);
            if (c != null && !c.has("slot")) out.add(k);
        }
        return out;
    }

    @Override
    public int pages(Player viewer) {
        int per = Math.max(1, cells().length);
        return Math.max(1, (flowing().size() + per - 1) / per);
    }

    @Override
    public void render(Player viewer, int page, Pane pane) {
        String shown = preview.get(viewer.getUniqueId());
        if (shown != null && kits().section("kits." + shown) != null) {
            renderPreview(viewer, shown, pane);
            return;
        }
        preview.remove(viewer.getUniqueId());
        java.util.Set<Integer> taken = new java.util.HashSet<>();
        if (page == 0) {
            for (String kid : ids()) {
                Cfg k = kits().section("kits." + kid);
                if (k == null || !k.has("slot")) continue;
                int slot = k.integer("slot", -1);
                taken.add(slot);
                pane.slot(slot, item(viewer, kid, k), click -> click(viewer, kid, k, click, pane));
            }
        }
        List<String> flow = flowing();
        int[] cells = cells();
        int index = page * cells.length;
        for (int i = 0; i < cells.length && index < flow.size(); i++) {
            // a kit with its own slot already there (slot = number of the default frame)
            int c = cells[i];
            if (taken.contains((c / 7) * 9 + 2 + c % 7)) continue;
            String kid = flow.get(index++);
            Cfg k = kits().section("kits." + kid);
            if (k == null) continue;
            pane.content(c, item(viewer, kid, k), click -> click(viewer, kid, k, click, pane));
        }
        if (ids().isEmpty()) pane.content(com.dex.gencore.gui.Layout.tab(gui(), "kits").middle('O'),
                Icons.of(gui(), "kits.empty", Material.BARRIER), null);
    }

    private void click(Player viewer, String kid, Cfg k, ClickType click, Pane pane) {
        if (click == ClickType.RIGHT) {
            preview.put(viewer.getUniqueId(), kid);
            pane.redraw();
        } else if (click == ClickType.LEFT) {
            take(viewer, kid, k);
            pane.redraw();
        }
    }

    private ItemStack item(Player viewer, String kid, Cfg k) {
        boolean owned = owns(viewer, k);
        long wait = waitMs(viewer, kid, k);
        if (category.equals("class")) return classItem(viewer, kid, k, owned, wait);
        List<String> lore = new ArrayList<>(k.list("lore"));
        lore.add("");
        if (!owned) lore.add(gui().str("kits.not-owned", "&#FF5555▸ Bạn chưa được nhận kit này"));
        else if (wait < 0) lore.add(gui().str("kits.taken-once", "&#FF5555▸ Mùa này bạn đã nhận kit này"));
        else if (wait > 0) lore.add(Text.fill(gui().str("kits.wait", "&#FF5555▸ Nhận lại sau %time%"),
                "time", WeekClock.duration(wait)));
        else lore.add(gui().str("kits.ready", "&8[&#7CFC9AChuột trái để nhận&8]"));
        lore.add(gui().str("kits.click-preview", "&8[&#7FDBFFChuột phải để xem trước&8]"));
        Material m = Icons.material(k.str("icon", "CHEST"), Material.CHEST);
        return Icons.texture(Icons.of(m, k.str("name", kid), lore), k.str("texture", ""));
    }

    /** Pika class: locked = "You do not have permission!" + where to buy it; owned = its description + status. */
    private ItemStack classItem(Player viewer, String kid, Cfg k, boolean owned, long wait) {
        List<String> lore = new ArrayList<>();
        if (!owned) {
            lore.addAll(gui().list("classes.locked-lore"));
        } else {
            lore.addAll(k.list("lore"));
            lore.add("");
            if (wait < 0) lore.add(gui().str("classes.taken-once", "&#FF6B6B✘ Mùa này bạn đã nhận Class này"));
            else if (wait > 0) lore.add(Text.fill(gui().str("classes.wait", "&#FF6B6B✘ Nhận lại sau %time%"),
                    "time", WeekClock.duration(wait)));
            else lore.add(gui().str("classes.ready", "&#7CFC9A✔ Có thể nhận Class này"));
            lore.add("");
        }
        lore.addAll(gui().list("classes.click-lines"));
        // claimable now = lime dye; locked / on cooldown / taken = gray dye (gui.yml classes.icon-ready / icon-locked)
        boolean ready = owned && wait == 0;
        Material m = ready ? Icons.material(gui().str("classes.icon-ready", "LIME_DYE"), Material.LIME_DYE)
                : Icons.material(gui().str("classes.icon-locked", "GRAY_DYE"), Material.GRAY_DYE);
        return Icons.of(m, k.str("name", kid), lore);
    }

    /** kits.layout: O = kits without their own slot. kits.preview.layout: O = items of the previewed kit. */
    private int[] cells() {
        return com.dex.gencore.gui.Layout.tab(gui(), "kits").all('O');
    }

    private void renderPreview(Player viewer, String kid, Pane pane) {
        Cfg k = kits().section("kits." + kid);
        List<ItemStack> items = previewItems(k);
        int[] shown = com.dex.gencore.gui.Layout.tab(gui(), "kits.preview").all('O');
        for (int i = 0; i < items.size() && i < shown.length; i++) pane.content(shown[i], items.get(i), null);
        int cd = k.integer("cooldown", 0);
        String cooldown = cd < 0 ? gui().str("kits.preview.once", "1 lần mỗi mùa") : WeekClock.duration(cd * 1000L);
        pane.slot(49, Icons.of(gui(), "kits.preview.info", Material.BOOK, "name", Text.plain(k.str("name", kid)),
                "cooldown", cooldown), null);
        pane.slot(50, Icons.of(gui(), "kits.preview.back", Material.BARRIER,
                "menu", gui().str("tabs." + id + ".title", category.equals("class") ? "Classes" : "Kit Menu")), click -> {
            preview.remove(viewer.getUniqueId());
            pane.redraw();
        });
    }

    @Override
    public String overrideTitle(Player viewer) {
        String kid = preview.get(viewer.getUniqueId());
        Cfg k = kid == null ? null : kits().section("kits." + kid);
        if (k == null) return null;
        return Text.fill(gui().str("kits.preview.title", "Xem trước %name%"), "name", Text.plain(k.str("name", kid)));
    }

    private boolean owns(Player p, Cfg k) {
        String perm = k.str("permission", "");
        return perm.isBlank() || p.hasPermission(perm);
    }

    /** 0 = ready, {@code > 0} = ms to wait, {@code -1} = taken this season (one-time kit). */
    private long waitMs(Player p, String kid, Cfg k) {
        long last = plugin.lastTaken(p.getUniqueId(), kid);
        if (last <= 0) return 0;
        int cd = k.integer("cooldown", 0);
        if (cd < 0) return -1;
        return Math.max(0, last + cd * 1000L - System.currentTimeMillis());
    }

    private void take(Player p, String kid, Cfg k) {
        if (!owns(p, k)) {
            plugin.send(p, "kit-not-owned");
            plugin.sounds().error(p);
            return;
        }
        long wait = waitMs(p, kid, k);
        if (wait < 0) {
            plugin.send(p, "kit-once");
            plugin.sounds().error(p);
            return;
        }
        if (wait > 0) {
            plugin.send(p, "kit-cooldown", "time", WeekClock.duration(wait));
            plugin.sounds().error(p);
            return;
        }
        List<ItemStack> items = items(k);
        int free = 0;
        for (ItemStack s : p.getInventory().getStorageContents()) if (s == null || s.getType().isAir()) free++;
        if (free < items.size()) {
            plugin.send(p, "kit-no-room", "slots", items.size());
            plugin.sounds().error(p);
            return;
        }
        // mark first: a second click in the same tick cannot take it twice
        GenMenuApi.playerData(p.getUniqueId(), "kit:" + kid, System.currentTimeMillis());
        // gear goes through GenItems: one look, origin tag "kit:<id>"
        for (ItemStack it : items) p.getInventory().addItem(GenMenuApi.gear(it, "kit:" + kid, p.getUniqueId()));
        for (String c : k.list("commands")) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), Text.fill(c, "player", p.getName()));
        }
        plugin.send(p, "kit-taken", "kit", k.str("name", kid));
        plugin.sounds().success(p);
    }

    /** Gói quà: the kit's items and commands once (full inventory: the rest drops at the feet). */
    static void giveOnce(Player p, String kid, Cfg k) {
        for (ItemStack it : items(k)) {
            for (ItemStack left : p.getInventory().addItem(GenMenuApi.gear(it, "kit:" + kid, p.getUniqueId())).values()) {
                p.getWorld().dropItemNaturally(p.getLocation(), left);
            }
        }
        for (String c : k.list("commands")) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), Text.fill(c, "player", p.getName()));
        }
    }

    /** One line of a kit: what the preview shows and the stacks given. */
    private record Entry(ItemStack shown, List<ItemStack> given) {
    }

    /** Items given by a kit (stacks of at most their max size). */
    public static List<ItemStack> items(Cfg k) {
        List<ItemStack> out = new ArrayList<>();
        for (Entry e : entries(k)) out.addAll(e.given());
        return out;
    }

    /** Items shown in the preview: one per line (amount on the icon), then the display-only {@code show} entries. */
    static List<ItemStack> previewItems(Cfg k) {
        List<ItemStack> out = new ArrayList<>();
        for (Entry e : entries(k)) out.add(e.shown());
        if (k != null) {
            for (String id : k.keys("show")) {
                Cfg s = k.section("show." + id);
                if (s == null) continue;
                ItemStack it = Icons.of(Icons.material(s.str("material", "PAPER"), Material.PAPER), s.str("name", id),
                        s.list("lore"));
                count(it, s.integer("amount", 1));
                out.add(it);
            }
        }
        return out;
    }

    private static List<ItemStack> split(ItemStack one, int amount) {
        List<ItemStack> out = new ArrayList<>();
        int max = Math.max(1, one.getMaxStackSize());
        for (int left = Math.max(1, amount); left > 0; left -= max) {
            ItemStack c = one.clone();
            c.setAmount(Math.min(max, left));
            out.add(c);
        }
        return out;
    }

    /**
     * Amount on a preview icon; items that do not stack (Hộp Bùa, shulker boxes) get a bigger stack size so the
     * icon shows x8 and not 1 (owner 27/11/2026).
     */
    private static void count(ItemStack it, int amount) {
        int n = Math.max(1, Math.min(64, amount));
        if (n > it.getMaxStackSize()) {
            ItemMeta meta = it.getItemMeta();
            if (meta != null) {
                meta.setMaxStackSize(n);
                it.setItemMeta(meta);
            }
        }
        it.setAmount(n);
    }

    /** Preview icon: amount on the item; "(xN)" after the name when told so (Pika: blocks, bombs). */
    private static ItemStack shown(ItemStack one, int amount, boolean suffix) {
        ItemStack c = one.clone();
        count(c, amount);
        if (suffix && amount > 1) {
            ItemMeta meta = c.getItemMeta();
            if (meta != null && meta.hasDisplayName()) {
                meta.displayName(meta.displayName().append(Text.color(" &7(x" + amount + ")")));
                c.setItemMeta(meta);
            }
        }
        return c;
    }

    /**
     * Golden apples are no kit item any more (owner 25/11/2026): an old kits.yml line 'GOLDEN_APPLE n' /
     * 'ENCHANTED_GOLDEN_APPLE n' becomes the spear of the kit's sword ('gi:SWORD:diamond_sword_s3' ->
     * 'gi:SPEAR:diamond_spear_s3'), or goes when the kit has no sword or already a spear.
     */
    static List<String> lines(List<String> raw) {
        List<String> out = new ArrayList<>();
        String sword = null;
        boolean spear = false;
        for (String line : raw) {
            String first = line.trim().split("\\s+")[0];
            if (first.startsWith("gi:SWORD:")) sword = first;
            if (first.startsWith("gi:SPEAR:")) spear = true;
        }
        boolean added = false;
        for (String line : raw) {
            String first = line.trim().split("\\s+")[0].toUpperCase(Locale.ROOT);
            if (first.equals("GOLDEN_APPLE") || first.equals("ENCHANTED_GOLDEN_APPLE")) {
                if (!spear && !added && sword != null) {
                    out.add("gi:SPEAR:" + sword.substring(9).replace("_sword", "_spear") + " 1");
                    added = true;
                }
                continue;
            }
            out.add(line);
        }
        return out;
    }

    /**
     * Kit lines: 'DIAMOND_SWORD 1 sharpness:3 name:&9&lArcher_Bow' (vanilla, _ = space in the name) or GenCore items
     * 'gen:<id> <n>', 'block:<id> <n>', 'turret:<id> <n>', 'bomb:<id> <n>', 'totem:<id> <n>', 'tactical:<id> <n>'.
     */
    private static List<Entry> entries(Cfg k) {
        List<Entry> out = new ArrayList<>();
        if (k == null) return out;
        GenCorePlugin core = GenCorePlugin.instance();
        for (String line : lines(k.list("items"))) {
            String[] p = line.trim().split("\\s+");
            if (p.length == 0 || p[0].isEmpty()) continue;
            boolean counted = p.length > 1 && p[1].matches("\\d+");
            int amount = counted ? Integer.parseInt(p[1]) : 1;
            int colon = p[0].indexOf(':');
            if (colon > 0 && core != null) {
                String kind = p[0].substring(0, colon).toLowerCase(Locale.ROOT);
                String id = p[0].substring(colon + 1);
                var items = core.items();
                ItemStack one = null;
                boolean suffix = true;
                switch (kind) {
                    // a GenItems template: gi:<TYPE>:<id>
                    case "gi" -> {
                        int c2 = id.indexOf(':');
                        if (c2 > 0) one = GenMenuApi.gearTemplate(id.substring(0, c2), id.substring(c2 + 1));
                        suffix = false;
                    }
                    // a generator pickaxe of pickaxes.yml (owner 30/11/2026: the starter kit's pickaxe breaks
                    // generators and block thủ and can be enchanted like a shop pickaxe)
                    case "pickaxe" -> {
                        var pk = core.types().pickaxe(id);
                        if (pk != null) one = items.pickaxe(pk);
                        suffix = false;
                    }
                    case "gen" -> {
                        var g = core.types().generator(id);
                        if (g != null) one = items.generator(g, g.durability());
                        suffix = false;
                    }
                    case "block" -> {
                        var pr = core.types().protection(id);
                        if (pr != null) one = items.protection(pr, 1);
                    }
                    case "turret" -> {
                        var t = items.extras().turret(id);
                        if (t != null) one = items.turret(t);
                        suffix = false;
                    }
                    case "bomb" -> {
                        var b = items.extras().bomb(id);
                        if (b != null) one = items.bomb(b, 1);
                    }
                    case "totem" -> {
                        var t = items.extras().totem(id);
                        if (t != null) one = items.totem(t, 1);
                    }
                    case "tactical" -> {
                        var t = items.extras().tactical(id);
                        if (t != null) one = items.tactical(t, 1);
                    }
                    default -> {
                    }
                }
                if (one == null) {
                    core.getLogger().warning("[kits.yml] unknown item '" + p[0] + "'");
                    continue;
                }
                out.add(new Entry(shown(one, amount, suffix), split(one, amount)));
                continue;
            }
            Material m = Material.matchMaterial(p[0].toUpperCase(Locale.ROOT));
            if (m == null) continue;
            int start = counted ? 2 : 1;
            ItemStack it = new ItemStack(m, 1);
            ItemMeta meta = it.getItemMeta();
            for (int i = start; i < p.length && meta != null; i++) {
                if (p[i].startsWith("name:")) {
                    meta.displayName(Text.color(p[i].substring(5).replace('_', ' ')));
                    continue;
                }
                String[] e = p[i].split(":");
                Enchantment ench = ItemSpec.enchantment(e[0]);
                if (ench != null) meta.addEnchant(ench, e.length > 1 ? Integer.parseInt(e[1]) : 1, true);
            }
            if (meta != null) it.setItemMeta(meta);
            // previews show gear the way GenItems hands it out
            out.add(new Entry(shown(GenMenuApi.gearLook(it), amount, false), split(it, amount)));
        }
        return out;
    }
}
