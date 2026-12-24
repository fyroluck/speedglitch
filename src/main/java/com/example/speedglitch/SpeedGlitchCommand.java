package com.example.speedglitch;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.command.argument.EntityArgumentType;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;

import java.util.Collection;
import java.util.function.Predicate;

import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

public final class SpeedGlitchCommand {
    public static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
        dispatcher.register(literal("speedglitch")
                .requires(CommandManager.requirePermissionLevel(CommandManager.GAMEMASTERS_CHECK))
                .then(literal("grant").then(argument("players", EntityArgumentType.players())
                        .executes(ctx -> set(ctx, player -> true))))
                .then(literal("revoke").then(argument("players", EntityArgumentType.players())
                        .executes(ctx -> set(ctx, player -> false))))
                .then(literal("toggle").then(argument("players", EntityArgumentType.players())
                        .executes(ctx -> set(ctx,
                                player -> !player.getAttachedOrElse(SpeedGlitch.ENABLED, false))))));
    }

    private static int set(CommandContext<ServerCommandSource> ctx, Predicate<ServerPlayerEntity> value)
            throws CommandSyntaxException {
        Collection<ServerPlayerEntity> players = EntityArgumentType.getPlayers(ctx, "players");
        for (ServerPlayerEntity player : players) {
            boolean enabled = value.test(player);
            player.setAttached(SpeedGlitch.ENABLED, enabled);
            MomentumManager.reset(player);
            String message = "Speed glitch " + (enabled ? "enabled" : "disabled");
            ctx.getSource().sendFeedback(
                    () -> Text.literal(message + " for " + player.getName().getString()), true);
        }
        return players.size();
    }
}
