package dev.faceless.commands;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.tree.LiteralCommandNode;
import dev.faceless.ball.BallManager;
import dev.faceless.command.paper.AbstractCommand;
import dev.faceless.util.UComponent;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.entity.Player;

public class BallCommand extends AbstractCommand {
    @Override
    public LiteralCommandNode<CommandSourceStack> buildCommand() {
        return Commands.literal("ball")
                .executes(ctx -> {
                    if (!(ctx.getSource().getSender() instanceof Player player)) return 0;
                    BallManager.createBall(1, player.getLocation(), player);
                    return 1;
                })
                .then(Commands.argument("size", IntegerArgumentType.integer(1, 10))
                        .executes(ctx -> {
                            if (!(ctx.getSource().getSender() instanceof Player player)) return 0;
                            int size = IntegerArgumentType.getInteger(ctx, "size");
                            BallManager.createBall(size, player.getLocation(), player);
                            return 1;
                        }))
                .then(Commands.literal("clear")
                        .requires(commandSourceStack -> commandSourceStack.getSender().isOp())
                        .executes(commandContext -> {
                            if (!(commandContext.getSource().getSender() instanceof Player player)) return 0;
                            int amt = BallManager.deleteAll();
                            player.sendMessage(UComponent.formatMini("Cleared <gray>"+amt+"</gray> balls"));
                            return 1;
                        }))
                .then(Commands.literal("highlight")
                        .requires(commandSourceStack -> commandSourceStack.getSender().isOp())
                        .then(Commands.argument("highlight", BoolArgumentType.bool())
                                .executes(commandContext -> {
                                    boolean highlight = BoolArgumentType.getBool(commandContext, "highlight");
                                    BallManager.highlight(highlight);
                                    if ((commandContext.getSource().getSender() instanceof Player player)) {
                                        player.sendMessage(UComponent.formatMini("Highlighted all balls!"));
                                        return 1;
                                    }

                                    return 1;
                                })))
                .then(Commands.literal("effects"))
                .build();
    }
}