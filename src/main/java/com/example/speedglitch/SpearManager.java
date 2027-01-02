package com.example.speedglitch;

import com.mojang.authlib.properties.Property;
import com.mojang.datafixers.util.Pair;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.network.packet.s2c.play.EntityEquipmentUpdateS2CPacket;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.damage.DamageTypes;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class SpearManager {
    private static final String MARKER = "speedglitch_phantom_spear";
    private static final String BODY_TAG_PREFIX = "sg_body_";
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
        boolean struck;
        StatusEffectInstance oldInvisibility; // from a potion, given back afterwards

        double peakSpeed() {
            double peak = 0;
            for (double speed : speeds) peak = Math.max(peak, speed);
            return peak;
        }
    }

    private static final Map<UUID, State> STATES = new ConcurrentHashMap<>();
    /** Tagged mannequins that just loaded. Any that are not a current body get removed. */
    private static final List<Entity> LOADED_BODIES = new ArrayList<>();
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

    /** Right-click charge hits only. Speed is what kills. */
    public static float chargeBonus(ServerPlayerEntity player) {
        State s = STATES.get(player.getUuid());
        if (s == null) return 0;
        SpearConfig config = SpearConfig.get();
        double bonus = Math.min(config.chargeMaxBonus,
                Math.max(0, s.peakSpeed() - SPRINT_SPEED) * config.chargeDamagePerSpeed);
        if (s.body != null && !s.struck) bonus += config.ghostStrikeBonus;
        return (float) bonus;
    }

    /** Called only when the hit really did damage. The body snaps over on the next tick. */
    public static void onChargeHit(ServerPlayerEntity player) {
        State s = STATES.get(player.getUuid());
        if (s != null && s.body != null) s.struck = true;
    }

    /** The player who dealt this damage with their own hands, or null. Thorns does not count. */
    public static ServerPlayerEntity directAttacker(DamageSource source) {
        return source.getAttacker() instanceof ServerPlayerEntity player && source.getSource() == player
                && !source.isOf(DamageTypes.THORNS) ? player : null;
    }

    /** Pearls, commands and snapping back are not speed. */
    public static void onTeleport(ServerPlayerEntity player) {
        State s = STATES.get(player.getUuid());
        if (s == null) return;
        s.lastPos = null;
        Arrays.fill(s.speeds, 0);
    }

    public static boolean hasBodyTag(Entity entity) {
        return entity.getCommandTags().stream().anyMatch(tag -> tag.startsWith(BODY_TAG_PREFIX));
    }

    public static void onEntityLoad(Entity entity) {
        if (hasBodyTag(entity)) LOADED_BODIES.add(entity);
    }

    public static boolean isGhost(Entity entity) {
        State s = STATES.get(entity.getUuid());
        return s != null && s.body != null;
    }

    public static boolean isBody(Entity entity) {
        return STATES.values().stream().anyMatch(s -> s.body == entity);
    }

    /** Left-click: leave your body, or go back to it. It deals no damage. */
    public static void onStab(ServerPlayerEntity player) {
        State s = STATES.computeIfAbsent(player.getUuid(), id -> new State());
        if (s.body == null) {
            if (time >= s.cooldownUntil && !player.hasVehicle() && !player.isSpectator()) {
                leaveBody(player, s);
            }
        } else if (s.age >= 10) {
            endGhost(player, s, true);
        }
    }

    private static String bodyTag(ServerPlayerEntity player) {
        return BODY_TAG_PREFIX + player.getUuid().toString().replace("-", "");
    }

    private static void leaveBody(ServerPlayerEntity player, State s) {
        ServerWorld world = (ServerWorld) player.getEntityWorld();
        Vec3d pos = player.getEntityPos();
        String tag = bodyTag(player);
        // A mannequin with your name and your exact skin.
        String name = player.getName().getString();
        StringBuilder skin = new StringBuilder();
        for (Property property : player.getGameProfile().properties().get("textures")) {
            skin.append(",properties:[{name:\"textures\",value:\"").append(property.value()).append('"');
            if (property.signature() != null) {
                skin.append(",signature:\"").append(property.signature()).append('"');
            }
            skin.append("}]");
            break;
        }
        String summon = String.format(Locale.ROOT,
                "summon minecraft:mannequin %f %f %f {profile:{name:\"%s\"%s},Rotation:[%ff,%ff],"
                        + "CustomName:\"%s\",CustomNameVisible:1b,hide_description:1b,immovable:1b,Tags:[\"%s\"]}",
                pos.x, pos.y, pos.z, name, skin, player.getYaw(), player.getPitch(), name, tag);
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
        s.struck = false;
        StatusEffectInstance current = player.getStatusEffect(StatusEffects.INVISIBILITY);
        s.oldInvisibility = current == null ? null : new StatusEffectInstance(current);
        player.addStatusEffect(new StatusEffectInstance(
                StatusEffects.INVISIBILITY, SpearConfig.get().ghostDurationTicks + 20, 0, false, false, true));
        hideEquipment(player, true);
        effects(player);
    }

    /** Other players get empty hands and armour, so an invisible ghost shows nothing. */
    private static void hideEquipment(ServerPlayerEntity player, boolean hide) {
        List<Pair<EquipmentSlot, ItemStack>> slots = new ArrayList<>();
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            slots.add(Pair.of(slot, hide ? ItemStack.EMPTY : player.getEquippedStack(slot).copy()));
        }
        EntityEquipmentUpdateS2CPacket packet = new EntityEquipmentUpdateS2CPacket(player.getId(), slots);
        ServerWorld world = (ServerWorld) player.getEntityWorld();
        for (ServerPlayerEntity other : world.getServer().getPlayerManager().getPlayerList()) {
            if (other != player && other.getEntityWorld() == world) {
                other.networkHandler.sendPacket(packet);
            }
        }
    }

    /** Removes the copy and makes the player solid again. */
    private static void endGhost(ServerPlayerEntity player, State s, boolean returnToBody) {
        if (s.body == null) return;
        s.body.discard();
        s.body = null;
        s.cooldownUntil = time + SpearConfig.get().ghostCooldownTicks;
        player.removeStatusEffect(StatusEffects.INVISIBILITY);
        StatusEffectInstance old = s.oldInvisibility;
        s.oldInvisibility = null;
        if (old != null && (old.isInfinite() || old.getDuration() > s.age)) {
            player.addStatusEffect(new StatusEffectInstance(StatusEffects.INVISIBILITY,
                    old.isInfinite() ? StatusEffectInstance.INFINITE : old.getDuration() - s.age,
                    old.getAmplifier(), old.isAmbient(), old.shouldShowParticles(), old.shouldShowIcon()));
        }
        hideEquipment(player, false);
        if (returnToBody && player.getEntityWorld() == s.world) {
            player.setVelocity(Vec3d.ZERO);
            player.networkHandler.sendPacket(new EntityVelocityUpdateS2CPacket(player));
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

    private static void effects(ServerPlayerEntity player) {
        ServerWorld world = (ServerWorld) player.getEntityWorld();
        double x = player.getX(), y = player.getY() + 1, z = player.getZ();
        world.spawnParticles(ParticleTypes.PORTAL, x, y, z, 25, 0.3, 0.5, 0.3, 0.05);
        world.playSound(null, x, y, z, SoundEvents.ENTITY_ENDERMAN_TELEPORT,
                SoundCategory.PLAYERS, 0.6F, 1.0F);
    }

    public static void tick(MinecraftServer server) {
        time++;
        for (Entity entity : LOADED_BODIES) {
            if (!isBody(entity)) entity.discard();
        }
        LOADED_BODIES.clear();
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
        } else if (s.body.isRemoved()) { // its chunk unloaded
            endGhost(player, s, true);
        } else if (s.struck) {
            // Trail from the body to you as the body snaps over.
            Vec3d end = player.getEntityPos();
            for (int i = 0; i <= 20; i++) {
                Vec3d p = s.origin.lerp(end, i / 20.0);
                s.world.spawnParticles(ParticleTypes.PORTAL, p.x, p.y + 1, p.z, 4, 0.1, 0.3, 0.1, 0.02);
            }
            endGhost(player, s, player.getRandom().nextDouble() < config.rubberBandChance);
        } else if (!player.isAlive() || s.age > config.ghostDurationTicks
                || player.getEntityPos().distanceTo(s.origin) > config.ghostRange
                || !isPhantomSpear(player.getMainHandStack())) {
            endGhost(player, s, player.isAlive());
        } else {
            if (s.age % 10 == 0) {
                hideEquipment(player, true);
                // Hostile mobs near the body go for the body.
                for (HostileEntity mob : s.world.getEntitiesByClass(HostileEntity.class,
                        s.body.getBoundingBox().expand(16), LivingEntity::isAlive)) {
                    if (mob.getTarget() == null || mob.getTarget() == player) mob.setTarget(s.body);
                }
            }
            player.sendMessage(Text.literal("Ghost form: hold right-click to charge ("
                    + (config.ghostDurationTicks - s.age) / 20 + "s)"), true);
        }
    }

    public static void clear() {
        LOADED_BODIES.clear();
        STATES.clear();
    }
}
