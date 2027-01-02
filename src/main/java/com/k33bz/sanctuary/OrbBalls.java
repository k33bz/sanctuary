package com.k33bz.sanctuary;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The ball on a big XP orb. The client cannot draw an orb any bigger than its top sprite, so an orb that
 * holds more wears an {@code item_display} as a passenger, scaled by {@link OrbBallLogic}. Riding makes
 * the client move the ball with the orb it draws, which a teleported display would not match: the server
 * only sends an orb's position once a second.
 *
 * <p>Cosmetic only. The orb, what it pays and who can collect it are untouched. A ball is saved with its
 * orb, and one found without a live orb is removed on the next tick.
 */
public final class OrbBalls {

    /** Ticks between looks at the orbs: a merge shows on the ball within this long. */
    private static final int SWEEP_TICKS = 5;
    /** How far a ball looks for the orb that absorbed its own: orbs merge when their boxes are within 0.5. */
    private static final double HAND_OVER_REACH = 1.5;

    private static final Set<ExperienceOrb> ORBS = Collections.newSetFromMap(new IdentityHashMap<>());
    private static final Set<Entity> BALLS = Collections.newSetFromMap(new IdentityHashMap<>());
    /** How each ball was last drawn. A ball loaded from disk is not in it yet, so it is drawn once more. */
    private static final Map<Entity, Look> DRAWN = new IdentityHashMap<>();
    private static int sweepCounter;
    private static Boolean clumps;
    private static boolean warned;

    private OrbBalls() {
    }

    /** Every orb and every ball that enters a world is remembered here, including those read from disk. */
    public static void onLoad(Entity entity) {
        if (entity instanceof ExperienceOrb orb) {
            ORBS.add(orb);
        } else if (isBall(entity)) {
            BALLS.add(entity);
        }
    }

    public static void clear() {
        ORBS.clear();
        BALLS.clear();
        DRAWN.clear();
    }

    public static void tick(MinecraftServer server) {
        SanctuaryConfig cfg = Sanctuary.CONFIG;
        boolean on = cfg != null && cfg.bigOrbBallEnabled;
        // Every tick: a ball whose orb was collected, merged away or expired must not outlive it.
        if (!BALLS.isEmpty()) {
            BALLS.removeIf(ball -> {
                if (!ball.isRemoved()) {
                    if (on && ball.getVehicle() instanceof ExperienceOrb orb && !orb.isRemoved()) {
                        return false;
                    }
                    if (on && handOver(server, ball, cfg)) {
                        return false;
                    }
                    ball.discard();
                }
                DRAWN.remove(ball);
                return true;
            });
        }
        if (++sweepCounter < SWEEP_TICKS) {
            return;
        }
        sweepCounter = 0;
        if (ORBS.isEmpty()) {
            return;
        }
        // Summoning a ball loads an entity, which calls onLoad: act only after the walk over ORBS.
        List<ExperienceOrb> due = null;
        for (Iterator<ExperienceOrb> it = ORBS.iterator(); it.hasNext();) {
            ExperienceOrb orb = it.next();
            if (orb.isRemoved()) {
                it.remove();
                continue;
            }
            if (!on) {
                continue;
            }
            Entity ball = ballOf(orb);
            Look want = wanted(orb, cfg);
            if (ball == null ? want.steps() != 0 : !want.equals(DRAWN.get(ball))) {
                if (due == null) {
                    due = new ArrayList<>();
                }
                due.add(orb);
            }
        }
        if (due != null) {
            for (ExperienceOrb orb : due) {
                redraw(server, orb, cfg);
            }
        }
    }

    /**
     * A merge removes one of the two orbs, and it is often the older one, the one wearing the ball: an
     * orb looks for others on its first tick. Rather than that ball vanishing and a new one appearing a
     * moment later, it moves to the nearest orb that now needs one and swells there.
     */
    private static boolean handOver(MinecraftServer server, Entity ball, SanctuaryConfig cfg) {
        ExperienceOrb heir = null;
        double nearest = Double.MAX_VALUE;
        for (ExperienceOrb orb : ball.level().getEntitiesOfClass(ExperienceOrb.class,
                ball.getBoundingBox().inflate(HAND_OVER_REACH))) {
            if (orb.isRemoved() || ballOf(orb) != null || wanted(orb, cfg).steps() == 0) {
                continue;
            }
            double distance = orb.distanceToSqr(ball);
            if (distance < nearest) {
                nearest = distance;
                heir = orb;
            }
        }
        if (heir == null || !ball.startRiding(heir, true, false)) {
            return false;
        }
        Look want = wanted(heir, cfg);
        run(server, OrbBallLogic.resize(ball.getUUID(), want.steps(), want.offsetY()));
        DRAWN.put(ball, want);
        return true;
    }

    private static void redraw(MinecraftServer server, ExperienceOrb orb, SanctuaryConfig cfg) {
        if (orb.isRemoved() || !(orb.level() instanceof ServerLevel level)) {
            return;
        }
        Look want = wanted(orb, cfg);
        Entity ball = ballOf(orb);
        if (want.steps() == 0) {
            if (ball != null) {
                ball.discard(); // forgotten by the next tick's pass over BALLS
            }
            return;
        }
        if (ball != null) {
            run(server, OrbBallLogic.resize(ball.getUUID(), want.steps(), want.offsetY()));
            DRAWN.put(ball, want);
            return;
        }
        UUID id = UUID.randomUUID();
        run(server, OrbBallLogic.summon(level.dimension().identifier().toString(),
                orb.getX(), orb.getY() + orb.getBbHeight(), orb.getZ(), id,
                knownItem(cfg.bigOrbBallItem), cfg.bigOrbBallGlint, want.steps(), want.offsetY()));
        ball = level.getEntity(id);
        if (ball == null || !ball.startRiding(orb, true, false)) {
            if (ball != null) {
                ball.discard();
            }
            ORBS.remove(orb); // do not retry this orb every sweep
            if (!warned) {
                warned = true;
                Sanctuary.LOGGER.warn("[sanctuary] Could not put a ball on a big XP orb at {} (this is logged once)",
                        orb.blockPosition());
            }
            return;
        }
        DRAWN.put(ball, want);
    }

    /** Size in steps (0: no ball) and offset, so a changed knob redraws the balls already out. */
    private record Look(int steps, double offsetY) {
    }

    /** The ball this orb should wear for what it holds now. */
    private static Look wanted(ExperienceOrb orb, SanctuaryConfig cfg) {
        long points = OrbBallLogic.points(orb.getValue(), orb.count, clumps());
        return new Look(OrbBallLogic.steps(OrbBallLogic.scale(points, cfg.bigOrbMinPoints, cfg.bigOrbBallScale,
                cfg.bigOrbBallGrowth, cfg.bigOrbBallMaxScale)), cfg.bigOrbBallOffsetY);
    }

    private static Entity ballOf(ExperienceOrb orb) {
        for (Entity passenger : orb.getPassengers()) {
            if (isBall(passenger)) {
                return passenger;
            }
        }
        return null;
    }

    private static boolean isBall(Entity entity) {
        return entity instanceof Display.ItemDisplay && entity.entityTags().contains(OrbBallLogic.TAG);
    }

    /** The configured item if the game has it, else the default, so a typo never stops the ball. */
    private static String knownItem(String configured) {
        String id = OrbBallLogic.item(configured);
        Identifier parsed = Identifier.tryParse(id);
        return parsed != null && BuiltInRegistries.ITEM.containsKey(parsed) ? id : OrbBallLogic.DEFAULT_ITEM;
    }

    private static boolean clumps() {
        if (clumps == null) {
            clumps = FabricLoader.getInstance().isModLoaded("clumps");
        }
        return clumps;
    }

    private static void run(MinecraftServer server, String command) {
        CommandSourceStack source = server.createCommandSourceStack().withSuppressedOutput();
        server.getCommands().performPrefixedCommand(source, command);
    }
}
