package com.k33bz.sanctuary;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;

/**
 * The blocks XP orbs pass through as if they were air: the {@code xpPassThrough} config section,
 * resolved to blocks ({@link XpPassRules} holds the rules). The collision mixins ask
 * {@link #passes} on every block an orb touches, so the answer is a ready-made set.
 *
 * <p>The set is rebuilt when the server has started, when datapacks reload (tags can change),
 * when the config is reloaded and when a switch is flipped. Before the first build it is empty
 * and orbs behave as in vanilla.
 */
public final class XpPassThrough {

    private XpPassThrough() {
    }

    private static volatile Set<Block> active = Set.of();

    private static final XpPassRules.Lookup GAME = new XpPassRules.Lookup() {
        @Override
        public boolean isBlock(String id) {
            Identifier key = Identifier.tryParse(id);
            return key != null && BuiltInRegistries.BLOCK.containsKey(key);
        }

        @Override
        public Collection<String> tag(String id) {
            List<String> out = new ArrayList<>();
            Identifier key = Identifier.tryParse(id);
            if (key != null) {
                for (Holder<Block> holder : BuiltInRegistries.BLOCK.getTagOrEmpty(TagKey.create(Registries.BLOCK, key))) {
                    out.add(BuiltInRegistries.BLOCK.getKey(holder.value()).toString());
                }
            }
            return out;
        }
    };

    /** Does an XP orb pass through this block? */
    public static boolean passes(Block block) {
        return active.contains(block);
    }

    /** Is there any block at all that orbs pass through? */
    public static boolean any() {
        return !active.isEmpty();
    }

    /** Rebuild the set from the config as it is now. */
    public static void refresh() {
        SanctuaryConfig cfg = Sanctuary.CONFIG;
        List<XpPassRules.Group> groups = new ArrayList<>();
        List<String> on = new ArrayList<>();
        if (cfg != null && cfg.xpPassThrough != null) {
            for (Map.Entry<String, SanctuaryConfig.XpPassGroup> e : cfg.xpPassThrough.entrySet()) {
                SanctuaryConfig.XpPassGroup g = e.getValue();
                if (g == null) {
                    continue;
                }
                groups.add(new XpPassRules.Group(e.getKey(), g.enabled, g.blocks, g.except));
                if (g.enabled) {
                    on.add(e.getKey());
                }
            }
        }
        XpPassRules.Resolved resolved = XpPassRules.resolve(groups, GAME);
        Set<Block> next = new HashSet<>();
        for (String id : resolved.blocks()) {
            BuiltInRegistries.BLOCK.getOptional(Identifier.parse(id)).ifPresent(next::add);
        }
        active = Set.copyOf(next);
        for (String problem : resolved.problems()) {
            Sanctuary.LOGGER.warn("[sanctuary] xpPassThrough.{}", problem);
        }
        Sanctuary.LOGGER.info("[sanctuary] xpPassThrough: XP orbs pass through {} block(s) ({})",
                next.size(), on.isEmpty() ? "every entry is off" : String.join(", ", on));
    }

    /** The server stopped: back to vanilla until the next one has started. */
    public static void clear() {
        active = Set.of();
    }

    /** Is the named entry there and switched on? */
    public static boolean enabled(String name) {
        SanctuaryConfig cfg = Sanctuary.CONFIG;
        SanctuaryConfig.XpPassGroup g = cfg == null || cfg.xpPassThrough == null ? null : cfg.xpPassThrough.get(name);
        return g != null && g.enabled;
    }

    /** Flip one entry's switch and rebuild. A shipped entry the file no longer has comes back as shipped. */
    public static void setEnabled(String name, boolean enabled) {
        SanctuaryConfig cfg = Sanctuary.CONFIG;
        if (cfg == null) {
            return;
        }
        if (cfg.xpPassThrough == null) {
            cfg.xpPassThrough = new java.util.LinkedHashMap<>();
        }
        SanctuaryConfig.XpPassGroup g = cfg.xpPassThrough.get(name);
        if (g == null) {
            g = SanctuaryConfig.defaultXpPassThrough().getOrDefault(name, new SanctuaryConfig.XpPassGroup());
            cfg.xpPassThrough.put(name, g);
        }
        g.enabled = enabled;
        refresh();
    }
}
