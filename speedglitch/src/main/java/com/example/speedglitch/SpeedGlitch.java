package com.example.speedglitch;

import com.mojang.serialization.Codec;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.util.Identifier;

public class SpeedGlitch implements ModInitializer {
    public static final String MOD_ID = "speedglitch";

    // ===================== CONFIG (20 ticks = 1 second) =====================
    /** Sprinting needed before any speed kicks in. */
    public static final int WARMUP_TICKS = 200;
    /** Gain per tick, slowing as you get faster: below 2.0x, 2.0x-2.5x, above 2.5x. */
    public static final double ACCEL_LOW = 0.001;
    public static final double ACCEL_MID = 0.0006;
    public static final double ACCEL_HIGH = 0.0005;
    /** Keep your boosted speed while swimming, even without water running. */
    public static final boolean ENABLE_FAST_SWIM = true;
    /** Top speed, relative to normal sprinting. */
    public static final double MAX_MULTIPLIER = 3.5;
    /** How long you can stop sprinting before speed starts draining. */
    public static final int DECAY_DELAY_TICKS = 100;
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

    /** Who has the glitch. Saved with the player and kept through death. */
    public static final AttachmentType<Boolean> ENABLED = AttachmentRegistry.create(
            id("enabled"), builder -> builder.persistent(Codec.BOOL).copyOnDeath());

    public static Identifier id(String path) {
        return Identifier.of(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                SpeedGlitchCommand.register(dispatcher));
        ServerTickEvents.END_SERVER_TICK.register(server ->
                server.getPlayerManager().getPlayerList().forEach(MomentumManager::tick));
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) ->
                MomentumManager.reset(newPlayer));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
                MomentumManager.reset(handler.player));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> MomentumManager.clear());
    }
}
