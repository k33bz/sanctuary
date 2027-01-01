package com.k33bz.sanctuary;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;

/**
 * Boots Minecraft far enough for a test to build an {@code ItemStack}. Once per JVM: every
 * item-touching test class calls {@link #ensure()} from its {@code @BeforeAll}.
 */
public final class McBootstrap {

    private static boolean done;

    private McBootstrap() {
    }

    public static synchronized void ensure() {
        if (done) {
            return;
        }
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        // In a plain JUnit run the registry-load step that binds each item's components onto its
        // registry holder never fires, so a fresh ItemStack throws "Components not bound yet".
        // Drive that step ourselves: build the pending component sets against a full registry
        // lookup and apply them (exactly what the server does after a registry reload).
        // 26.3 split the old createLookup() into the world registries and the reloadable ones layered
        // on top; item components can reference either, so build against the combined lookup.
        var provider = net.minecraft.data.registries.VanillaRegistries.createReloadableLookup(
                net.minecraft.data.registries.VanillaRegistries.createWorldLookup());
        for (var pending : net.minecraft.core.registries.BuiltInRegistries.DATA_COMPONENT_INITIALIZERS
                .build(provider)) {
            pending.apply();
        }
        done = true;
    }
}
