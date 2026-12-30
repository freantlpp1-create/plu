package me.elements;

public enum Trigger {
    F("Swap hands key (F)"), SNEAK_F("Sneak + F"), SNEAK_Q("Sneak + Drop (Q)"),
    SNEAK_LEFT("Sneak + Left click"), SNEAK_RIGHT("Sneak + Right click (holding an item)"),
    DOUBLE_SNEAK("Double tap Sneak"),
    SLOT1("Sneak + hotbar 1"), SLOT2("Sneak + hotbar 2"), SLOT3("Sneak + hotbar 3"),
    SLOT4("Sneak + hotbar 4"), SLOT5("Sneak + hotbar 5"), SLOT6("Sneak + hotbar 6"),
    SLOT7("Sneak + hotbar 7"), SLOT8("Sneak + hotbar 8"), SLOT9("Sneak + hotbar 9"),
    NONE("Unbound (use /ability)");

    public final String label;
    Trigger(String label) { this.label = label; }
}
