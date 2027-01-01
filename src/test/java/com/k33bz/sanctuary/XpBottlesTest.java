package com.k33bz.sanctuary;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The value that matters for a charged bottle is the XP inside it: what goes in must be what is read
 * back and what is paid out, through a top-up, a copy and a rename.
 */
class XpBottlesTest {

    @BeforeAll
    static void bootstrap() {
        McBootstrap.ensure();
    }

    @Test
    void aChargedBottleHoldsExactlyWhatWasPutIn() {
        ItemStack bottle = XpBottles.create(1234);
        assertTrue(bottle.is(Items.EXPERIENCE_BOTTLE), "still a vanilla bottle, so it throws and dispenses");
        assertEquals(1234, XpBottles.stored(bottle));
        assertTrue(XpBottles.isCharged(bottle));
        assertEquals(1, bottle.getMaxStackSize(), "charged bottles do not stack");
    }

    @Test
    void aBrokenChargedBottlePaysOutItsStoredPointsNotVanillasRoll() {
        assertEquals(30970, XpBottles.releaseAmount(XpBottles.create(30970), 7));
        assertEquals(1, XpBottles.releaseAmount(XpBottles.create(1), 11));
    }

    @Test
    void aPlainBottleHoldsNothingAndKeepsVanillasRoll() {
        ItemStack plain = new ItemStack(Items.EXPERIENCE_BOTTLE);
        assertEquals(0, XpBottles.stored(plain));
        assertFalse(XpBottles.isCharged(plain));
        assertEquals(7, XpBottles.releaseAmount(plain, 7));
        assertTrue(plain.getMaxStackSize() > 1, "plain bottles still stack");
    }

    @Test
    void aTopUpReplacesTheTotal() {
        ItemStack bottle = XpBottles.create(500);
        XpBottles.write(bottle, 750);
        assertEquals(750, XpBottles.stored(bottle));
        assertEquals(750, XpBottles.releaseAmount(bottle, 7));
    }

    @Test
    void aRenameOrACopyKeepsThePoints() {
        ItemStack bottle = XpBottles.create(900);
        bottle.set(DataComponents.CUSTOM_NAME, Component.literal("savings"));
        assertEquals(900, XpBottles.stored(bottle));
        assertEquals(900, XpBottles.stored(bottle.copy()));
    }

    @Test
    void theTagOnAnotherItemCountsForNothing() {
        ItemStack glass = new ItemStack(Items.GLASS_BOTTLE);
        CustomData.update(DataComponents.CUSTOM_DATA, glass, tag -> tag.putInt(XpBottles.KEY, 500));
        assertEquals(0, XpBottles.stored(glass));
        assertEquals(7, XpBottles.releaseAmount(glass, 7));
    }

    @Test
    void aNegativeTagIsNotADebt() {
        ItemStack bottle = new ItemStack(Items.EXPERIENCE_BOTTLE);
        CustomData.update(DataComponents.CUSTOM_DATA, bottle, tag -> tag.putInt(XpBottles.KEY, -40));
        assertEquals(0, XpBottles.stored(bottle));
        assertEquals(7, XpBottles.releaseAmount(bottle, 7));
    }
}
