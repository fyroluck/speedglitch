package com.example.speedglitch;

import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.packet.s2c.play.EntityVelocityUpdateS2CPacket;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class SpearManager {
    private static final String MARKER = "speedglitch_phantom_spear";
    /** Blocks per tick of an ordinary sprint. Only speed above this adds damage. */
    private static final double SPRINT_SPEED = 0.3;

    private static final class State {
        Vec3d lastPos;
        final double[] speeds = new double[10]; // last half second
        double rise; // vertical movement last tick
        long cooldownUntil;

        LivingEntity target;
        Vec3d origin;
        int age;
        int delay;
        boolean landed;
        boolean rubberBand;

        double peakSpeed() {
            double peak = 0;
            for (double speed : speeds) peak = Math.max(peak, speed);
            return peak;
        }
    }

    private static final Map<UUID, State> STATES = new HashMap<>();
    private static long time;

    public static ItemStack createSpear() {
        SpearConfig config = SpearConfig.get();
        ItemStack stack = new ItemStack(Registries.ITEM.get(Identifier.of(config.itemId)));
        NbtCompound tag = new NbtCompound();
        tag.putBoolean(MARKER, true);
        stack.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(tag));
        stack.set(DataComponentTypes.CUSTOM_NAME, Text.literal(config.itemName));
        return stack;
    }

    /** Checks the hidden tag, so renaming another spear on an anvil does nothing. */
    public static boolean isPhantomSpear(ItemStack stack) {
        NbtComponent data = stack.get(DataComponentTypes.CUSTOM_DATA);
        return data != null && data.copyNbt().contains(MARKER);
    }

    public static float bonusDamage(ServerPlayerEntity player, LivingEntity victim) {
        State s = STATES.get(player.getUuid());
        if (s == null) return 0;
        if (victim == s.target) s.landed = true;
        SpearConfig config = SpearConfig.get();
        double bonus = Math.max(0, s.peakSpeed() - SPRINT_SPEED)
                * config.baseDamagePerSpeed * config.damageMultiplier;
        return (float) Math.min(config.maxBonusDamage, bonus);
    }

    /** Runs on every spear jab, hit or miss. */
    public static void onStab(ServerPlayerEntity player) {
        SpearConfig config = SpearConfig.get();
        State s = STATES.computeIfAbsent(player.getUuid(), id -> new State());
        if (time < s.cooldownUntil || player.hasVehicle()) return;

        LivingEntity target = findTarget(player, config.maxSnapDistance);
        if (target == null) return;

        s.cooldownUntil = time + config.cooldownTicks;
        s.target = target;
        s.origin = player.getEntityPos();
        s.age = 0;
        s.landed = false;
        s.delay = config.ghostModeEnabled ? Math.max(0, config.ghostTicks) : 0;
        s.rubberBand = player.getRandom().nextDouble() < config.rubberBandChance;

        if (s.delay > 0) {
            player.addStatusEffect(new StatusEffectInstance(
                    StatusEffects.INVISIBILITY, s.delay + 5, 0, false, false, false));
            effects(player, false);
        } else {
            launch(player, target, s.rise);
        }
    }

    /** The living thing closest to the crosshair, within range and in sight. */
    private static LivingEntity findTarget(ServerPlayerEntity player, double range) {
        ServerWorld world = (ServerWorld) player.getEntityWorld();
        Vec3d eye = player.getEyePos();
        Vec3d look = player.getRotationVec(1.0F);
        LivingEntity best = null;
        double bestDot = 0.95; // about 18 degrees from the crosshair
        for (LivingEntity entity : world.getEntitiesByClass(LivingEntity.class,
                player.getBoundingBox().expand(range),
                e -> e != player && e.isAlive() && !e.isSpectator())) {
            if (entity instanceof PlayerEntity other
                    && (other.isCreative() || !player.shouldDamagePlayer(other))) continue;
            Vec3d to = entity.getBoundingBox().getCenter().subtract(eye);
            if (to.length() > range || !player.canSee(entity)) continue;
            double dot = to.normalize().dotProduct(look);
            if (dot > bestDot) {
                best = entity;
                bestDot = dot;
            }
        }
        return best;
    }

    private static void launch(ServerPlayerEntity player, LivingEntity target, double rise) {
        double momentum = MomentumManager.getMultiplier(player);
        double power = SpearConfig.get().dashImpulse * (1.0 + 0.25 * (momentum - 1.0));
        Vec3d direction = target.getEntityPos().subtract(player.getEntityPos()).normalize();
        // Keep part of an upward or downward launch, such as from a wind charge.
        double carry = Math.max(-0.5, Math.min(0.5, rise * 0.5));
        setVelocity(player, direction.multiply(power).add(0, 0.15 + carry, 0));
        effects(player, true);
    }

    private static void setVelocity(ServerPlayerEntity player, Vec3d velocity) {
        player.setVelocity(velocity);
        player.networkHandler.sendPacket(new EntityVelocityUpdateS2CPacket(player));
    }

    private static void effects(ServerPlayerEntity player, boolean dash) {
        ServerWorld world = (ServerWorld) player.getEntityWorld();
        double x = player.getX(), y = player.getY() + 1, z = player.getZ();
        world.spawnParticles(dash ? ParticleTypes.CLOUD : ParticleTypes.PORTAL,
                x, y, z, 25, 0.3, 0.5, 0.3, 0.05);
        world.playSound(null, x, y, z, SoundEvents.ENTITY_ENDERMAN_TELEPORT,
                SoundCategory.PLAYERS, 0.6F, dash ? 1.6F : 0.6F);
    }

    public static void tick(MinecraftServer server) {
        time++;
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            State s = STATES.computeIfAbsent(player.getUuid(), id -> new State());
            Vec3d pos = player.getEntityPos();
            double moved = s.lastPos == null ? 0 : pos.distanceTo(s.lastPos);
            s.rise = s.lastPos != null && moved < 10 ? pos.y - s.lastPos.y : 0;
            s.lastPos = pos;
            s.speeds[(int) (time % s.speeds.length)] = moved < 10 ? moved : 0;
            if (s.target != null) tickDash(player, s);
        }
    }

    private static void tickDash(ServerPlayerEntity player, State s) {
        LivingEntity target = s.target;
        if (!player.isAlive() || !target.isAlive() || target.getEntityWorld() != player.getEntityWorld()) {
            s.target = null;
            return;
        }
        s.age++;
        if (s.age == s.delay) launch(player, target, s.rise); // ghost state ends
        int flying = s.age - s.delay;
        if (flying <= 0) return;

        if (s.rubberBand) {
            if (flying >= 6) {
                setVelocity(player, Vec3d.ZERO);
                player.requestTeleport(s.origin.x, s.origin.y, s.origin.z);
                effects(player, false);
                s.target = null;
            }
        } else if (player.distanceTo(target) < 3.0F) {
            setVelocity(player, player.getVelocity().multiply(0.15));
            if (!s.landed && player.canSee(target)) {
                ServerWorld world = (ServerWorld) player.getEntityWorld();
                target.damage(world, world.getDamageSources().playerAttack(player),
                        (float) SpearConfig.get().snapStrikeDamage);
            }
            s.target = null;
        } else if (flying > 15) {
            s.target = null; // the dash missed
        }
    }

    public static void clear() {
        STATES.clear();
    }
}
