package dev.faceless.goal;

import dev.faceless.BlueBlock;
import dev.faceless.region.Region3d;
import dev.faceless.storage.yaml.Config;
import dev.faceless.ball.Ball;
import dev.faceless.ball.BallManager;
import dev.faceless.util.UComponent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.Set;

public class GoalManager {
    private static final HashMap<String, GoalPost> goalPosts = new HashMap<>();
    private static final Config POST_STORAGE = new Config("goal-posts.yml");

    public static void registerPost(Player player, Region3d region, GoalPost.PostType postType) {
        if(existsName(region)) {
            player.sendMessage(UComponent.text("A goal post already exists with similar name!", NamedTextColor.RED));
            return;
        }

        if(existsRegion(region)) {
            player.sendMessage(UComponent.text("This goal post overlaps another!", NamedTextColor.RED));
            return;
        }
        GoalPost post = new GoalPost(region, postType);
        goalPosts.put(region.getName(), post);
        savePost(post);
        player.sendMessage(UComponent.text("Post Saved!", NamedTextColor.GREEN));
    }

    public static void tickAll() {
        for(GoalPost post : goalPosts.values()) {
            if (!post.isActive()) continue;
            for(Ball ball : BallManager.getBalls()) {
                if(post.getRegion().contains(ball.getLocation())) {
                    switch (post.getPostType()) {
                        case TRAINING -> {
                            Location loc = ball.getLocation();
                            World world = loc.getWorld();

                            spawnGoalEffect(loc, world);

                            Player scorer = ball.getLastInteract();
                            Player assister = ball.getSecondLastInteract();
                            if (scorer != null) scorer.sendActionBar(UComponent.text("GOAL!", NamedTextColor.GREEN));
                            if (assister != null) assister.sendActionBar(UComponent.text("Nice Assist!", NamedTextColor.GREEN));

                            BallManager.deleteBall(ball.getUniqueId());
                        }
                        case MATCH -> {
                            // TODO
                        }
                    }
                }
            }
        }
    }

    public static boolean existsRegion(Region3d checking) {
        for(GoalPost goalPost: goalPosts.values()) {
            if(goalPost.getRegion().overlaps(checking)) return true;
        }
        return false;
    }

    public static boolean existsName(Region3d checking) {
        for(String postName: goalPosts.keySet()) {
            if(postName.equalsIgnoreCase(checking.getName())) return true;
        }
        return false;
    }

    public static void saveAll() {
        for (GoalPost post : goalPosts.values()) {
            savePost(post);
        }
    }

    public static void savePost(GoalPost goalPost) {
        Region3d region = goalPost.getRegion();
        String base = "posts." + region.getName();

        POST_STORAGE.set(base + ".world", region.getWorld().getName());

        POST_STORAGE.set(base + ".min.x", region.getMinX());
        POST_STORAGE.set(base + ".min.y", region.getMinY());
        POST_STORAGE.set(base + ".min.z", region.getMinZ());

        POST_STORAGE.set(base + ".max.x", region.getMaxX());
        POST_STORAGE.set(base + ".max.y", region.getMaxY());
        POST_STORAGE.set(base + ".max.z", region.getMaxZ());

        POST_STORAGE.set(base + ".active", goalPost.isActive());
        POST_STORAGE.set(base + ".type", goalPost.getPostType().name());

        POST_STORAGE.save();
    }

    public static void loadAllPosts() {
        goalPosts.clear();
        POST_STORAGE.reload();

        if (!POST_STORAGE.contains("posts")) return;

        for (String name : POST_STORAGE.getConfigurationSection("posts").getKeys(false)) {
            String base = "posts." + name;

            String worldName = POST_STORAGE.get(base + ".world", String.class);
            World world = Bukkit.getWorld(worldName);

            if (world == null) {
                System.out.println("Skipping goal post " + name + " (world not found)");
                continue;
            }

            int minX = POST_STORAGE.get(base + ".min.x", Integer.class);
            int minY = POST_STORAGE.get(base + ".min.y", Integer.class);
            int minZ = POST_STORAGE.get(base + ".min.z", Integer.class);

            int maxX = POST_STORAGE.get(base + ".max.x", Integer.class);
            int maxY = POST_STORAGE.get(base + ".max.y", Integer.class);
            int maxZ = POST_STORAGE.get(base + ".max.z", Integer.class);

            boolean active = POST_STORAGE.get(base + ".active", Boolean.class) != null
                    ? POST_STORAGE.get(base + ".active", Boolean.class)
                    : true;

            String typeStr = POST_STORAGE.get(base + ".type", String.class);
            GoalPost.PostType type;
            try {
                type = GoalPost.PostType.valueOf(typeStr);
            } catch (Exception e) {
                type = GoalPost.PostType.TRAINING;
            }

            Region3d region = new Region3d(name, world, minX, minY, minZ, maxX, maxY, maxZ);
            GoalPost post = new GoalPost(region, type);
            post.setActive(active);

            goalPosts.put(name, post);
        }
    }

    public static void sendPostList(Player player) {
        if (goalPosts.isEmpty()) {
            player.sendMessage(UComponent.text("No goal posts registered.", NamedTextColor.RED));
            return;
        }

        player.sendMessage(Component.text("Goal Posts", NamedTextColor.YELLOW)
                .append(Component.text(" (" + goalPosts.size() + ")", NamedTextColor.DARK_GRAY)));

        for (GoalPost post : goalPosts.values()) {
            String name = post.getRegion().getName();
            boolean active = post.isActive();

            Component status = Component.text(active ? "✔ active" : "✘ inactive",
                            active ? NamedTextColor.GREEN : NamedTextColor.RED)
                    .clickEvent(ClickEvent.runCommand("/goal togglepost " + name))
                    .hoverEvent(HoverEvent.showText(
                            Component.text("Click to " + (active ? "deactivate" : "activate"), NamedTextColor.GRAY)));

            Component deletBtn = Component.text(" [✗]", NamedTextColor.DARK_RED)
                    .clickEvent(ClickEvent.runCommand("/goal deletepost " + name))
                    .hoverEvent(HoverEvent.showText(Component.text("Delete post", NamedTextColor.GRAY)));

            Component line = Component.text("  " + name, NamedTextColor.WHITE)
                    .append(Component.text(" [" + post.getPostType().name() + "] ", NamedTextColor.DARK_GRAY))
                    .append(status)
                    .append(deletBtn);

            player.sendMessage(line);
        }
    }

    public static void togglePost(Player player, String name) {
        GoalPost post = goalPosts.get(name);
        if (post == null) {
            player.sendMessage(UComponent.text("Post not found: " + name, NamedTextColor.RED));
            return;
        }
        post.setActive(!post.isActive());
        savePost(post);
        player.sendMessage(UComponent.text(name + " is now " + (post.isActive() ? "active" : "inactive"),
                post.isActive() ? NamedTextColor.GREEN : NamedTextColor.RED));
    }

    public static void deletePost(Player player, String name) {
        GoalPost post = goalPosts.remove(name);
        if (post == null) {
            player.sendMessage(UComponent.text("Post not found: " + name, NamedTextColor.RED));
            return;
        }
        POST_STORAGE.set("posts." + name, null);
        POST_STORAGE.save();
        player.sendMessage(UComponent.text("Deleted post: " + name, NamedTextColor.GREEN));
    }

    public static Set<String> getPostNames() {
        return goalPosts.keySet();
    }

    private static void spawnGoalEffect(Location loc, World world) {
        world.playSound(loc, Sound.ENTITY_GENERIC_EXPLODE, 0.2f, 0.8f);
        world.playSound(loc, Sound.ENTITY_FIREWORK_ROCKET_BLAST, 0.8f, 1.4f);
        world.playSound(loc, Sound.ENTITY_FIREWORK_ROCKET_LARGE_BLAST, 0.7f, 0.6f);

        world.spawnParticle(Particle.EXPLOSION, loc, 3, 0.3, 0.3, 0.3, 0.0);
        world.spawnParticle(Particle.FLASH, loc, 1, 0, 0, 0, 0, Color.WHITE);
        world.spawnParticle(Particle.FIREWORK, loc, 50, 0.1, 0.1, 0.1, 0.3);
        world.spawnParticle(Particle.CRIT, loc, 40, 0.2, 0.2, 0.2, 0.4);

        int fragments = 10;
        for (int i = 0; i < fragments; i++) {
            double angle = 2 * Math.PI * i / fragments;
            double vx = Math.cos(angle) * 0.25;
            double vz = Math.sin(angle) * 0.25;
            double vy = 0.15 + Math.random() * 0.2;

            ItemDisplay display = (ItemDisplay) world.spawnEntity(loc, EntityType.ITEM_DISPLAY);
            display.setItemStack(new ItemStack(Material.SLIME_BALL));
            display.setTransformation(new Transformation(
                    new org.joml.Vector3f(0, 0, 0),
                    new org.joml.AxisAngle4f((float) (Math.random() * Math.PI * 2), 1, 1, 0),
                    new org.joml.Vector3f(0.3f, 0.3f, 0.3f),
                    new org.joml.AxisAngle4f(0, 0, 1, 0)
            ));

            Vector velocity = new Vector(vx, vy, vz);

            new BukkitRunnable() {
                final Vector vel = velocity.clone();
                final Location fragLoc = loc.clone();
                int tick = 0;

                @Override
                public void run() {
                    if (!display.isValid() || tick > 25) {
                        display.remove();
                        cancel();
                        return;
                    }

                    vel.setY(vel.getY() - 0.015);
                    vel.multiply(0.92);
                    fragLoc.add(vel);
                    display.teleport(fragLoc);

                    float scale = Math.max(0.05f, 0.3f - (tick / 25f) * 0.3f);
                    display.setTransformation(new Transformation(
                            new org.joml.Vector3f(0, 0, 0),
                            new org.joml.AxisAngle4f(tick * 0.3f, 1, 1, 0),
                            new org.joml.Vector3f(scale, scale, scale),
                            new org.joml.AxisAngle4f(0, 0, 1, 0)
                    ));

                    tick++;
                }
            }.runTaskTimer(BlueBlock.getPlugin(), 0L, 1L);
        }
    }
}
