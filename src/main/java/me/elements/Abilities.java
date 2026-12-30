package me.elements;

import java.util.*;
import java.util.function.Consumer;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.attribute.*;
import org.bukkit.block.Block;
import org.bukkit.entity.*;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.generator.structure.Structure;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.*;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.potion.*;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.bukkit.util.Vector;

public class Abilities {
    private final ElementsPlugin plugin;
    private final Map<String, Long> cooldowns = new HashMap<>();
    private final Map<UUID, Long> locked = new HashMap<>(), frozen = new HashMap<>(), noFall = new HashMap<>(),
        blast = new HashMap<>(), thorns = new HashMap<>(), ignite = new HashMap<>(), soggy = new HashMap<>(),
        wither = new HashMap<>(), flashUntil = new HashMap<>(), revealed = new HashMap<>();
    private final Map<UUID, Integer> flashes = new HashMap<>();
    private final Map<UUID, Double> stored = new HashMap<>();
    private final Map<UUID, Long> storedAt = new HashMap<>();
    private final Map<UUID, Map<UUID, Long>> hits = new HashMap<>();
    private final Map<UUID, Clone> clones = new HashMap<>();
    private final Map<UUID, UUID> chains = new HashMap<>();
    private final Map<Block, org.bukkit.block.data.BlockData> temp = new HashMap<>();
    private final Map<UUID, Domain> domains = new HashMap<>();
    private final Map<UUID, Runnable> hearts = new HashMap<>();
    private final Map<UUID, Runnable> flights = new HashMap<>();
    private final Set<UUID> invis = new HashSet<>(), applying = new HashSet<>();
    private boolean abilityHit;
    private final Map<UUID, Long> ccImmune = new HashMap<>(), lastCast = new HashMap<>();
    private final Set<Entity> displays = new HashSet<>();
    private static final Set<PotionEffectType> HARMFUL = Set.of(PotionEffectType.POISON, PotionEffectType.WITHER,
        PotionEffectType.SLOWNESS, PotionEffectType.WEAKNESS, PotionEffectType.BLINDNESS, PotionEffectType.DARKNESS,
        PotionEffectType.MINING_FATIGUE, PotionEffectType.NAUSEA, PotionEffectType.HUNGER, PotionEffectType.LEVITATION);

    private static class Clone { UUID owner; int hits; LivingEntity entity; Chunk chunk; }
    private static class Domain { Player a, b; Location la, lb; List<Block> blocks = new ArrayList<>(); boolean ended; }

    Abilities(ElementsPlugin plugin) { this.plugin = plugin; }

    // ---------- helpers ----------
    private static long now() { return System.currentTimeMillis(); }
    private static boolean active(Map<UUID, Long> m, Entity e) { return m.getOrDefault(e.getUniqueId(), 0L) > now(); }
    private static void set(Map<UUID, Long> m, Entity e, double seconds) { m.put(e.getUniqueId(), now() + (long) (seconds * 1000)); }
    boolean frozen(LivingEntity e) { return active(frozen, e); }
    boolean noFall(Player p) { return active(noFall, p); }
    boolean blastImmune(Player p) { return active(blast, p); }
    boolean isTemp(Block b) { return temp.containsKey(b); }
    boolean isClone(Entity e) { return clones.containsKey(e.getUniqueId()); }
    boolean inDomain(Player p) { return domains.containsKey(p.getUniqueId()); }

    private static void msg(Player p, String s) { p.sendActionBar(Component.text(s)); }
    private static void fx(LivingEntity e, PotionEffectType t, int seconds, int level) {
        e.addPotionEffect(new PotionEffect(t, seconds * 20, level - 1));
    }
    private void later(long ticks, Runnable r) { Bukkit.getScheduler().runTaskLater(plugin, r, ticks); }
    private void repeat(int period, int times, Consumer<Integer> r) {
        new BukkitRunnable() {
            int i;
            @Override public void run() {
                if (i >= times) { cancel(); return; }
                r.accept(i++);
            }
        }.runTaskTimer(plugin, 0, period);
    }
    private boolean valid(Player caster, Entity e) {
        if (!(e instanceof LivingEntity) || e.equals(caster) || e instanceof ArmorStand) return false;
        if (e instanceof Player other && (plugin.naked(other) || plugin.naked(caster))) return false;
        if (e instanceof Player mate && plugin.allied(caster, mate)) return false;
        return !(e instanceof Player p) || p.getGameMode() == GameMode.SURVIVAL || p.getGameMode() == GameMode.ADVENTURE;
    }
    private LivingEntity aim(Player p, double range) {
        RayTraceResult r = p.getWorld().rayTrace(p.getEyeLocation(), p.getEyeLocation().getDirection(), range,
            FluidCollisionMode.NEVER, true, 0.4, e -> valid(p, e) && !isClone(e));
        return r != null && r.getHitEntity() instanceof LivingEntity l ? l : null;
    }
    private List<LivingEntity> near(Player p, double r) {
        List<LivingEntity> out = new ArrayList<>();
        for (Entity e : p.getNearbyEntities(r, r, r))
            if (valid(p, e) && !isClone(e)) out.add((LivingEntity) e);
        return out;
    }
    private void hurt(LivingEntity t, double amount, Player from) {
        abilityHit = true;
        // 0 essence = 60% damage, 5 essence = full damage
        try { t.damage(amount * plugin.getConfig().getDouble("ability-damage", 1.25) * (0.6 + 0.08 * plugin.essence(from)), from); } finally { abilityHit = false; }
    }
    private void freeze(LivingEntity t, double seconds) {
        // After any freeze the target can't be frozen again for 10 seconds
        if (active(ccImmune, t)) return;
        set(ccImmune, t, seconds + 10);
        set(frozen, t, seconds);
        t.setVelocity(new Vector());
        if (t instanceof Mob m && !isClone(m)) {
            m.setAI(false);
            later((long) (seconds * 20), () -> m.setAI(true));
        }
    }
    private void place(Block b, Material m, int ticks) {
        if (temp.containsKey(b) || !(b.getType().isAir() || b.isReplaceable())) return;
        temp.put(b, b.getBlockData());
        b.setType(m, false);
        later(ticks, () -> restore(b));
    }
    private void restore(Block b) {
        var old = temp.remove(b);
        if (old != null) b.setBlockData(old, false);
    }
    private void modify(Player p, Attribute at, String id, double amount, AttributeModifier.Operation op) {
        AttributeInstance i = p.getAttribute(at);
        if (i == null) return;
        NamespacedKey key = new NamespacedKey(plugin, id);
        for (AttributeModifier m : new ArrayList<>(i.getModifiers()))
            if (m.getKey().equals(key)) i.removeModifier(m);
        if (amount != 0) i.addTransientModifier(new AttributeModifier(key, amount, op));
    }

    int cooldown(Element e, int slot) {
        return Math.max(10, plugin.getConfig().getInt("cooldowns." + e.name() + "_" + (slot + 1), e.abilities[slot].cooldown()));
    }

    void use(Player p, int slot) {
        if (p.getGameMode() == GameMode.SPECTATOR || p.isDead()) return;
        if (frozen(p)) { msg(p, "You are frozen"); return; }
        if (active(locked, p)) { msg(p, "Your abilities are disabled (EMP)"); return; }
        Element e = plugin.element(p);
        String key = p.getUniqueId() + e.name() + slot;
        if (e == Element.LIGHTNING && slot == 3 && active(flashUntil, p) && flashes.getOrDefault(p.getUniqueId(), 0) > 0) {
            flash(p);
            return;
        }
        long left = cooldowns.getOrDefault(key, 0L) - now();
        if (left > 0) { msg(p, e.abilities[slot].name() + ": " + (left / 1000 + 1) + "s"); return; }
        if (active(lastCast, p)) { msg(p, "Slow down"); return; }
        if (!cast(p, e, slot)) return;
        set(lastCast, p, 1.5);
        cooldowns.put(key, now() + cooldown(e, slot) * 1000L);
        msg(p, "Used " + e.abilities[slot].name());
        announce(p, e, slot);
    }

    /** Shows everyone nearby who used what. */
    private void announce(Player p, Element e, int slot) {
        String name = e.abilities[slot].name();
        // Hiding abilities stay quiet so they still work
        if (name.equals("Veil") || name.equals("Clone Dance")) return;
        Particle particle = switch (e) {
            case FIRE -> Particle.FLAME;
            case WATER -> Particle.SPLASH;
            case EARTH, METAL -> Particle.CRIT;
            case LIGHTNING -> Particle.ELECTRIC_SPARK;
            case WIND -> Particle.CLOUD;
            case ICE -> Particle.SNOWFLAKE;
            case NATURE -> Particle.HAPPY_VILLAGER;
            case SHADOW -> Particle.SQUID_INK;
            case VOID, SPACE -> Particle.REVERSE_PORTAL;
            case SOUND -> Particle.NOTE;
            case BLOOD -> Particle.DAMAGE_INDICATOR;
            case ILLUSION -> Particle.WITCH;
            default -> Particle.END_ROD;
        };
        p.swingMainHand();
        p.getWorld().playSound(p.getLocation(), Sound.BLOCK_BEACON_POWER_SELECT, 1.5f, 1.4f);
        // Expanding ring at the caster's feet
        repeat(2, 8, i -> {
            double radius = 0.6 + i * 0.35;
            for (int k = 0; k < 24; k++) {
                double angle = Math.PI * k / 12;
                p.getWorld().spawnParticle(particle,
                    p.getLocation().add(Math.cos(angle) * radius, 0.2, Math.sin(angle) * radius), 1, 0, 0, 0, 0);
            }
        });
        // Floating name above their head
        TextDisplay tag = p.getWorld().spawn(p.getLocation().add(0, 2.6, 0), TextDisplay.class, t -> {
            t.text(Component.text("§6§l" + name));
            t.setBillboard(Display.Billboard.CENTER);
            t.setPersistent(false);
        });
        displays.add(tag);
        repeat(1, 31, i -> {
            if (i == 30 || !p.isOnline() || p.isDead()) {
                tag.remove();
                displays.remove(tag);
            } else if (tag.isValid()) {
                Location above = p.getLocation().add(0, 2.6, 0);
                above.setYaw(0);
                above.setPitch(0);
                tag.teleport(above);
            }
        });
        for (Player other : p.getWorld().getPlayers())
            if (!other.equals(p) && !plugin.allied(p, other) && other.getLocation().distance(p.getLocation()) <= 30)
                msg(other, "⚠ " + p.getName() + " used " + name);
    }

    private LivingEntity need(Player p) {
        LivingEntity t = aim(p, 20);
        if (t == null) msg(p, "Aim at a target");
        return t;
    }

    /** Returns false if nothing happened, so no cooldown is charged. */
    private boolean cast(Player p, Element e, int s) {
        World w = p.getWorld();
        Location at = p.getLocation();
        Vector look = at.getDirection();
        LivingEntity t = null;
        boolean needsTarget = switch (e) {
            case FIRE -> s == 2;
            case WATER -> s >= 2;
            case LIGHTNING -> s <= 1;
            case BLOOD -> s >= 2;
            case ILLUSION -> s == 3;
            case SPACE -> s <= 2;
            case ICE -> s == 0;
            case NATURE -> s == 0;
            case SHADOW -> s == 0;
            case CONCORD -> s <= 2;
            case VOID -> s >= 2;
            case SOUND -> s == 0 || s == 3;
            case METAL -> s == 1 || s == 2;
            default -> false;
        };
        if (needsTarget && (t = need(p)) == null) return false;
        final LivingEntity tg = t;

        switch (e.name() + (s + 1)) {
            case "FIRE1" -> {
                LargeFireball f = p.launchProjectile(LargeFireball.class, look.clone().multiply(1.5));
                f.setYield(2.5f);
                f.setIsIncendiary(false);
                w.playSound(at, Sound.ENTITY_GHAST_SHOOT, 1, 1);
            }
            case "FIRE2" -> set(ignite, p, 10);
            case "FIRE3" -> {
                chain(p, tg, 30);
                pull(tg, at, 1.6);
                tg.setFireTicks(60);
            }
            case "FIRE4" -> {
                w.spawnParticle(Particle.END_ROD, at.clone().add(0, 1, 0), 200, 0, 0, 0, 0.5);
                w.playSound(at, Sound.ITEM_FIRECHARGE_USE, 2, 0.6f);
                near(p, 10).forEach(x -> fx(x, PotionEffectType.BLINDNESS, 3, 1));
            }
            case "WATER1" -> {
                Vector dir = look.clone().setY(0).normalize();
                Vector side = new Vector(-dir.getZ(), 0, dir.getX());
                Set<UUID> hit = new HashSet<>();
                repeat(2, 14, i -> {
                    Location c = at.clone().add(dir.clone().multiply(i + 1));
                    for (int x = -2; x <= 2; x++) {
                        Location q = c.clone().add(side.clone().multiply(x));
                        w.spawnParticle(Particle.SPLASH, q.clone().add(0, 1, 0), 30, 0.3, 0.8, 0.3);
                    }
                    for (Entity en : w.getNearbyEntities(c, 2.5, 2, 2.5))
                        if (valid(p, en)) {
                            en.setVelocity(dir.clone().multiply(0.8).setY(0.3));
                            if (hit.add(en.getUniqueId())) hurt((LivingEntity) en, 7, p);
                        }
                });
            }
            case "WATER2" -> set(soggy, p, 10);
            case "WATER3" -> {
                Block c = tg.getLocation().getBlock();
                for (int x = -1; x <= 1; x++)
                    for (int y = 0; y <= 2; y++)
                        for (int z = -1; z <= 1; z++) place(c.getRelative(x, y, z), Material.WATER, 80);
                fx(tg, PotionEffectType.SLOWNESS, 4, 4);
            }
            case "WATER4" -> {
                if (!(tg instanceof Player v) || !v.getInventory().contains(Material.WATER_BUCKET)) {
                    msg(p, "Target has no water bucket");
                    return false;
                }
                ItemStack[] items = v.getInventory().getContents();
                for (int i = 0; i < items.length; i++)
                    if (items[i] != null && items[i].getType() == Material.WATER_BUCKET) items[i] = new ItemStack(Material.BUCKET);
                v.getInventory().setContents(items);
                line(p, v, Particle.BUBBLE_POP);
            }
            case "EARTH1" -> {
                p.setVelocity(look.clone().multiply(0.5).setY(1.1));
                set(noFall, p, 6);
                new BukkitRunnable() {
                    int ticks;
                    @Override public void run() {
                        ticks++;
                        if (ticks == 10) p.setVelocity(new Vector(0, -1.8, 0));
                        if (!p.isOnline() || p.isDead() || ticks > 80) { cancel(); return; }
                        if (ticks > 10 && ((Entity) p).isOnGround()) {
                            explode(p, 3f);
                            near(p, 5).forEach(x -> hurt(x, 6, p));
                            cancel();
                        }
                    }
                }.runTaskTimer(plugin, 1, 1);
            }
            case "EARTH2" -> wall(p, Material.DIRT, Material.COBBLESTONE);
            case "EARTH3" -> {
                double d = stored.getOrDefault(p.getUniqueId(), 0.0);
                if (d < 4 || now() - storedAt.getOrDefault(p.getUniqueId(), 0L) > 1_800_000) {
                    msg(p, "Not enough stored damage");
                    return false;
                }
                stored.remove(p.getUniqueId());
                explode(p, 2f);
                near(p, 6).forEach(x -> {
                    hurt(x, Math.min(12, d * 0.4), p);
                    push(x, at, 1.8);
                });
            }
            case "EARTH4" -> {
                if (w.getEnvironment() != World.Environment.NORMAL) { msg(p, "Overworld only"); return false; }
                return locate(p);
            }
            case "LIGHTNING1" -> {
                w.strikeLightningEffect(tg.getLocation());
                hurt(tg, 9, p);
            }
            case "LIGHTNING2" -> {
                freeze(tg, 2);
                w.spawnParticle(Particle.ELECTRIC_SPARK, tg.getLocation().add(0, 1, 0), 60, 0.4, 0.8, 0.4);
            }
            case "LIGHTNING3" -> {
                w.playSound(at, Sound.BLOCK_BEACON_DEACTIVATE, 2, 1.5f);
                w.spawnParticle(Particle.ELECTRIC_SPARK, at.clone().add(0, 1, 0), 300, 3, 1, 3);
                for (LivingEntity x : near(p, 5))
                    if (x instanceof Player v && !active(ccImmune, v)) {
                        set(ccImmune, v, 18);
                        set(locked, v, 8);
                        String prefix = v.getUniqueId().toString();
                        cooldowns.replaceAll((k, end) -> k.startsWith(prefix) && end > now() ? end + 8000 : end);
                        msg(v, "Abilities disabled for 8s");
                    }
            }
            case "LIGHTNING4" -> {
                flashes.put(p.getUniqueId(), 4);
                set(flashUntil, p, 10);
                flash(p);
            }
            case "TIME1" -> fx(p, PotionEffectType.SPEED, 15, 3);
            case "TIME2" -> repeat(10, 10, i -> near(p, 3).forEach(this::drain));
            case "TIME3" -> near(p, 8).forEach(x -> {
                fx(x, PotionEffectType.SLOWNESS, 10, 2);
                fx(x, PotionEffectType.MINING_FATIGUE, 10, 2);
            });
            case "TIME4" -> {
                w.playSound(at, Sound.BLOCK_BELL_RESONATE, 2, 0.5f);
                near(p, 8).forEach(x -> freeze(x, 3));
            }
            case "WIND1" -> {
                p.setVelocity(look.clone().multiply(p.isGliding() ? 2.2 : 1.6));
                w.spawnParticle(Particle.CLOUD, at, 30, 0.3, 0.3, 0.3, 0.05);
            }
            case "WIND2" -> {
                w.spawnParticle(Particle.GUST, at, 20, 3, 1, 3);
                near(p, 6).forEach(x -> push(x, at, 2.0));
            }
            case "WIND3" -> {
                repeat(1, 160, i -> {
                    if (p.isOnline() && p.getCurrentInput().isJump() && !((Entity) p).isOnGround()) {
                        p.setVelocity(p.getVelocity().setY(0.02));
                        p.setFallDistance(0);
                    }
                });
            }
            case "WIND4" -> bolt(p, Particle.CLOUD, x -> {
                hurt(x, 5, p);
                damageArmor(x, 15);
            });
            case "BLOOD1" -> {
                Player v = null;
                long best = now() - 600_000;
                for (var h : hits.getOrDefault(p.getUniqueId(), Map.of()).entrySet()) {
                    Player c = Bukkit.getPlayer(h.getKey());
                    if (c != null && h.getValue() > best) { v = c; best = h.getValue(); }
                }
                if (v == null) { msg(p, "Nobody to track"); return false; }
                final Player prey = v;
                prey.sendMessage("§4Your blood is being tracked for 60 seconds!");
                repeat(20, 60, i -> {
                    if (!p.isOnline() || !prey.isOnline()) return;
                    Location l = prey.getLocation();
                    if (l.getWorld() != p.getWorld()) msg(p, prey.getName() + " is in " + l.getWorld().getName());
                    else {
                        p.setCompassTarget(l);
                        msg(p, prey.getName() + ": " + l.getBlockX() + " " + l.getBlockY() + " " + l.getBlockZ()
                            + " (" + (int) l.distance(p.getLocation()) + "m)");
                    }
                });
            }
            case "BLOOD2" -> {
                fx(p, PotionEffectType.RESISTANCE, 15, 2);
                reddenArmor(p);
            }
            case "BLOOD3" -> {
                if (!(tg instanceof Player v) || hearts.containsKey(v.getUniqueId()) || hearts.containsKey(p.getUniqueId())) {
                    msg(p, "Needs a player without a stolen heart");
                    return false;
                }
                var add = AttributeModifier.Operation.ADD_NUMBER;
                modify(v, Attribute.MAX_HEALTH, "stolen", -2, add);
                modify(p, Attribute.MAX_HEALTH, "stolen", 2, add);
                p.setHealth(Math.min(p.getHealth() + 2, p.getAttribute(Attribute.MAX_HEALTH).getValue()));
                Runnable[] undo = new Runnable[1];
                undo[0] = () -> {
                    if (!hearts.remove(p.getUniqueId(), undo[0])) return;
                    hearts.remove(v.getUniqueId());
                    modify(v, Attribute.MAX_HEALTH, "stolen", 0, add);
                    modify(p, Attribute.MAX_HEALTH, "stolen", 0, add);
                };
                hearts.put(p.getUniqueId(), undo[0]);
                hearts.put(v.getUniqueId(), undo[0]);
                chain(p, v, 40);
                later(1200, undo[0]);
            }
            case "BLOOD4" -> fx(tg, PotionEffectType.POISON, 10, 2);
            case "ILLUSION1" -> {
                LivingEntity enemy = aim(p, 20);
                spawnClone(p, at, !p.isSneaking(), enemy, 1200);
            }
            case "ILLUSION2" -> {
                fx(p, PotionEffectType.INVISIBILITY, 5, 1);
                for (int i = 0; i < 6; i++) {
                    double a = Math.PI * i / 3;
                    Clone c = spawnClone(p, at.clone().add(Math.cos(a) * 2, 0, Math.sin(a) * 2), false, null, 5);
                    c.hits = 4;
                }
            }
            case "ILLUSION3" -> {
                Clone best = null;
                for (Clone c : clones.values())
                    if (c.owner.equals(p.getUniqueId()) && c.entity.isValid() && c.entity.getWorld() == w
                            && c.entity.getLocation().distance(at) <= 500) best = c;
                if (best == null) { msg(p, "No clone within 500 blocks"); return false; }
                Location dest = best.entity.getLocation();
                move(best, at);
                p.teleport(dest);
            }
            case "ILLUSION4" -> fx(tg, PotionEffectType.DARKNESS, 6, 1);
            case "SPACE1" -> {
                if (tg instanceof Player v) set(noFall, v, 4);
                repeat(2, 30, i -> {
                    if (!p.isOnline() || tg.isDead() || tg.getWorld() != p.getWorld()) return;
                    Location goal = p.getEyeLocation().add(p.getEyeLocation().getDirection().multiply(5));
                    Vector v = goal.toVector().subtract(tg.getLocation().toVector()).multiply(0.3);
                    if (v.length() > 1) v.normalize();
                    tg.setVelocity(v);
                });
            }
            case "SPACE2" -> {
                tg.setVelocity(new Vector(0, 1.2, 0));
                later(16, () -> { if (!tg.isDead()) tg.setVelocity(new Vector(0, -2, 0)); });
            }
            case "SPACE3" -> { return domain(p, tg); }
            case "SPACE4" -> flight(p);
            case "ICE1" -> {
                line(p, tg, Particle.SNOWFLAKE);
                hurt(tg, 4, p);
                fx(tg, PotionEffectType.SLOWNESS, 4, 2);
                tg.setFreezeTicks(200);
            }
            case "ICE2" -> wall(p, Material.PACKED_ICE, Material.BLUE_ICE);
            case "ICE3" -> {
                w.spawnParticle(Particle.SNOWFLAKE, at, 300, 3, 1, 3);
                near(p, 5).forEach(x -> freeze(x, 2));
            }
            case "ICE4" -> fx(p, PotionEffectType.ABSORPTION, 15, 2);
            case "NATURE1" -> {
                freeze(tg, 3);
                w.spawnParticle(Particle.HAPPY_VILLAGER, tg.getLocation().add(0, 0.5, 0), 40, 0.5, 0.5, 0.5);
            }
            case "NATURE2" -> {
                fx(p, PotionEffectType.REGENERATION, 6, 2);
                for (Entity en : p.getNearbyEntities(5, 3, 5))
                    if (en instanceof Player v && plugin.allied(p, v)) fx(v, PotionEffectType.REGENERATION, 6, 2);
            }
            case "NATURE3" -> set(thorns, p, 8);
            case "NATURE4" -> near(p, 5).forEach(x -> {
                fx(x, PotionEffectType.POISON, 5, 1);
                fx(x, PotionEffectType.NAUSEA, 5, 1);
            });
            case "SHADOW1" -> {
                Location behind = tg.getLocation().subtract(tg.getLocation().getDirection().setY(0).normalize().multiply(1.5));
                if (!behind.getBlock().isPassable() || !behind.clone().add(0, 1, 0).getBlock().isPassable()) {
                    msg(p, "No room behind target");
                    return false;
                }
                p.teleport(behind);
            }
            case "SHADOW2" -> fx(p, PotionEffectType.INVISIBILITY, 6, 1);
            case "SHADOW3" -> set(wither, p, 10);
            case "SHADOW4" -> near(p, 7).forEach(x -> {
                fx(x, PotionEffectType.DARKNESS, 6, 1);
                fx(x, PotionEffectType.WEAKNESS, 6, 1);
            });
            case "CONCORD1" -> {
                UUID a = p.getUniqueId(), b = tg.getUniqueId();
                chains.put(a, b);
                chains.put(b, a);
                chain(p, tg, 200);
                later(200, () -> { chains.remove(a, b); chains.remove(b, a); });
            }
            case "CONCORD2" -> {
                Location there = tg.getLocation();
                pull(tg, at, 1.0);
                pull(p, there, 1.0);
            }
            case "CONCORD3" -> {
                if (!(tg instanceof Player v)) { msg(p, "Players only"); return false; }
                double mine = p.getAttribute(Attribute.MAX_HEALTH).getValue();
                double theirs = v.getAttribute(Attribute.MAX_HEALTH).getValue();
                double avg = (p.getHealth() / mine + v.getHealth() / theirs) / 2;
                p.setHealth(Math.max(1, avg * mine));
                v.setHealth(Math.max(1, avg * theirs));
            }
            case "CONCORD4" -> {
                for (PotionEffectType type : List.of(PotionEffectType.POISON, PotionEffectType.WITHER, PotionEffectType.SLOWNESS,
                        PotionEffectType.WEAKNESS, PotionEffectType.BLINDNESS, PotionEffectType.DARKNESS,
                        PotionEffectType.MINING_FATIGUE, PotionEffectType.NAUSEA))
                    p.removePotionEffect(type);
                p.setFireTicks(0);
            }
            case "VOID1" -> near(p, 8).forEach(x -> pull(x, at, 1.4));
            case "VOID2" -> {
                Location dest = at.clone();
                Vector step = look.clone().multiply(0.5);
                for (int i = 0; i < 16; i++) {
                    Location next = dest.clone().add(step);
                    if (!next.getBlock().isPassable() || !next.clone().add(0, 1, 0).getBlock().isPassable()) break;
                    dest = next;
                }
                w.spawnParticle(Particle.REVERSE_PORTAL, at.clone().add(0, 1, 0), 60, 0.3, 0.6, 0.3);
                p.teleport(dest);
                set(noFall, p, 4);
            }
            case "VOID3" -> fx(tg, PotionEffectType.LEVITATION, 3, 2);
            case "VOID4" -> {
                for (PotionEffect old : new ArrayList<>(tg.getActivePotionEffects()))
                    if (!HARMFUL.contains(old.getType())) tg.removePotionEffect(old.getType());
                line(p, tg, Particle.REVERSE_PORTAL);
            }
            case "SOUND1" -> {
                line(p, tg, Particle.SONIC_BOOM);
                w.playSound(at, Sound.ENTITY_WARDEN_SONIC_BOOM, 1, 1);
                hurt(tg, 8, p);
            }
            case "SOUND2" -> near(p, 25).forEach(x -> fx(x, PotionEffectType.GLOWING, 8, 1));
            case "SOUND3" -> {
                w.spawnParticle(Particle.GUST, at, 20, 3, 1, 3);
                near(p, 6).forEach(x -> { hurt(x, 4, p); push(x, at, 1.4); });
            }
            case "SOUND4" -> {
                if (!(tg instanceof Player v)) { msg(p, "Players only"); return false; }
                if (active(ccImmune, v)) { msg(p, "Target is immune right now"); return false; }
                set(ccImmune, v, 15);
                set(locked, v, 5);
                msg(v, "Abilities silenced for 5s");
            }
            case "METAL1" -> {
                fx(p, PotionEffectType.RESISTANCE, 8, 2);
                fx(p, PotionEffectType.SLOWNESS, 8, 1);
            }
            case "METAL2" -> {
                w.spawnParticle(Particle.BLOCK, tg.getLocation().add(0, 2, 0), 80, 0.3, 0.5, 0.3, Material.ANVIL.createBlockData());
                w.playSound(tg.getLocation(), Sound.BLOCK_ANVIL_LAND, 1, 1);
                hurt(tg, 8, p);
            }
            case "METAL3" -> {
                chain(p, tg, 20);
                pull(tg, at, 1.8);
            }
            case "METAL4" -> bolt(p, Particle.CRIT, x -> {
                hurt(x, 5, p);
                damageArmor(x, 10);
            });
            default -> { return false; }
        }
        return true;
    }

    // ---------- ability pieces ----------
    private void line(Player p, LivingEntity t, Particle particle) {
        Location from = p.getEyeLocation();
        Vector step = t.getLocation().add(0, 1, 0).toVector().subtract(from.toVector());
        int n = (int) (step.length() * 3) + 1;
        step.multiply(1.0 / n);
        for (int i = 0; i < n; i++) p.getWorld().spawnParticle(particle, from.add(step), 1, 0, 0, 0, 0);
    }
    private void pull(LivingEntity e, Location to, double power) {
        Vector v = to.toVector().subtract(e.getLocation().toVector());
        if (v.lengthSquared() > 0.01) e.setVelocity(v.normalize().multiply(power).setY(0.4));
    }
    private void push(LivingEntity e, Location from, double power) {
        Vector v = e.getLocation().toVector().subtract(from.toVector()).setY(0);
        if (v.lengthSquared() > 0.01) e.setVelocity(v.normalize().multiply(power).setY(0.5));
    }
    private void explode(Player p, float power) {
        set(blast, p, 0.5);
        p.getWorld().createExplosion(p.getLocation(), power, false, plugin.getConfig().getBoolean("ability-block-damage"), p);
    }
    private void flash(Player p) {
        flashes.merge(p.getUniqueId(), -1, Integer::sum);
        p.setVelocity(p.getLocation().getDirection().multiply(1.2).setY(0.2));
        p.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, p.getLocation(), 30, 0.3, 0.5, 0.3);
    }
    private void wall(Player p, Material a, Material b) {
        Vector f = p.getLocation().getDirection().setY(0).normalize();
        Vector side = new Vector(-f.getZ(), 0, f.getX());
        Location c = p.getLocation().add(f.multiply(2.5));
        for (int x = -3; x <= 3; x++)
            for (int y = 0; y < 3; y++)
                place(c.clone().add(side.clone().multiply(x)).add(0, y, 0).getBlock(), (x + y) % 2 == 0 ? a : b, 160);
    }
    private void bolt(Player p, Particle particle, Consumer<LivingEntity> onHit) {
        Location pos = p.getEyeLocation();
        Vector dir = pos.getDirection();
        new BukkitRunnable() {
            int ticks;
            @Override public void run() {
                for (int i = 0; i < 3; i++) {
                    pos.add(dir);
                    pos.getWorld().spawnParticle(particle, pos, 4, 0.1, 0.1, 0.1, 0);
                    for (Entity e : pos.getWorld().getNearbyEntities(pos, 0.6, 0.6, 0.6))
                        if (valid(p, e) && !isClone(e)) { onHit.accept((LivingEntity) e); cancel(); return; }
                    if (!pos.getBlock().isPassable()) { cancel(); return; }
                }
                if (++ticks > 12) cancel();
            }
        }.runTaskTimer(plugin, 0, 1);
    }
    private void damageArmor(LivingEntity e, int amount) {
        if (e.getEquipment() == null) return;
        ItemStack[] armor = e.getEquipment().getArmorContents();
        for (ItemStack it : armor)
            if (it != null && it.getItemMeta() instanceof Damageable d && it.getType().getMaxDurability() > 0) {
                d.setDamage(Math.min(it.getType().getMaxDurability() - 1, d.getDamage() + amount));
                it.setItemMeta(d);
            }
        e.getEquipment().setArmorContents(armor);
    }
    /** Shows red dyed armour to other players. Visual only: real gear is never changed. */
    private void reddenArmor(Player p) {
        Map<EquipmentSlot, ItemStack> red = new HashMap<>();
        red.put(EquipmentSlot.HEAD, dyed(Material.LEATHER_HELMET));
        red.put(EquipmentSlot.CHEST, dyed(Material.LEATHER_CHESTPLATE));
        red.put(EquipmentSlot.LEGS, dyed(Material.LEATHER_LEGGINGS));
        red.put(EquipmentSlot.FEET, dyed(Material.LEATHER_BOOTS));
        repeat(5, 61, i -> {
            if (!p.isOnline()) return;
            Map<EquipmentSlot, ItemStack> shown = red;
            if (i == 60) {
                shown = new HashMap<>();
                for (EquipmentSlot slot : red.keySet()) shown.put(slot, p.getInventory().getItem(slot));
            }
            for (Player viewer : p.getWorld().getPlayers())
                if (!viewer.equals(p)) viewer.sendEquipmentChange(p, shown);
        });
    }
    private static ItemStack dyed(Material m) {
        ItemStack item = new ItemStack(m);
        LeatherArmorMeta meta = (LeatherArmorMeta) item.getItemMeta();
        meta.setColor(Color.fromRGB(150, 0, 0));
        item.setItemMeta(meta);
        return item;
    }
    /** A chain of vanilla chain blocks stretched between two entities. */
    private void chain(LivingEntity from, LivingEntity to, int ticks) {
        List<BlockDisplay> links = new ArrayList<>();
        new BukkitRunnable() {
            int age;
            @Override public void run() {
                if (age >= ticks || !from.isValid() || !to.isValid() || from.isDead() || to.isDead()
                        || from.getWorld() != to.getWorld()) {
                    links.forEach(l -> { l.remove(); displays.remove(l); });
                    cancel();
                    return;
                }
                age += 2;
                Vector start = from.getLocation().add(0, 1, 0).toVector();
                Vector path = to.getLocation().add(0, 1, 0).toVector().subtract(start);
                double length = Math.min(30, path.length());
                if (length < 0.1) return;
                Vector dir = path.normalize();
                int count = (int) Math.ceil(length);
                float piece = (float) (length / count);
                Quaternionf turn = new Quaternionf().rotationTo(0, 1, 0,
                    (float) dir.getX(), (float) dir.getY(), (float) dir.getZ());
                Vector3f offset = turn.transform(new Vector3f(-0.5f, 0, -0.5f));
                while (links.size() > count) {
                    BlockDisplay extra = links.remove(links.size() - 1);
                    displays.remove(extra);
                    extra.remove();
                }
                for (int i = 0; i < count; i++) {
                    Vector at = start.clone().add(dir.clone().multiply(i * piece));
                    Location spot = new Location(from.getWorld(), at.getX(), at.getY(), at.getZ());
                    if (i >= links.size()) {
                        BlockDisplay d = from.getWorld().spawn(spot, BlockDisplay.class, b -> {
                            b.setBlock(Material.IRON_CHAIN.createBlockData());
                            b.setPersistent(false);
                        });
                        links.add(d);
                        displays.add(d);
                    } else links.get(i).teleport(spot);
                    links.get(i).setTransformation(new Transformation(offset, turn,
                        new Vector3f(1, piece, 1), new Quaternionf()));
                }
            }
        }.runTaskTimer(plugin, 0, 2);
    }
    private boolean locate(Player p) {
        Location best = null;
        String name = "";
        Map<String, Structure> wanted = Map.of("Trial Chamber", Structure.TRIAL_CHAMBERS, "Ancient City", Structure.ANCIENT_CITY,
            "Ocean Monument", Structure.MONUMENT, "Mansion", Structure.MANSION, "Stronghold", Structure.STRONGHOLD);
        for (var entry : wanted.entrySet()) {
            var r = p.getWorld().locateNearestStructure(p.getLocation(), entry.getValue(), 63, false);
            if (r == null) continue;
            Location l = r.getLocation();
            double d = Math.hypot(l.getX() - p.getLocation().getX(), l.getZ() - p.getLocation().getZ());
            if (d <= 1000 && (best == null || d < Math.hypot(best.getX() - p.getLocation().getX(), best.getZ() - p.getLocation().getZ()))) {
                best = l;
                name = entry.getKey();
            }
        }
        if (best == null) { p.sendMessage("§7No structure within 1000 blocks."); return false; }
        p.sendMessage("§a" + name + " at x " + best.getBlockX() + ", z " + best.getBlockZ());
        return true;
    }
    private void flight(Player p) {
        if (p.getAllowFlight()) return;
        p.setAllowFlight(true);
        p.setFlying(true);
        set(noFall, p, 14);
        Runnable[] end = new Runnable[1];
        end[0] = () -> {
            if (!flights.remove(p.getUniqueId(), end[0])) return;
            p.setFlying(false);
            p.setAllowFlight(false);
        };
        flights.put(p.getUniqueId(), end[0]);
        repeat(2, 80, i -> {
            if (!flights.containsKey(p.getUniqueId())) return;
            var ray = p.getWorld().rayTraceBlocks(p.getLocation(), new Vector(0, -1, 0), 6);
            if (ray == null && p.isFlying()) p.setVelocity(p.getVelocity().setY(-0.3));
        });
        later(160, end[0]);
    }
    private boolean domain(Player p, LivingEntity t) {
        if (!(t instanceof Player v) || inDomain(p) || inDomain(v)) { msg(p, "Needs a free player target"); return false; }
        World w = p.getWorld();
        int cx = p.getLocation().getBlockX(), cz = p.getLocation().getBlockZ(), y = w.getMaxHeight() - 20, r = 7;
        for (int x = -r; x <= r; x++)
            for (int z = -r; z <= r; z++)
                for (int h = 0; h <= 8; h++)
                    if (!w.getBlockAt(cx + x, y + h, cz + z).getType().isAir()) { msg(p, "No room for a domain here"); return false; }
        Domain d = new Domain();
        d.a = p;
        d.b = v;
        d.la = p.getLocation();
        d.lb = v.getLocation();
        for (int x = -r; x <= r; x++)
            for (int z = -r; z <= r; z++)
                for (int h = 0; h <= 8; h++) {
                    boolean edge = Math.abs(x) == r || Math.abs(z) == r || h == 8;
                    if (h != 0 && !edge) continue;
                    Block b = w.getBlockAt(cx + x, y + h, cz + z);
                    temp.put(b, b.getBlockData());
                    b.setType(h == 0 ? Material.CRYING_OBSIDIAN : Material.BARRIER, false);
                    d.blocks.add(b);
                }
        domains.put(p.getUniqueId(), d);
        domains.put(v.getUniqueId(), d);
        p.teleport(new Location(w, cx - 4.5, y + 1, cz + 0.5, -90, 0));
        v.teleport(new Location(w, cx + 5.5, y + 1, cz + 0.5, 90, 0));
        later(600, () -> end(d));
        return true;
    }
    private void end(Domain d) {
        if (d.ended) return;
        d.ended = true;
        domains.remove(d.a.getUniqueId());
        domains.remove(d.b.getUniqueId());
        if (!d.a.isDead()) d.a.teleport(d.la);
        if (!d.b.isDead()) d.b.teleport(d.lb);
        d.blocks.forEach(this::restore);
    }

    // ---------- clones ----------
    private Clone spawnClone(Player p, Location at, boolean attacks, LivingEntity enemy, int ticks) {
        Mannequin h = p.getWorld().spawn(at, Mannequin.class, z -> {
            z.setProfile(ResolvableProfile.resolvableProfile(p.getPlayerProfile()));
            z.setDescription(null);
            z.setImmovable(!attacks);
            z.setPersistent(false);
            z.setSilent(true);
            z.setCustomName(p.getName());
            z.setCustomNameVisible(true);
            var eq = z.getEquipment();
            eq.setArmorContents(p.getInventory().getArmorContents());
            eq.setItemInMainHand(p.getInventory().getItemInMainHand().clone());
        });
        Clone c = new Clone();
        c.owner = p.getUniqueId();
        c.entity = h;
        c.chunk = h.getLocation().getChunk();
        c.chunk.addPluginChunkTicket(plugin);
        clones.put(h.getUniqueId(), c);
        if (attacks && enemy != null) chase(c, enemy);
        later(ticks == 5 ? 100 : ticks, () -> remove(c));
        return c;
    }
    /** Mannequins have no AI, so walking and attacking are done here. */
    private void chase(Clone c, LivingEntity enemy) {
        new BukkitRunnable() {
            int ticks;
            @Override public void run() {
                LivingEntity e = c.entity;
                if (!e.isValid() || enemy.isDead() || !enemy.isValid() || enemy.getWorld() != e.getWorld()) { cancel(); return; }
                ticks++;
                if (frozen(e)) return;
                Vector to = enemy.getLocation().toVector().subtract(e.getLocation().toVector());
                double distance = to.length();
                if (distance > 32 || distance < 0.01) return;
                Location face = e.getLocation().setDirection(to);
                e.setRotation(face.getYaw(), face.getPitch());
                if (distance > 2.2) {
                    Vector step = to.clone().setY(0);
                    if (step.lengthSquared() < 0.01) return;
                    step.normalize().multiply(0.25);
                    double y = e.getVelocity().getY();
                    if (((Entity) e).isOnGround() && !e.getLocation().add(step.clone().multiply(3)).getBlock().isPassable()) y = 0.42;
                    e.setVelocity(step.setY(y));
                } else if (ticks % 15 == 0) {
                    e.swingMainHand();
                    enemy.damage(3, e);
                }
            }
        }.runTaskTimer(plugin, 1, 1);
    }
    private void move(Clone c, Location to) {
        Chunk old = c.chunk;
        c.entity.teleport(to);
        c.chunk = to.getChunk();
        c.chunk.addPluginChunkTicket(plugin);
        if (!old.equals(c.chunk)) release(old);
    }
    private void release(Chunk chunk) {
        if (clones.values().stream().noneMatch(c -> c.chunk.equals(chunk))) chunk.removePluginChunkTicket(plugin);
    }
    private void remove(Clone c) {
        if (clones.remove(c.entity.getUniqueId()) == null) return;
        c.entity.getWorld().spawnParticle(Particle.CLOUD, c.entity.getLocation().add(0, 1, 0), 20, 0.3, 0.5, 0.3, 0.02);
        c.entity.remove();
        release(c.chunk);
    }
    boolean isAbilityHit() { return abilityHit; }
    Player cloneOwner(Entity e) {
        Clone c = clones.get(e.getUniqueId());
        return c == null ? null : Bukkit.getPlayer(c.owner);
    }
    void animate(Player p, Element result) {
        Element[] all = Element.values();
        repeat(3, 17, i -> {
            if (!p.isOnline()) return;
            if (i < 16) {
                p.sendTitle("§7" + all[i % all.length].name(), "§8rolling...", 0, 10, 0);
                p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.7f, 0.6f + i * 0.08f);
                return;
            }
            p.sendTitle("§6§l" + result.name(), "§e" + result.passive, 5, 50, 10);
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1, 1);
            repeat(1, 30, t -> {
                double angle = t * 0.5;
                p.getWorld().spawnParticle(Particle.END_ROD,
                    p.getLocation().add(Math.cos(angle), t * 0.08, Math.sin(angle)), 2, 0, 0, 0, 0);
            });
        });
    }
    void hitClone(LivingEntity e) {
        Clone c = clones.get(e.getUniqueId());
        if (c != null && ++c.hits >= 5) remove(c);
    }

    // ---------- reactions ----------
    /** Makes sure a share of each ability's damage gets through armour and Protection. */
    @SuppressWarnings("deprecation")
    void pierce(EntityDamageEvent e, LivingEntity victim) {
        if (!abilityHit) return;
        double share = plugin.getConfig().getDouble("armor-pierce", 0.5);
        var resistance = victim.getPotionEffect(PotionEffectType.RESISTANCE);
        if (resistance != null) share *= Math.max(0, 1 - 0.2 * (resistance.getAmplifier() + 1));
        double wanted = e.getDamage() * share;
        // Damage soaked by absorption hearts still counts as having landed
        double landed = e.getFinalDamage();
        if (e.isApplicable(EntityDamageEvent.DamageModifier.ABSORPTION))
            landed -= e.getDamage(EntityDamageEvent.DamageModifier.ABSORPTION);
        if (landed > 0 && landed < wanted) e.setDamage(e.getDamage() * wanted / landed);
    }

    void onDamaged(LivingEntity victim, Entity source, double amount) {
        UUID id = victim.getUniqueId();
        if (victim instanceof Player p) {
            if (plugin.element(p) == Element.EARTH) {
                if (now() - storedAt.getOrDefault(id, 0L) > 1_800_000) stored.remove(id);
                stored.merge(id, amount, (a, b) -> Math.min(30, a + b));
                storedAt.put(id, now());
            }
            if (active(thorns, p) && source instanceof LivingEntity l && !abilityHit && !l.equals(p))
                later(1, () -> hurt(l, amount * 0.3, p));
        }
        if (source instanceof Player a && victim instanceof Player)
            hits.computeIfAbsent(a.getUniqueId(), k -> new HashMap<>()).put(id, now());
        UUID linked = chains.get(id);
        if (linked != null && Bukkit.getEntity(linked) instanceof LivingEntity other && !other.isDead())
            other.setHealth(Math.max(1, other.getHealth() - amount));
    }

    void onMelee(Player p, LivingEntity v) {
        if (invis.remove(p.getUniqueId())) {
            p.removePotionEffect(PotionEffectType.INVISIBILITY);
            set(revealed, p, 10);
        }
        if (abilityHit || (v instanceof Player mate && plugin.allied(p, mate))) return;
        UUID id = p.getUniqueId();
        if (active(ignite, p)) {
            ignite.remove(id);
            v.setFireTicks(300);
            // 4 health (2 hearts) over 15s, direct so armour and fire resistance don't apply
            repeat(75, 5, i -> {
                if (i == 0 || v.isDead()) return;
                v.setHealth(Math.max(1, v.getHealth() - 1));
                v.getWorld().spawnParticle(Particle.FLAME, v.getLocation().add(0, 1, 0), 15, 0.3, 0.5, 0.3, 0.02);
            });
        }
        if (active(soggy, p)) {
            soggy.remove(id);
            fx(v, PotionEffectType.SLOWNESS, 5, 4);
            repeat(5, 20, i -> v.getWorld().spawnParticle(Particle.SPLASH, v.getLocation().add(0, 1, 0), 15, 0.3, 0.5, 0.3));
        }
        if (active(wither, p)) {
            wither.remove(id);
            fx(v, PotionEffectType.WITHER, 5, 2);
        }
        if (plugin.element(p) == Element.LIGHTNING && p.getInventory().getItemInMainHand().getType().name().endsWith("_SWORD")
                && Math.random() < 0.10) {
            v.getWorld().strikeLightningEffect(v.getLocation());
            later(11, () -> { if (!v.isDead()) hurt(v, 3, p); });
        }
    }

    boolean filterEffect(Player p, PotionEffect e) {
        if (applying.contains(p.getUniqueId())) return false;
        Element el = plugin.element(p);
        PotionEffectType t = e.getType();
        if (el == Element.ILLUSION && (t.equals(PotionEffectType.BLINDNESS) || t.equals(PotionEffectType.DARKNESS)
                || t.equals(PotionEffectType.NAUSEA))) return true;
        if (el == Element.TIME && HARMFUL.contains(t) && !e.isInfinite() && e.getDuration() > 4) {
            later(1, () -> reapply(p, e, e.getDuration() / 4));
            return true;
        }
        return false;
    }
    private void reapply(LivingEntity x, PotionEffect e, int duration) {
        applying.add(x.getUniqueId());
        x.addPotionEffect(new PotionEffect(e.getType(), duration, e.getAmplifier()));
        applying.remove(x.getUniqueId());
    }
    private void drain(LivingEntity x) {
        for (PotionEffect e : new ArrayList<>(x.getActivePotionEffects())) {
            if (e.isInfinite() || HARMFUL.contains(e.getType())) continue;
            x.removePotionEffect(e.getType());
            if (e.getDuration() > 100) reapply(x, e, e.getDuration() - 100);
        }
    }

    void toggleInvis(Player p) {
        if (plugin.element(p) != Element.ILLUSION) { msg(p, "Illusion only"); return; }
        if (invis.remove(p.getUniqueId())) p.removePotionEffect(PotionEffectType.INVISIBILITY);
        else if (active(revealed, p)) msg(p, "You were revealed, wait a moment");
        else invis.add(p.getUniqueId());
    }

    void tickPassives() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            Element e = plugin.element(p);
            var scalar = AttributeModifier.Operation.ADD_SCALAR;
            modify(p, Attribute.BLOCK_BREAK_SPEED, "earth",
                e == Element.EARTH && p.getWorld().getEnvironment() == World.Environment.NORMAL ? 0.5 : 0, scalar);
            modify(p, Attribute.WATER_MOVEMENT_EFFICIENCY, "time", e == Element.TIME ? 0.75 : 0,
                AttributeModifier.Operation.ADD_NUMBER);
            modify(p, Attribute.KNOCKBACK_RESISTANCE, "metal", e == Element.METAL ? 0.5 : 0,
                AttributeModifier.Operation.ADD_NUMBER);
            switch (e) {
                case FIRE -> passive(p, PotionEffectType.FIRE_RESISTANCE, 1);
                case WATER -> {
                    passive(p, PotionEffectType.WATER_BREATHING, 1);
                    if (p.isInWater()) passive(p, PotionEffectType.SPEED, 3);
                }
                case WIND -> passive(p, PotionEffectType.SPEED, 2);
                case BLOOD -> {
                    passive(p, PotionEffectType.STRENGTH, 1);
                    if (p.getHealth() < 6) passive(p, PotionEffectType.RESISTANCE, 1);
                }
                case ILLUSION -> { if (invis.contains(p.getUniqueId())) passive(p, PotionEffectType.INVISIBILITY, 1); }
                case ICE -> {
                    if (p.getLocation().subtract(0, 0.2, 0).getBlock().getType().name().contains("ICE"))
                        passive(p, PotionEffectType.SPEED, 2);
                }
                case NATURE -> {
                    if (p.getLocation().subtract(0, 0.2, 0).getBlock().getType() == Material.GRASS_BLOCK
                            && Bukkit.getCurrentTick() % 100 < 10)
                        p.setHealth(Math.min(p.getAttribute(Attribute.MAX_HEALTH).getValue(), p.getHealth() + 1));
                }
                case SHADOW -> {
                    p.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, 260, 0, true, false));
                    if (p.getWorld().getTime() > 13000) passive(p, PotionEffectType.SPEED, 1);
                }
                case SOUND -> {
                    for (Entity en : p.getNearbyEntities(12, 6, 12))
                        if (en instanceof Player v && v.isSneaking() && valid(p, v))
                            v.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 30, 0, true, false));
                }
                default -> {}
            }
        }
    }
    private void passive(Player p, PotionEffectType t, int level) {
        p.addPotionEffect(new PotionEffect(t, 30, level - 1, true, false));
    }

    void clear(Player p) {
        UUID id = p.getUniqueId();
        Domain d = domains.get(id);
        if (d != null) end(d);
        Runnable r = hearts.get(id);
        if (r != null) r.run();
        Runnable f = flights.get(id);
        if (f != null) f.run();
        for (Clone c : new ArrayList<>(clones.values()))
            if (c.owner.equals(id)) remove(c);
        UUID other = chains.remove(id);
        if (other != null) chains.remove(other);
        if (invis.remove(id)) p.removePotionEffect(PotionEffectType.INVISIBILITY);
        for (var m : List.of(frozen, ignite, soggy, wither, thorns, flashUntil)) m.remove(id);
        stored.remove(id);
    }

    void shutdown() {
        Bukkit.getOnlinePlayers().forEach(this::clear);
        displays.forEach(Entity::remove);
        for (Clone c : new ArrayList<>(clones.values())) remove(c);
        for (Block b : new ArrayList<>(temp.keySet())) restore(b);
    }
}
