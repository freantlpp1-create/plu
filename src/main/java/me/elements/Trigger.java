package me.elements;

public enum Trigger {
    F("Swap hands key (F)"), SNEAK_F("Sneak + F"), SNEAK_Q("Sneak + Drop (Q)"),
    SNEAK_LEFT("Sneak + Left click"), SNEAK_RIGHT("Sneak + Right click (holding an item)"),
    DOUBLE_SNEAK("Double tap Sneak"), NONE("Unbound (use /ability)");

    public final String label;
    Trigger(String label) { this.label = label; }
}
