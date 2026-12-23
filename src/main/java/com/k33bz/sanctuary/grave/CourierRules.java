package com.k33bz.sanctuary.grave;

/**
 * Pure decisions about the Gravekeeper's allay couriers (no Minecraft types; tested in
 * {@code CourierRulesTest}): which graves may be summoned, and whether the grave a courier was paid
 * for is still there to be moved when it arrives.
 */
public final class CourierRules {
    private CourierRules() {
    }

    /** Where a grave lies and who keeps it. */
    public record Spot(String dim, double x, double y, double z,
                       boolean inGraveyard, boolean heldByKeeper, String yardAnchor) {
        /** Already with the keeper of {@code anchorId}: resting in his yard or in his hold. */
        public boolean isWith(String anchorId) {
            return (inGraveyard || heldByKeeper) && anchorId.equals(yardAnchor);
        }
    }

    /**
     * May the courier still lay the grave down? Only the very grave that was paid for: loot inside,
     * and lying where it lay at payment. A grave claimed, robbed, or moved by drift, eviction or a
     * resize in the meantime is left alone (the fee goes back).
     */
    public static boolean deliverable(Spot paidFor, Spot now, boolean looted, boolean empty) {
        return !looted && !empty && paidFor.equals(now);
    }
}
