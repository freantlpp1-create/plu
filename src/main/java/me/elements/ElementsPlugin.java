package me.elements;

import java.io.File;
import java.io.IOException;
import java.util.*;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

public class ElementsPlugin extends JavaPlugin {
    private File file;
    private YamlConfiguration data;
    Abilities abilities;
    Menus menus;

    @Override public void onEnable() {
        saveDefaultConfig();
        file = new File(getDataFolder(), "data.yml");
        data = YamlConfiguration.loadConfiguration(file);
        abilities = new Abilities(this);
        menus = new Menus(this);
        getServer().getPluginManager().registerEvents(new Listeners(this), this);
        getServer().getPluginManager().registerEvents(menus, this);
        Bukkit.getScheduler().runTaskTimer(this, abilities::tickPassives, 20L, 10L);
        addRecipes();
        Bukkit.getOnlinePlayers().forEach(this::element);
    }

    @Override public void onDisable() {
        if (abilities != null) abilities.shutdown();
    }

    private void save() {
        try { data.save(file); } catch (IOException e) { getLogger().warning("Could not save data: " + e.getMessage()); }
    }

    Element element(Player p) {
        String s = data.getString(p.getUniqueId() + ".element");
        if (s != null) {
            try { return Element.valueOf(s); } catch (IllegalArgumentException ignored) {}
        }
        return reroll(p);
    }

    Element reroll(Player p) {
        List<Element> pool = new ArrayList<>(Arrays.asList(Element.values()));
        pool.remove(Element.CONCORD);
        String current = data.getString(p.getUniqueId() + ".element");
        pool.removeIf(x -> x.name().equals(current));
        Element e = pool.get(new Random().nextInt(pool.size()));
        setElement(p, e);
        return e;
    }

    void setElement(Player p, Element e) {
        abilities.clear(p);
        data.set(p.getUniqueId() + ".element", e.name());
        save();
        abilities.animate(p, e);
        p.sendMessage("§6Your element is now §e" + e.name() + "§6. /element info for abilities, /bind for keys.");
    }

    private final Map<UUID, String> invites = new HashMap<>();

    boolean allied(Player a, Player b) {
        String team = data.getString(a.getUniqueId() + ".team");
        return team != null && !a.equals(b) && team.equals(data.getString(b.getUniqueId() + ".team"));
    }

    private int teamSize(String team) {
        int n = 0;
        for (String key : data.getKeys(false))
            if (team.equals(data.getString(key + ".team"))) n++;
        return n;
    }

    private void team(Player p, String[] a) {
        String mine = data.getString(p.getUniqueId() + ".team");
        if (a.length == 2 && a[0].equalsIgnoreCase("invite")) {
            Player t = Bukkit.getPlayerExact(a[1]);
            if (t == null || t.equals(p)) { p.sendMessage("§cPlayer not found."); return; }
            if (mine == null) {
                mine = UUID.randomUUID().toString();
                data.set(p.getUniqueId() + ".team", mine);
                save();
            }
            invites.put(t.getUniqueId(), mine);
            p.sendMessage("§aInvited " + t.getName());
            t.sendMessage("§a" + p.getName() + " invited you to their team. /team accept");
        } else if (a.length == 1 && a[0].equalsIgnoreCase("accept")) {
            String team = invites.remove(p.getUniqueId());
            if (team == null) { p.sendMessage("§cNo invite."); return; }
            if (teamSize(team) >= getConfig().getInt("team-size", 5)) { p.sendMessage("§cThat team is full."); return; }
            data.set(p.getUniqueId() + ".team", team);
            save();
            p.sendMessage("§aYou joined the team.");
        } else if (a.length == 1 && a[0].equalsIgnoreCase("leave")) {
            data.set(p.getUniqueId() + ".team", null);
            save();
            p.sendMessage("§eYou left your team.");
        } else if (a.length == 1 && a[0].equalsIgnoreCase("list")) {
            List<String> names = new ArrayList<>();
            for (String key : data.getKeys(false))
                if (mine != null && mine.equals(data.getString(key + ".team")))
                    names.add(Bukkit.getOfflinePlayer(UUID.fromString(key)).getName());
            names.removeIf(Objects::isNull);
            p.sendMessage("§aTeam: " + String.join(", ", names));
        } else p.sendMessage("§e/team invite <player> | accept | leave | list");
    }

    int essence(Player p) { return data.getInt(p.getUniqueId() + ".essence", 1); }

    void setEssence(Player p, int amount) {
        int value = Math.max(0, Math.min(5, amount));
        data.set(p.getUniqueId() + ".essence", value);
        save();
        p.sendMessage("§dEssence: " + value + "/5");
    }

    /** No armour worn or carried. */
    boolean naked(Player p) {
        if (!getConfig().getBoolean("naked-protection", true)) return false;
        for (ItemStack i : p.getInventory().getContents()) {
            if (i == null) continue;
            String n = i.getType().name();
            if (n.endsWith("_HELMET") || n.endsWith("_CHESTPLATE") || n.endsWith("_LEGGINGS") || n.endsWith("_BOOTS"))
                return false;
        }
        return true;
    }

    boolean maceLimitReached() { return data.getInt("maces-crafted") >= getConfig().getInt("mace-limit", 5); }

    void countMace() {
        data.set("maces-crafted", data.getInt("maces-crafted") + 1);
        save();
        Bukkit.broadcastMessage("§6A mace was crafted! " + data.getInt("maces-crafted") + "/" + getConfig().getInt("mace-limit", 5));
    }

    boolean isReroll(ItemStack i) {
        return i != null && i.hasItemMeta()
            && i.getItemMeta().getPersistentDataContainer().has(new NamespacedKey(this, "reroll"));
    }

    private void addRecipes() {
        ItemStack item = new ItemStack(Material.HEART_OF_THE_SEA);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName("§dElement Reroll");
        meta.setLore(List.of("§7Right click to get a new element"));
        meta.setEnchantmentGlintOverride(true);
        meta.getPersistentDataContainer().set(new NamespacedKey(this, "reroll"), PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);

        ShapedRecipe reroll = new ShapedRecipe(new NamespacedKey(this, "reroll_item"), item);
        reroll.shape("DSD", "SA ", "DSD");
        reroll.setIngredient('D', Material.DIAMOND_BLOCK);
        reroll.setIngredient('S', Material.NETHERITE_SCRAP);
        reroll.setIngredient('A', Material.AMETHYST_SHARD);
        Bukkit.addRecipe(reroll);

        ShapelessRecipe gaps = new ShapelessRecipe(new NamespacedKey(this, "ez_gaps"), new ItemStack(Material.GOLDEN_APPLE));
        gaps.addIngredient(Material.GOLD_INGOT);
        gaps.addIngredient(Material.APPLE);
        Bukkit.addRecipe(gaps);

        // Anvil from 7 ingots instead of 31
        ShapedRecipe anvil = new ShapedRecipe(new NamespacedKey(this, "ez_anvil"), new ItemStack(Material.ANVIL));
        anvil.shape("III", " I ", "III");
        anvil.setIngredient('I', Material.IRON_INGOT);
        Bukkit.addRecipe(anvil);

        ShapedRecipe shulker = new ShapedRecipe(new NamespacedKey(this, "chest_shulker"), new ItemStack(Material.SHULKER_BOX));
        shulker.shape("CCC", "CCC", "CCC");
        shulker.setIngredient('C', Material.CHEST);
        Bukkit.addRecipe(shulker);
    }

    Trigger bind(Player p, int slot) {
        Trigger[] def = {Trigger.F, Trigger.SNEAK_F, Trigger.SNEAK_Q, Trigger.SNEAK_LEFT};
        return Trigger.valueOf(data.getString(p.getUniqueId() + ".bind" + slot, def[slot].name()));
    }

    void setBind(Player p, int slot, Trigger t) {
        if (t != Trigger.NONE)
            for (int i = 0; i < 4; i++)
                if (i != slot && bind(p, i) == t) data.set(p.getUniqueId() + ".bind" + i, Trigger.NONE.name());
        data.set(p.getUniqueId() + ".bind" + slot, t.name());
        save();
    }

    @Override public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        String cmd = c.getName().toLowerCase();
        if (cmd.equals("element") && a.length == 1 && a[0].equalsIgnoreCase("resetmaces") && s.hasPermission("elements.admin")) {
            data.set("maces-crafted", 0);
            save();
            s.sendMessage("Mace count reset.");
            return true;
        }
        if (cmd.equals("essence")) {
            if (a.length == 3 && a[0].equalsIgnoreCase("set") && s.hasPermission("elements.admin")) {
                Player t = Bukkit.getPlayerExact(a[1]);
                if (t == null || !a[2].matches("[0-5]")) return false;
                setEssence(t, Integer.parseInt(a[2]));
            } else if (s instanceof Player p) p.sendMessage("§dEssence: " + essence(p) + "/5");
            return true;
        }
        if (cmd.equals("element") && a.length > 0 && a[0].equalsIgnoreCase("list")) {
            s.sendMessage(Arrays.toString(Element.values()));
            return true;
        }
        if (cmd.equals("element") && a.length > 1 && (a[0].equalsIgnoreCase("set") || a[0].equalsIgnoreCase("reroll"))) {
            if (!s.hasPermission("elements.admin")) { s.sendMessage("§cOperators only."); return true; }
            Player t = Bukkit.getPlayerExact(a[1]);
            if (t == null) { s.sendMessage("§cPlayer not online."); return true; }
            if (a[0].equalsIgnoreCase("reroll")) reroll(t);
            else if (a.length > 2) {
                try { setElement(t, Element.valueOf(a[2].toUpperCase(Locale.ROOT))); }
                catch (IllegalArgumentException e) { s.sendMessage("§cUnknown element. /element list"); }
            } else return false;
            return true;
        }
        if (!(s instanceof Player p)) return false;
        switch (cmd) {
            case "team" -> team(p, a);
            case "bind" -> menus.openBinds(p);
            case "invis" -> abilities.toggleInvis(p);
            case "ability" -> {
                if (a.length == 1 && a[0].matches("[1-4]")) abilities.use(p, Integer.parseInt(a[0]) - 1);
                else return false;
            }
            default -> {
                if (a.length == 0 && p.hasPermission("elements.admin")) menus.openElements(p);
                else {
                    Element e = element(p);
                    p.sendMessage("§6" + e.name() + " §7Passive: " + e.passive);
                    for (int i = 0; i < 4; i++) {
                        var ab = e.abilities[i];
                        p.sendMessage("§e" + (i + 1) + ". " + ab.name() + " §7(" + abilities.cooldown(e, i) + "s, "
                            + bind(p, i).label + ") " + ab.description());
                    }
                }
            }
        }
        return true;
    }
}
