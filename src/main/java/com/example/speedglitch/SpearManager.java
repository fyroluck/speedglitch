package com.example.speedglitch;

import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.entity.EquipmentSlot;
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
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public final class SpearManager {
    private static final String MARKER = "speedglitch_phantom_spear";
    /** Blocks per tick of an ordinary sprint. Only speed above this adds damage. */
    private static final double SPRINT_SPEED = 0.3;

    private static final class State {
        Vec3d lastPos;
        final double[] speeds = new double[10]; // last half second
        long cooldownUntil;

        LivingEntity body;   // the copy left behind; null when not in ghost form
        ServerWorld world;
        Vec3d origin;
        int age;
        boolean couldFly;
        boolean wasFlying;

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
        SpearConfig config = SpearConfig.get();
        double bonus = Math.max(0, s.peakSpeed() - SPRINT_SPEED)
                * config.baseDamagePerSpeed * config.damageMultiplier;
        return (float) Math.min(config.maxBonusDamage, bonus);
    }

    /** First jab leaves your body and goes ghost. Second jab strikes. */
    public static void onStab(ServerPlayerEntity player) {
        State s = STATES.computeIfAbsent(player.getUuid(), id -> new State());
        if (s.body == null) {
            if (time >= s.cooldownUntil && !player.hasVehicle() && !player.isSpectator()) {
                leaveBody(player, s);
            }
        } else if (s.age >= 10) {
            strike(player, s);
        }
    }

    private static String bodyTag(ServerPlayerEntity player) {
        return "sg_body_" + player.getUuid().toString().replace("-", "");
    }

    private static void leaveBody(ServerPlayerEntity player, State s) {
        ServerWorld world = (ServerWorld) player.getEntityWorld();
        Vec3d pos = player.getEntityPos();
        String tag = bodyTag(player);
        // A vanilla mannequin wears your skin.
        String summon = String.format(Locale.ROOT,
                "summon minecraft:mannequin %f %f %f {profile:{name:\"%s\"},Rotation:[%ff,%ff],"
                        + "Invulnerable:1b,immovable:1b,NoGravity:1b,Tags:[\"%s\"]}",
                pos.x, pos.y, pos.z, player.getName().getString(), player.getYaw(), player.getPitch(), tag);
        MinecraftServer server = world.getServer();
        server.getCommandManager().parseAndExecute(
                server.getCommandSource().withWorld(world).withSilent(), summon);

        List<LivingEntity> found = world.getEntitiesByClass(LivingEntity.class,
                player.getBoundingBox().expand(2), e -> e.getCommandTags().contains(tag));
        if (found.isEmpty()) return;

        s.body = found.get(0);
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            s.body.equipStack(slot, player.getEquippedStack(slot).copy());
        }
        s.world = world;
        s.origin = pos;
        s.age = 0;
        s.couldFly = player.getAbilities().allowFlying;
        s.wasFlying = player.getAbilities().flying;
        player.getAbilities().allowFlying = true;
        player.getAbilities().flying = true;
        player.sendAbilitiesUpdate();
        player.addStatusEffect(new StatusEffectInstance(
                StatusEffects.INVISIBILITY, SpearConfig.get().ghostMaxTicks + 20, 0, false, false, true));
        setVelocity(player, new Vec3d(0, 0.3, 0));
        effects(player);
    }

    private static void strike(ServerPlayerEntity player, State s) {
        SpearConfig config = SpearConfig.get();
        LivingEntity target = findTarget(player, config.strikeRange);
        if (target == null || player.getRandom().nextDouble() < config.rubberBandChance) {
            endGhost(player, s, true); // missed: back to your body
            return;
        }
        ServerWorld world = s.world;
        // Trail from the body to the ghost as the body snaps over.
        Vec3d end = player.getEntityPos();
        for (int i = 0; i <= 20; i++) {
            Vec3d p = s.origin.lerp(end, i / 20.0);
            world.spawnParticles(ParticleTypes.PORTAL, p.x, p.y + 1, p.z, 4, 0.1, 0.3, 0.1, 0.02);
        }
        endGhost(player, s, false);
        target.damage(world, world.getDamageSources().playerAttack(player), (float) config.strikeDamage);
        world.spawnParticles(ParticleTypes.EXPLOSION, target.getX(), target.getY() + 1, target.getZ(),
                3, 0.3, 0.3, 0.3, 0);
    }

    /** Removes the copy and makes the player solid again. */
    private static void endGhost(ServerPlayerEntity player, State s, boolean returnToBody) {
        if (s.body == null) return;
        s.body.discard();
        s.body = null;
        s.cooldownUntil = time + SpearConfig.get().cooldownTicks;
        player.getAbilities().allowFlying = s.couldFly;
        player.getAbilities().flying = s.wasFlying;
        player.sendAbilitiesUpdate();
        player.removeStatusEffect(StatusEffects.INVISIBILITY);
        setVelocity(player, Vec3d.ZERO);
        if (returnToBody && player.getEntityWorld() == s.world) {
            player.requestTeleport(s.origin.x, s.origin.y, s.origin.z);
        }
        player.fallDistance = 0;
        effects(player);
    }

    public static void leave(ServerPlayerEntity player) {
        State s = STATES.get(player.getUuid());
        if (s != null) endGhost(player, s, true);
    }

    public static void endAll(MinecraftServer server) {
        server.getPlayerManager().getPlayerList().forEach(SpearManager::leave);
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

    private static void setVelocity(ServerPlayerEntity player, Vec3d velocity) {
        player.setVelocity(velocity);
        player.networkHandler.sendPacket(new EntityVelocityUpdateS2CPacket(player));
    }

    private static void effects(ServerPlayerEntity player) {
        ServerWorld world = (ServerWorld) player.getEntityWorld();
        double x = player.getX(), y = player.getY() + 1, z = player.getZ();
        world.spawnParticles(ParticleTypes.PORTAL, x, y, z, 25, 0.3, 0.5, 0.3, 0.05);
        world.playSound(null, x, y, z, SoundEvents.ENTITY_ENDERMAN_TELEPORT,
                SoundCategory.PLAYERS, 0.6F, 1.0F);
    }

    public static void tick(MinecraftServer server) {
        time++;
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            State s = STATES.computeIfAbsent(player.getUuid(), id -> new State());
            Vec3d pos = player.getEntityPos();
            double moved = s.lastPos == null ? 0 : pos.distanceTo(s.lastPos);
            s.lastPos = pos;
            s.speeds[(int) (time % s.speeds.length)] = moved < 10 ? moved : 0;
            if (s.body != null) tickGhost(player, s);
        }
    }

    private static void tickGhost(ServerPlayerEntity player, State s) {
        SpearConfig config = SpearConfig.get();
        s.age++;
        if (player.getEntityWorld() != s.world) {
            endGhost(player, s, false);
        } else if (!player.isAlive() || s.age > config.ghostMaxTicks
                || player.getEntityPos().distanceTo(s.origin) > config.ghostMaxDistance
                || !isPhantomSpear(player.getMainHandStack())) { // no other weapons as a ghost
            endGhost(player, s, player.isAlive());
        } else {
            if (s.age % 4 == 0) {
                s.world.spawnParticles(ParticleTypes.SOUL, player.getX(), player.getY() + 1,
                        player.getZ(), 2, 0.2, 0.4, 0.2, 0.01);
            }
            player.sendMessage(Text.literal("Ghost form: jab to strike ("
                    + (config.ghostMaxTicks - s.age) / 20 + "s)"), true);
        }
    }

    public static void clear() {
        STATES.clear();
    }
}
