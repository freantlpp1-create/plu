package me.elements;

import org.bukkit.Material;

public enum Element {
    FIRE(Material.BLAZE_POWDER, "Permanent Fire Resistance",
        a("Fireball", 20, "Large fireball"), a("Ignition", 45, "Next hit burns 2 hearts over 15s, ignores fire resistance"),
        a("Inferno Chains", 30, "Pull the player you aim at"), a("Solar Flare", 60, "Blind nearby enemies 3s")),
    WATER(Material.HEART_OF_THE_SEA, "Water Breathing and Speed III in water",
        a("Tsunami", 45, "Wave that pushes and damages"), a("Soggy", 30, "Next hit slows"),
        a("Water Prison", 60, "Trap a target in water 4s"), a("Suction", 90, "Empty the target's water buckets")),
    EARTH(Material.MOSSY_COBBLESTONE, "Mine 50% faster in the Overworld",
        a("Ground Slam", 45, "Leap and slam"), a("Earth Wall", 30, "Temporary wall"),
        a("Repel", 60, "Release damage you stored"), a("Connections", 1800, "Locate a structure within 1000 blocks")),
    LIGHTNING(Material.LIGHTNING_ROD, "10% chance of a weak strike on sword hit",
        a("Thunderstrike", 45, "Strike your target"), a("Electric Discharge", 60, "Freeze target 2s"),
        a("EMP", 120, "Lock abilities within 5 blocks for 8s"), a("Flash", 40, "4 dashes")),
    TIME(Material.CLOCK, "Harmful effects last 75% less, little water drag",
        a("Accelerate", 60, "Speed III 15s"), a("Drainer", 60, "Enemy effects drain 10x for 5s"),
        a("Slow Down", 45, "Slowness and Mining Fatigue 10s"), a("Time Stop", 180, "Freeze nearby players 3s")),
    WIND(Material.FEATHER, "Speed II, no fall damage",
        a("Dash", 20, "Dash forward, works with elytra"), a("Windy", 30, "Push enemies away"),
        a("Float", 45, "Hold jump to float for 8s"), a("Air Bullet", 25, "Damages player and armor")),
    BLOOD(Material.REDSTONE, "Strength I, Resistance I under 3 hearts",
        a("Blood Tracking", 120, "Track someone you hit in the last 10 min"), a("Blood Armor", 90, "Resistance II 15s, red armor"),
        a("Heart Steal", 150, "Take 1 max heart for 60s"), a("Bad Blood", 60, "Poison II 10s")),
    ILLUSION(Material.ENDER_EYE, "Immune to vision effects, /invis toggle",
        a("Clone", 45, "Attacking clone (sneak: still clone)"), a("Clone Dance", 90, "Decoys and 5s invisibility"),
        a("Watcher", 30, "Swap places with a clone within 500 blocks"), a("Darkness", 45, "Darkness on target")),
    SPACE(Material.ENDER_PEARL, "10% dodge, 20% under 3 hearts",
        a("Grab", 45, "Hold a target where you look for 3s"), a("Pressure", 30, "Launch up then slam down"),
        a("Domain", 240, "30s 1v1 arena"), a("Flight", 75, "Hover up to 5 blocks for 8s")),
    ICE(Material.BLUE_ICE, "Immune to freezing, Speed II on ice",
        a("Frost Bolt", 20, "Damage and slow"), a("Glacier Wall", 30, "Temporary ice wall"),
        a("Frost Nova", 45, "Freeze nearby enemies 2s"), a("Snow Armor", 60, "4 absorption hearts 15s")),
    NATURE(Material.FLOWERING_AZALEA, "Slow regeneration on grass",
        a("Vine Snare", 40, "Root a target 3s"), a("Bloom", 60, "Regeneration II for you and allies"),
        a("Thorns", 60, "Reflect 30% damage for 8s"), a("Spore Cloud", 45, "Poison and nausea nearby")),
    SHADOW(Material.ECHO_SHARD, "Night Vision, Speed I at night",
        a("Shadow Step", 30, "Appear behind a target"), a("Veil", 60, "Invisible 6s"),
        a("Wither Touch", 45, "Next hit withers"), a("Eclipse", 90, "Darkness and weakness nearby")),
    VOID(Material.OBSIDIAN, "No ender pearl damage",
        a("Void Pull", 45, "Drag enemies toward you"), a("Blink", 25, "Teleport up to 8 blocks forward"),
        a("Rift", 45, "Levitate a target"), a("Nullify", 60, "Strip a target's buffs")),
    SOUND(Material.NOTE_BLOCK, "Sneaking enemies nearby glow",
        a("Sonic Boom", 30, "Ranged blast"), a("Echo Locate", 45, "Reveal nearby enemies 8s"),
        a("Shockwave", 30, "Damage and push"), a("Silence", 90, "Lock a target's abilities 5s")),
    METAL(Material.IRON_BLOCK, "Half knockback",
        a("Iron Skin", 60, "Resistance II, but slowed, 8s"), a("Anvil Drop", 45, "Drop weight on a target"),
        a("Magnet", 30, "Yank a target in"), a("Shrapnel", 25, "Damages player and armor")),
    CONCORD(Material.NETHER_STAR, "Exclusive: operators assign it",
        a("Chain", 180, "You and target share damage 10s"), a("Tether", 30, "Pull you and target together"),
        a("Equalize", 180, "Average your health with the target"), a("Harmony", 90, "Clear your harmful effects"));

    public record Ability(String name, int cooldown, String description) {}

    public final Material icon;
    public final String passive;
    public final Ability[] abilities;

    Element(Material icon, String passive, Ability... abilities) {
        this.icon = icon;
        this.passive = passive;
        this.abilities = abilities;
    }

    private static Ability a(String n, int cd, String d) { return new Ability(n, cd, d); }
}
