package me.elements;

import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;

public class Menus implements Listener {
    private final ElementsPlugin plugin;
    Menus(ElementsPlugin plugin) { this.plugin = plugin; }

    private enum Kind { BINDS, PICK, ELEMENTS, INFO }

    private static class Holder implements InventoryHolder {
        final Kind kind;
        final int ability;
        Inventory inv;
        Holder(Kind kind, int ability) { this.kind = kind; this.ability = ability; }
        @Override public Inventory getInventory() { return inv; }
    }

    private static Inventory create(Kind kind, int ability, int size, String title) {
        Holder h = new Holder(kind, ability);
        h.inv = Bukkit.createInventory(h, size, title);
        return h.inv;
    }

    private static ItemStack item(Material m, String name, List<String> lore) {
        ItemStack i = new ItemStack(m);
        ItemMeta meta = i.getItemMeta();
        meta.setDisplayName(name);
        meta.setLore(lore);
        i.setItemMeta(meta);
        return i;
    }

    void openBinds(Player p) {
        Inventory inv = create(Kind.BINDS, -1, 9, "Pick an ability to rebind");
        Element e = plugin.element(p);
        for (int i = 0; i < 4; i++)
            inv.setItem(i * 2 + 1, item(e.icon, "§e" + e.abilities[i].name(),
                List.of("§7Key: §f" + plugin.bind(p, i).label, "§8Click to change")));
        p.openInventory(inv);
    }

    private void openPicker(Player p, int ability) {
        Inventory inv = create(Kind.PICK, ability, 18, "Key for " + plugin.element(p).abilities[ability].name());
        Trigger now = plugin.bind(p, ability);
        for (Trigger t : Trigger.values())
            inv.setItem(t.ordinal(), item(t == now ? Material.LIME_DYE : Material.PAPER, "§e" + t.label,
                List.of(t == now ? "§aSelected" : "§7Click to use")));
        p.openInventory(inv);
    }

    void openInfo(Player p) {
        Element e = plugin.element(p);
        Inventory inv = create(Kind.INFO, -1, 27, e.name() + " info");
        inv.setItem(4, item(e.icon, "§6§l" + e.name(), List.of("§7Passive:", "§f" + e.passive)));
        Material[] dyes = {Material.RED_DYE, Material.ORANGE_DYE, Material.YELLOW_DYE, Material.LIME_DYE};
        for (int i = 0; i < 4; i++) {
            var a = e.abilities[i];
            inv.setItem(10 + i * 2, item(dyes[i], "§e" + (i + 1) + ". " + a.name(), List.of("§f" + a.description(),
                "§7Cooldown: §b" + plugin.abilities.cooldown(e, i) + "s", "§7Key: §f" + plugin.bind(p, i).label)));
        }
        inv.setItem(22, item(Material.AMETHYST_SHARD, "§dEssence " + plugin.essence(p) + "/5",
            List.of("§7Gain on kills, lose on death")));
        inv.setItem(26, item(Material.TRIPWIRE_HOOK, "§eChange keys", List.of("§7Or use /bind")));
        p.openInventory(inv);
    }

    void openElements(Player p) {
        Inventory inv = create(Kind.ELEMENTS, -1, 18, "Choose an element");
        for (Element e : Element.values())
            inv.addItem(item(e.icon, "§6" + e.name(), List.of("§7" + e.passive)));
        p.openInventory(inv);
    }

    @EventHandler public void click(InventoryClickEvent ev) {
        if (!(ev.getInventory().getHolder() instanceof Holder h)) return;
        ev.setCancelled(true);
        if (!(ev.getWhoClicked() instanceof Player p) || ev.getClickedInventory() != ev.getInventory()) return;
        int slot = ev.getSlot();
        switch (h.kind) {
            case BINDS -> {
                if (slot % 2 == 1 && slot <= 7) openPicker(p, slot / 2);
            }
            case PICK -> {
                if (slot < Trigger.values().length) {
                    plugin.setBind(p, h.ability, Trigger.values()[slot]);
                    openBinds(p);
                }
            }
            case INFO -> {
                if (slot == 26) openBinds(p);
            }
            case ELEMENTS -> {
                if (p.hasPermission("elements.admin") && slot < Element.values().length) {
                    plugin.setElement(p, Element.values()[slot]);
                    p.closeInventory();
                }
            }
        }
    }

    @EventHandler public void drag(InventoryDragEvent ev) {
        if (ev.getInventory().getHolder() instanceof Holder) ev.setCancelled(true);
    }
}
