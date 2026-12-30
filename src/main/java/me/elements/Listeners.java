package me.elements;

import java.util.*;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;

public class Listeners implements Listener {
    private final ElementsPlugin plugin;
    private final Abilities ab;
    private final Map<UUID, Long> lastSneak = new HashMap<>();
    private final Map<UUID, Long> lastDrop = new HashMap<>();

    Listeners(ElementsPlugin plugin) { this.plugin = plugin; this.ab = plugin.abilities; }

    private boolean fire(Player p, Trigger t) {
        for (int i = 0; i < 4; i++)
            if (plugin.bind(p, i) == t) { ab.use(p, i); return true; }
        return false;
    }

    @EventHandler public void join(PlayerJoinEvent e) { plugin.element(e.getPlayer()); }
    @EventHandler public void quit(PlayerQuitEvent e) { ab.clear(e.getPlayer()); }
    @EventHandler public void death(PlayerDeathEvent e) {
        Player dead = e.getEntity();
        ab.clear(dead);
        Player killer = dead.getKiller();
        if (killer != null && !killer.equals(dead)) {
            plugin.setEssence(killer, plugin.essence(killer) + 1);
            plugin.setEssence(dead, plugin.essence(dead) - 1);
        }
    }

    @EventHandler public void useReroll(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        var item = e.getItem();
        if (!plugin.isReroll(item)) return;
        e.setCancelled(true);
        item.setAmount(item.getAmount() - 1);
        plugin.reroll(e.getPlayer());
    }

    @EventHandler public void craft(PrepareItemCraftEvent e) {
        for (var item : e.getInventory().getMatrix())
            if (plugin.isReroll(item)) e.getInventory().setResult(null);
        if (newMace(e.getInventory()) && plugin.maceLimitReached()) e.getInventory().setResult(null);
    }

    // A heavy core in the grid means a new mace, not a repair of two old ones
    private boolean newMace(org.bukkit.inventory.CraftingInventory inv) {
        var result = inv.getResult();
        return result != null && result.getType() == Material.MACE && inv.contains(Material.HEAVY_CORE);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true) public void craftMace(CraftItemEvent e) {
        if (!newMace(e.getInventory())) return;
        // Only a plain click with an empty cursor, so every craft is counted exactly once
        var cursor = e.getCursor();
        if (plugin.maceLimitReached() || !(e.isLeftClick() || e.isRightClick()) || e.isShiftClick()
                || (cursor != null && !cursor.getType().isAir())) {
            e.setCancelled(true);
            return;
        }
        plugin.countMace();
    }

    // New librarian book trades are usually a max level PvP enchant
    @EventHandler public void trade(VillagerAcquireTradeEvent e) {
        var old = e.getRecipe();
        if (old.getResult().getType() != Material.ENCHANTED_BOOK
                || Math.random() >= plugin.getConfig().getDouble("pvp-book-chance", 0.75)) return;
        Enchantment[] pvp = {Enchantment.PROTECTION, Enchantment.SHARPNESS, Enchantment.LOOTING, Enchantment.UNBREAKING,
            Enchantment.FIRE_ASPECT, Enchantment.RESPIRATION, Enchantment.FEATHER_FALLING, Enchantment.MENDING,
            Enchantment.KNOCKBACK, Enchantment.SWEEPING_EDGE, Enchantment.DEPTH_STRIDER, Enchantment.AQUA_AFFINITY,
            Enchantment.POWER, Enchantment.PUNCH, Enchantment.FLAME, Enchantment.INFINITY, Enchantment.QUICK_CHARGE,
            Enchantment.PIERCING, Enchantment.DENSITY, Enchantment.BREACH, Enchantment.FIRE_PROTECTION,
            Enchantment.BLAST_PROTECTION, Enchantment.PROJECTILE_PROTECTION};
        Enchantment pick = pvp[(int) (Math.random() * pvp.length)];
        var book = new org.bukkit.inventory.ItemStack(Material.ENCHANTED_BOOK);
        var meta = (org.bukkit.inventory.meta.EnchantmentStorageMeta) book.getItemMeta();
        meta.addStoredEnchant(pick, pick.getMaxLevel(), true);
        book.setItemMeta(meta);
        var trade = new org.bukkit.inventory.MerchantRecipe(book, old.getUses(), old.getMaxUses(),
            old.hasExperienceReward(), old.getVillagerExperience(), old.getPriceMultiplier());
        trade.setIngredients(old.getIngredients());
        e.setRecipe(trade);
    }

    // Easy stun slam: a falling mace hit breaks the shield and lands in the same swing
    @SuppressWarnings("deprecation")
    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true) public void stunSlam(EntityDamageByEntityEvent e) {
        if (!plugin.getConfig().getBoolean("easy-stun-slam", true)) return;
        if (!(e.getDamager() instanceof Player p) || !(e.getEntity() instanceof Player v) || !v.isBlocking()) return;
        if (p.getInventory().getItemInMainHand().getType() != Material.MACE || p.getFallDistance() < 0.5f) return;
        if (e.isApplicable(EntityDamageEvent.DamageModifier.BLOCKING))
            e.setDamage(EntityDamageEvent.DamageModifier.BLOCKING, 0);
        v.clearActiveItem();
        v.setCooldown(Material.SHIELD, 100);
        v.getWorld().playSound(v.getLocation(), org.bukkit.Sound.ITEM_SHIELD_BREAK, 1, 1);
    }

    // Armour maths isn't linear, so search for the raw damage that lands exactly on the cap
    private void capDamage(EntityDamageEvent e, double max) {
        if (e.getFinalDamage() <= max) return;
        double low = 0, high = e.getDamage();
        for (int i = 0; i < 20; i++) {
            double mid = (low + high) / 2;
            e.setDamage(mid);
            if (e.getFinalDamage() > max) high = mid;
            else low = mid;
        }
        e.setDamage(low);
    }

    // Wider stun slam window: after an axe hits a shield, the follow-up mace hit isn't swallowed
    @EventHandler(priority = EventPriority.MONITOR) public void axeStun(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player p) || !(e.getEntity() instanceof Player v) || !v.isBlocking()) return;
        if (!p.getInventory().getItemInMainHand().getType().name().endsWith("_AXE")) return;
        for (long tick : new long[]{1, 4, 8})
            org.bukkit.Bukkit.getScheduler().runTaskLater(plugin, () -> v.setNoDamageTicks(0), tick);
    }

    @EventHandler(ignoreCancelled = true) public void pearl(ProjectileLaunchEvent e) {
        if (!(e.getEntity() instanceof EnderPearl pearl) || !(pearl.getShooter() instanceof Player p)) return;
        int ticks = plugin.getConfig().getInt("pearl-cooldown", 15) * 20;
        org.bukkit.Bukkit.getScheduler().runTaskLater(plugin, () -> p.setCooldown(Material.ENDER_PEARL, ticks), 1);
    }

    private final Map<UUID, Long> lunged = new HashMap<>();

    @EventHandler public void lunge(PlayerAnimationEvent e) {
        Player p = e.getPlayer();
        var item = p.getInventory().getItemInMainHand();
        if (!item.getType().name().endsWith("_SPEAR") || item.getEnchantments().keySet().stream()
                .noneMatch(x -> x.getKey().getKey().equals("lunge"))) return;
        long now = System.currentTimeMillis(), wait = plugin.getConfig().getInt("lunge-cooldown", 15) * 1000L;
        long left = lunged.getOrDefault(p.getUniqueId(), 0L) + wait - now;
        if (left <= 0) {
            lunged.put(p.getUniqueId(), now);
            return;
        }
        // Still cooling down: stop the dash
        org.bukkit.Bukkit.getScheduler().runTaskLater(plugin,
            () -> p.setVelocity(new org.bukkit.util.Vector(0, Math.min(0, p.getVelocity().getY()), 0)), 1);
        p.sendActionBar(net.kyori.adventure.text.Component.text("Lunge: " + (left / 1000 + 1) + "s"));
    }

    @EventHandler public void crafter(CrafterCraftEvent e) {
        if (e.getResult().getType() == Material.MACE) e.setCancelled(true);
    }

    // Ominous vaults: 25% chance of a heavy core
    @EventHandler public void vault(BlockDispenseLootEvent e) {
        if (!(e.getBlock().getBlockData() instanceof org.bukkit.block.data.type.Vault v) || !v.isOminous()) return;
        var loot = new ArrayList<>(e.getDispensedLoot());
        loot.removeIf(i -> i.getType() == Material.HEAVY_CORE);
        if (Math.random() < plugin.getConfig().getDouble("heavy-core-chance", 0.25))
            loot.add(new org.bukkit.inventory.ItemStack(Material.HEAVY_CORE));
        e.setDispensedLoot(loot);
    }

    @EventHandler(ignoreCancelled = true) public void swap(PlayerSwapHandItemsEvent e) {
        if (fire(e.getPlayer(), e.getPlayer().isSneaking() ? Trigger.SNEAK_F : Trigger.F)) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true) public void drop(PlayerDropItemEvent e) {
        lastDrop.put(e.getPlayer().getUniqueId(), System.currentTimeMillis());
        if (e.getPlayer().isSneaking() && fire(e.getPlayer(), Trigger.SNEAK_Q)) e.setCancelled(true);
    }

    @EventHandler public void interact(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        if (e.getHand() != EquipmentSlot.HAND || !p.isSneaking()) return;
        // Dropping an item also sends a left click, so ignore that one
        if (System.currentTimeMillis() - lastDrop.getOrDefault(p.getUniqueId(), 0L) < 150) return;
        Action a = e.getAction();
        if (a == Action.LEFT_CLICK_AIR || a == Action.LEFT_CLICK_BLOCK) fire(p, Trigger.SNEAK_LEFT);
        else if (a == Action.RIGHT_CLICK_AIR || a == Action.RIGHT_CLICK_BLOCK) fire(p, Trigger.SNEAK_RIGHT);
    }

    @EventHandler(ignoreCancelled = true) public void hotbar(PlayerItemHeldEvent e) {
        if (!e.getPlayer().isSneaking()) return;
        if (fire(e.getPlayer(), Trigger.valueOf("SLOT" + (e.getNewSlot() + 1)))) e.setCancelled(true);
    }

    @EventHandler public void sneak(PlayerToggleSneakEvent e) {
        if (!e.isSneaking()) return;
        long now = System.currentTimeMillis();
        Long last = lastSneak.put(e.getPlayer().getUniqueId(), now);
        if (last != null && now - last < 350) fire(e.getPlayer(), Trigger.DOUBLE_SNEAK);
    }

    @EventHandler(ignoreCancelled = true) public void move(PlayerMoveEvent e) {
        if (ab.frozen(e.getPlayer()) && (e.getFrom().getX() != e.getTo().getX() || e.getFrom().getY() < e.getTo().getY()
                || e.getFrom().getZ() != e.getTo().getZ())) {
            var to = e.getFrom().clone();
            to.setYaw(e.getTo().getYaw());
            to.setPitch(e.getTo().getPitch());
            e.setTo(to);
        }
    }

    @EventHandler(ignoreCancelled = true) public void teleport(PlayerTeleportEvent e) {
        var c = e.getCause();
        boolean item = c == PlayerTeleportEvent.TeleportCause.ENDER_PEARL || c.name().contains("CHORUS")
            || c.name().contains("CONSUMABLE");
        if (item && (ab.frozen(e.getPlayer()) || ab.inDomain(e.getPlayer()))) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true) public void damage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof LivingEntity victim)) return;
        if (ab.isClone(victim)) {
            e.setCancelled(true);
            if (e instanceof EntityDamageByEntityEvent) ab.hitClone(victim);
            return;
        }
        Entity source = e instanceof EntityDamageByEntityEvent by ? by.getDamager() : null;
        if (source instanceof Projectile pr && pr.getShooter() instanceof Entity s) source = s;
        if (source instanceof LivingEntity l && ab.frozen(l)) { e.setCancelled(true); return; }
        if (victim instanceof Player p) {
            Player attacker = source instanceof Player a ? a : source == null ? null : ab.cloneOwner(source);
            if (attacker != null && !attacker.equals(p) && (plugin.naked(p) || plugin.naked(attacker))) {
                e.setCancelled(true);
                return;
            }
            var cause = e.getCause();
            if (ab.blastImmune(p) && cause.name().contains("EXPLOSION")) { e.setCancelled(true); return; }
            Player mate = attacker;
            if (mate != null && !mate.equals(p) && plugin.allied(mate, p) && (ab.isAbilityHit()
                    || cause.name().contains("EXPLOSION") || e.getDamageSource().getDirectEntity() instanceof Fireball
                    || ab.cloneOwner(((EntityDamageByEntityEvent) e).getDamager()) != null)) {
                e.setCancelled(true);
                return;
            }
            // TNT minecarts: at most 4 hearts, whatever armour is worn
            if (e.getDamageSource().getDirectEntity() instanceof org.bukkit.entity.minecart.ExplosiveMinecart)
                capDamage(e, plugin.getConfig().getDouble("cart-max-damage", 8));
            Element el = plugin.element(p);
            if (cause == EntityDamageEvent.DamageCause.FALL && (el == Element.WIND || ab.noFall(p))) { e.setCancelled(true); return; }
            if (cause == EntityDamageEvent.DamageCause.FREEZE && el == Element.ICE) { e.setCancelled(true); return; }
            if (el == Element.VOID && e.getDamageSource().getDamageType() == org.bukkit.damage.DamageType.ENDER_PEARL) { e.setCancelled(true); return; }
            if (el == Element.SPACE && source != null && Math.random() < (p.getHealth() < 6 ? 0.2 : 0.1)) {
                e.setCancelled(true);
                p.sendActionBar(net.kyori.adventure.text.Component.text("Dodged!"));
                return;
            }
        }
        ab.pierce(e, victim);
        ab.onDamaged(victim, source, e.getFinalDamage());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void melee(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Player p && e.getEntity() instanceof LivingEntity v
                && e.getCause() == EntityDamageEvent.DamageCause.ENTITY_ATTACK && !ab.isClone(v))
            ab.onMelee(p, v);
    }

    @EventHandler(ignoreCancelled = true) public void effect(EntityPotionEffectEvent e) {
        if (e.getEntity() instanceof Player p && e.getNewEffect() != null && ab.filterEffect(p, e.getNewEffect()))
            e.setCancelled(true);
    }

    @EventHandler public void combust(EntityCombustEvent e) {
        if (ab.isClone(e.getEntity())) e.setCancelled(true);
    }

    // Stops /kill on a clone from dropping copies of the owner's gear
    @EventHandler public void cloneDeath(EntityDeathEvent e) {
        if (ab.isClone(e.getEntity())) e.getDrops().clear();
    }

    @EventHandler(ignoreCancelled = true) public void breakBlock(BlockBreakEvent e) {
        if (ab.isTemp(e.getBlock())) e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled = true) public void flow(BlockFromToEvent e) {
        if (ab.isTemp(e.getBlock())) e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled = true) public void fill(PlayerBucketFillEvent e) {
        if (ab.isTemp(e.getBlock())) e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled = true) public void melt(BlockFadeEvent e) {
        if (ab.isTemp(e.getBlock())) e.setCancelled(true);
    }
    @EventHandler public void explode(EntityExplodeEvent e) { e.blockList().removeIf(ab::isTemp); }
    @EventHandler public void blockExplode(BlockExplodeEvent e) { e.blockList().removeIf(ab::isTemp); }
}
