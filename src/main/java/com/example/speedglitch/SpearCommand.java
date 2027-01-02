package com.example.speedglitch;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.command.argument.EntityArgumentType;
import net.minecraft.registry.Registries;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

public final class SpearCommand {
    public static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
        dispatcher.register(literal(SpearConfig.get().commandName)
                .requires(CommandManager.requirePermissionLevel(CommandManager.GAMEMASTERS_CHECK))
                .then(literal("reload").executes(ctx -> {
                    if (!SpearConfig.load()) {
                        ctx.getSource().sendError(Text.literal(
                                "Could not read config/speedglitch.json, so the old settings are still in use. See the log."));
                        return 0;
                    }
                    ctx.getSource().sendFeedback(() -> Text.literal("Spear config reloaded"), false);
                    return 1;
                }))
                .then(argument("players", EntityArgumentType.players()).executes(ctx -> {
                    var players = EntityArgumentType.getPlayers(ctx, "players");
                    Identifier itemId = Identifier.tryParse(SpearConfig.get().itemId);
                    if (itemId == null || !Registries.ITEM.containsId(itemId)) {
                        ctx.getSource().sendError(Text.literal(
                                "Unknown itemId in config/speedglitch.json: " + SpearConfig.get().itemId));
                        return 0;
                    }
                    for (ServerPlayerEntity player : players) {
                        player.getInventory().offerOrDrop(SpearManager.createSpear());
                    }
                    ctx.getSource().sendFeedback(() -> Text.literal(
                            "Gave " + SpearConfig.get().itemName + " to " + players.size() + " player(s)"), true);
                    return players.size();
                })));
    }
}
