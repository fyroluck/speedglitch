package com.example.speedglitch;

import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class MomentumManager {
    private static final Identifier SPEED_ID = SpeedGlitch.id("momentum");
    private static final Identifier STEP_ID = SpeedGlitch.id("auto_step");
    private static final Identifier SWIM_ID = SpeedGlitch.id("fast_swim");
    /** Zero-value modifier. It syncs to the client, so both sides agree on water running. */
    private static final Identifier WATER_ID = SpeedGlitch.id("water_run");

    /** Ticks without a position change that are tolerated (network jitter). */
    private static final int STILL_GRACE_TICKS = 5;

    private static final class State {
        double multiplier = 1.0;
        int idleTicks;
        int sinceSprint = 100;
        int stillTicks = STILL_GRACE_TICKS;
        Vec3d lastPos;
        boolean forward;
    }

    private static final Map<UUID, State> STATES = new ConcurrentHashMap<>();

    public static void tick(ServerPlayerEntity player) {
        if (!player.getAttachedOrElse(SpeedGlitch.ENABLED, false) || !player.isAlive()) return;

        State s = STATES.computeIfAbsent(player.getUuid(), uuid -> new State());
        Vec3d pos = player.getEntityPos();
        double moved = s.lastPos == null ? 0 : Math.hypot(pos.x - s.lastPos.x, pos.z - s.lastPos.z);
        if (moved > 0.05) {
            // Compare the direction of travel with where the player is looking.
            double yaw = Math.toRadians(player.getYaw());
            double dot = (-Math.sin(yaw) * (pos.x - s.lastPos.x) + Math.cos(yaw) * (pos.z - s.lastPos.z)) / moved;
            s.forward = dot > SpeedGlitch.FORWARD_DOT;
        }
        s.lastPos = pos;

        // A jump of more than 10 blocks in one tick is a teleport, not running.
        s.stillTicks = moved > 0.05 && moved < 10 ? 0 : Math.min(s.stillTicks + 1, STILL_GRACE_TICKS);
        boolean moving = s.stillTicks < STILL_GRACE_TICKS;
        boolean active = moving && !player.hasVehicle() && !player.isSpectator()
                && !player.getAbilities().flying && !player.isGliding();
        s.sinceSprint = player.isSprinting() ? 0 : Math.min(100, s.sinceSprint + 1);

        if (active) {
            // Any movement keeps your speed. Turning around drops sprint briefly, so allow 2s.
            s.idleTicks = 0;
            if (s.sinceSprint <= 40) {
                s.multiplier = Math.min(SpeedGlitch.MAX_MULTIPLIER, s.multiplier
                        + gainPerTick(s.multiplier) * (s.forward ? 1.0 : SpeedGlitch.SIDEWAYS_GAIN));
            }
        } else if (++s.idleTicks > SpeedGlitch.DECAY_DELAY_TICKS) {
            s.multiplier = Math.max(1.0, s.multiplier - SpeedGlitch.DRAIN_PER_TICK);
        }

        apply(player, s.multiplier);

        boolean draining = s.idleTicks > SpeedGlitch.DECAY_DELAY_TICKS && s.multiplier > 1.0;
        if ((moving || draining) && !player.getAbilities().flying && player.age % 2 == 0
                && !SpearManager.isGhost(player)) showHud(player, s.multiplier, draining);
    }

    /** Slope of the SPEED_CURVE segment that the current multiplier is on. */
    private static double gainPerTick(double multiplier) {
        double[][] curve = SpeedGlitch.SPEED_CURVE;
        for (int i = 1; i < curve.length; i++) {
            if (multiplier < curve[i][1] - 1.0e-6) {
                return (curve[i][1] - curve[i - 1][1]) / ((curve[i][0] - curve[i - 1][0]) * 20);
            }
        }
        return 0;
    }

    public static double getMultiplier(PlayerEntity player) {
        State s = STATES.get(player.getUuid());
        return s == null ? 1.0 : s.multiplier;
    }

    private static void apply(ServerPlayerEntity player, double multiplier) {
        // Steps of 0.02 keep attribute updates (and FOV jitter) down.
        double bonus = Math.round((multiplier - 1.0) * 50) / 50.0;

        EntityAttributeInstance speed = player.getAttributeInstance(EntityAttributes.MOVEMENT_SPEED);
        setModifier(speed, SPEED_ID, bonus > 0, bonus,
                EntityAttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        setModifier(speed, WATER_ID,
                SpeedGlitch.ENABLE_WATER_RUN && reached(multiplier, SpeedGlitch.WATER_RUN_THRESHOLD),
                0.0, EntityAttributeModifier.Operation.ADD_VALUE);

        // The speed attribute barely affects swimming unless this attribute is raised too.
        EntityAttributeInstance swim = player.getAttributeInstance(EntityAttributes.WATER_MOVEMENT_EFFICIENCY);
        setModifier(swim, SWIM_ID, SpeedGlitch.ENABLE_FAST_SWIM && bonus > 0,
                Math.min(1.0, bonus * 2), EntityAttributeModifier.Operation.ADD_VALUE);

        EntityAttributeInstance step = player.getAttributeInstance(EntityAttributes.STEP_HEIGHT);
        if (step != null) {
            setModifier(step, STEP_ID,
                    SpeedGlitch.ENABLE_AUTO_STEP && reached(multiplier, SpeedGlitch.STEP_THRESHOLD),
                    SpeedGlitch.BOOSTED_STEP_HEIGHT - step.getBaseValue(),
                    EntityAttributeModifier.Operation.ADD_VALUE);
        }
    }

    private static void setModifier(EntityAttributeInstance attribute, Identifier id, boolean wanted,
                                    double value, EntityAttributeModifier.Operation operation) {
        if (attribute == null) return;
        EntityAttributeModifier current = attribute.getModifier(id);
        if (!wanted) {
            if (current != null) attribute.removeModifier(id);
        } else if (current == null || current.value() != value) {
            // updateModifier adds a temporary (never saved) modifier or replaces the old one.
            attribute.updateModifier(new EntityAttributeModifier(id, value, operation));
        }
    }

    private static boolean reached(double multiplier, double threshold) {
        return multiplier >= threshold - 1.0e-6;
    }

    /** Used by the mixins. Works on both client and server. */
    public static boolean isWaterRunning(PlayerEntity player) {
        EntityAttributeInstance speed = player.getAttributeInstance(EntityAttributes.MOVEMENT_SPEED);
        return speed != null && speed.hasModifier(WATER_ID)
                && !player.getAbilities().flying && !player.isSpectator();
    }

    public static boolean hasNoFall(PlayerEntity player) {
        if (!SpeedGlitch.ENABLE_NO_FALL) return false;
        State s = STATES.get(player.getUuid());
        return s != null && reached(s.multiplier, SpeedGlitch.NO_FALL_THRESHOLD);
    }

    public static void reset(ServerPlayerEntity player) {
        STATES.remove(player.getUuid());
        apply(player, 1.0);
    }

    public static void clear() {
        STATES.clear();
    }

    private static void showHud(ServerPlayerEntity player, double multiplier, boolean draining) {
        int filled = (int) Math.round(20 * (multiplier - 1.0)
                / Math.max(0.01, SpeedGlitch.MAX_MULTIPLIER - 1.0));
        filled = Math.max(0, Math.min(20, filled));

        Formatting color = draining ? Formatting.RED
                : reached(multiplier, SpeedGlitch.WATER_RUN_THRESHOLD) ? Formatting.AQUA
                : reached(multiplier, SpeedGlitch.NO_FALL_THRESHOLD) ? Formatting.GOLD
                : reached(multiplier, SpeedGlitch.STEP_THRESHOLD) ? Formatting.GREEN
                : Formatting.WHITE;

        String text = String.format(Locale.ROOT, "Speed %.2fx [%s%s]",
                multiplier, "|".repeat(filled), ".".repeat(20 - filled));
        player.sendMessage(Text.literal(text).formatted(color), true);
    }
}
