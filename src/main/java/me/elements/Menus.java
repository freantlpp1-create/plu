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

    private static class Holder implements InventoryHolder {
        final boolean binds;
        Inventory inv;
        Holder(boolean binds) { this.binds = binds; }
        @Override public Inventory getInventory() { return inv; }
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
        Holder h = new Holder(true);
        h.inv = Bukkit.createInventory(h, 9, "Ability keys (click to change)");
        Element e = plugin.element(p);
        for (int i = 0; i < 4; i++)
            h.inv.setItem(i * 2 + 1, item(e.icon, "§e" + e.abilities[i].name(),
                List.of("§7Key: §f" + plugin.bind(p, i).label, "§8" + e.abilities[i].description())));
        p.openInventory(h.inv);
    }

    void openElements(Player p) {
        Holder h = new Holder(false);
        h.inv = Bukkit.createInventory(h, 18, "Choose an element");
        for (Element e : Element.values())
            h.inv.addItem(item(e.icon, "§6" + e.name(), List.of("§7" + e.passive)));
        p.openInventory(h.inv);
    }

    @EventHandler public void click(InventoryClickEvent ev) {
        if (!(ev.getInventory().getHolder() instanceof Holder h)) return;
        ev.setCancelled(true);
        if (!(ev.getWhoClicked() instanceof Player p) || ev.getClickedInventory() != ev.getInventory()) return;
        int slot = ev.getSlot();
        if (h.binds) {
            if (slot % 2 != 1 || slot > 7) return;
            int ability = slot / 2;
            Trigger[] all = Trigger.values();
            plugin.setBind(p, ability, all[(plugin.bind(p, ability).ordinal() + 1) % all.length]);
            openBinds(p);
        } else if (p.hasPermission("elements.admin") && slot < Element.values().length) {
            plugin.setElement(p, Element.values()[slot]);
            p.closeInventory();
        }
    }

    @EventHandler public void drag(InventoryDragEvent ev) {
        if (ev.getInventory().getHolder() instanceof Holder) ev.setCancelled(true);
    }
}
