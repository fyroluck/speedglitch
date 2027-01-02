package com.example.speedglitch;

import com.mojang.serialization.Codec;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;

public class SpeedGlitch implements ModInitializer {
    public static final String MOD_ID = "speedglitch";

    // ===================== CONFIG (20 ticks = 1 second) =====================
    /**
     * The speed curve: {seconds of running, speed multiplier}. Edit these to retune.
     * 45s = auto-step, 90s = no fall damage, 150s = water running.
     */
    public static final double[][] SPEED_CURVE = {
            {0, 1.0}, {30, 1.1}, {45, 1.5}, {90, 2.0}, {150, 2.5}, {210, 3.5}
    };
    /** Keep your boosted speed while swimming, even without water running. */
    public static final boolean ENABLE_FAST_SWIM = true;
    /** Top speed, relative to normal sprinting. */
    public static final double MAX_MULTIPLIER = 3.5;
    /** Only running where you look builds full speed. 0.8 is about 37 degrees either side. */
    public static final double FORWARD_DOT = 0.8;
    /** Share of the normal gain while strafing or running backwards. */
    public static final double SIDEWAYS_GAIN = 0.1;
    /** How long you can stand still before speed starts draining. */
    public static final int DECAY_DELAY_TICKS = 200;
    /** False: dying takes the glitch away until it is granted again. */
    public static final boolean KEEP_ON_DEATH = false;
    /** Multiplier lost per tick while draining. */
    public static final double DRAIN_PER_TICK = 0.025;

    public static final double STEP_THRESHOLD = 1.5;
    public static final double NO_FALL_THRESHOLD = 2.0;
    public static final double WATER_RUN_THRESHOLD = 2.5;

    public static final boolean ENABLE_AUTO_STEP = true;
    public static final boolean ENABLE_NO_FALL = true;
    public static final boolean ENABLE_WATER_RUN = true;
    /** Step height while boosted (vanilla is 0.6). */
    public static final double BOOSTED_STEP_HEIGHT = 1.0;
    // ========================================================================

    /** Who has the glitch. Saved with the player. */
    public static final AttachmentType<Boolean> ENABLED = AttachmentRegistry.create(
            id("enabled"), builder -> {
                builder.persistent(Codec.BOOL);
                if (KEEP_ON_DEATH) builder.copyOnDeath();
            });

    public static Identifier id(String path) {
        return Identifier.of(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        SpearConfig.load();
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            // The body and the ghost can't be hurt.
            if (SpearManager.isBody(entity) || SpearManager.isGhost(entity)) return false;
            // Left-click with the Phantom Spear deals nothing; only the right-click charge does.
            ServerPlayerEntity player = SpearManager.directAttacker(source);
            return player == null || player.isUsingItem()
                    || !SpearManager.isPhantomSpear(player.getMainHandStack());
        });
        ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> SpearManager.onEntityLoad(entity));
        ServerTickEvents.END_SERVER_TICK.register(SpearManager::tick);
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                SpearCommand.register(dispatcher));
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                SpeedGlitchCommand.register(dispatcher));
        ServerTickEvents.END_SERVER_TICK.register(server ->
                server.getPlayerManager().getPlayerList().forEach(MomentumManager::tick));
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) ->
                MomentumManager.reset(newPlayer));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
                MomentumManager.reset(handler.player));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
                SpearManager.leave(handler.player));
        ServerLifecycleEvents.SERVER_STOPPING.register(SpearManager::endAll);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            MomentumManager.clear();
            SpearManager.clear();
        });
    }
}
