package dev.faceless.commands;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.tree.LiteralCommandNode;
import dev.faceless.command.paper.AbstractCommand;
import dev.faceless.goal.GoalManager;
import dev.faceless.goal.GoalPost;
import dev.faceless.goal.GoalSelector;
import dev.faceless.util.UComponent;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.util.concurrent.CompletableFuture;

public class GoalCommand extends AbstractCommand {

    @Override
    public LiteralCommandNode<CommandSourceStack> buildCommand() {
        return Commands.literal("goal")
                .requires(commandSourceStack -> commandSourceStack.getSender().isOp())
                .then(Commands.literal("createpost")
                        .executes(context -> {
                            if (!(context.getSource().getSender() instanceof Player player)) return 0;
                            GoalSelector.startSelection(player);
                            return 1;
                        }))
                .then(Commands.literal("savepost")
                        .then(Commands.argument("name", StringArgumentType.string())
                                .then(Commands.argument("type", StringArgumentType.string())
                                        .suggests(this::suggestPostTypes)
                                        .executes(context -> {
                                            if (!(context.getSource().getSender() instanceof Player player)) return 0;
                                            String name = StringArgumentType.getString(context, "name");
                                            String type = StringArgumentType.getString(context, "type");
                                            GoalPost.PostType postType = null;

                                            try {
                                                postType = GoalPost.PostType.valueOf(type);
                                            } catch (IllegalArgumentException e) {
                                                player.sendMessage(UComponent.text("Invalid Post Type!", NamedTextColor.RED));
                                            }

                                            GoalSelector.saveSelection(player, name, postType);
                                            return 1;
                                        }))))
                .then(Commands.literal("listposts")
                        .executes(context -> {
                            if (!(context.getSource().getSender() instanceof Player player)) return 0;
                            GoalManager.sendPostList(player);
                            return 1;
                        }))
                .then(Commands.literal("togglepost")
                        .then(Commands.argument("name", StringArgumentType.string())
                                .suggests((ctx, builder) -> {
                                    GoalManager.getPostNames().forEach(builder::suggest);
                                    return builder.buildFuture();
                                })
                                .executes(context -> {
                                    if (!(context.getSource().getSender() instanceof Player player)) return 0;
                                    String name = StringArgumentType.getString(context, "name");
                                    GoalManager.togglePost(player, name);
                                    GoalManager.sendPostList(player);
                                    return 1;
                                })))
                .then(Commands.literal("deletepost")
                        .then(Commands.argument("name", StringArgumentType.string())
                                .suggests((ctx, builder) -> {
                                    GoalManager.getPostNames().forEach(builder::suggest);
                                    return builder.buildFuture();
                                })
                                .executes(context -> {
                                    if (!(context.getSource().getSender() instanceof Player player)) return 0;
                                    String name = StringArgumentType.getString(context, "name");
                                    GoalManager.deletePost(player, name);
                                    GoalManager.sendPostList(player);
                                    return 1;
                                })))
                .build();
    }

    private CompletableFuture<Suggestions> suggestPostTypes(CommandContext<CommandSourceStack> context, SuggestionsBuilder builder) {
        for (GoalPost.PostType value : GoalPost.PostType.values()) {
            builder.suggest(value.name());
        }
        return builder.buildFuture();
    }
}
