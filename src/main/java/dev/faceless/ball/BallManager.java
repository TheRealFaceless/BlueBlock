package dev.faceless.ball;

import dev.faceless.events.GlobalEventHandler;
import dev.faceless.util.UComponent;
import io.papermc.paper.event.player.PlayerArmSwingEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class BallManager {
    private static final Map<UUID, Ball> ballMap = new ConcurrentHashMap<>();
    public static final int MAX_BALLS = 50;
    public static final int MAX_INTERACT_RANGE = 5;

    public static boolean createBall(int size, Location location, Player creator) {
        if (creator != null && ballMap.size() >= MAX_BALLS) {
            creator.sendActionBar(UComponent.formatMini("Max Balls Reached <red>" + ballMap.size() + "/" + MAX_BALLS));
            return false;
        }

        // Build an AABB for the incoming ball before it is spawned.
        // 0.255 * size is the standard half-extent for an unscaled slime.
        // If you later apply the scale attribute, adjust this accordingly or spawn-then-check.
        double halfExtent = 0.255 * size;
        BoundingBox newBox = new BoundingBox(
                location.getX() - halfExtent, location.getY() - halfExtent, location.getZ() - halfExtent,
                location.getX() + halfExtent, location.getY() + halfExtent, location.getZ() + halfExtent
        );

        for (Ball existing : ballMap.values()) {
            Vector eHalf = existing.getHalfExtents();
            Location eCenter = existing.getLocation();
            BoundingBox existingBox = new BoundingBox(
                    eCenter.getX() - eHalf.getX(), eCenter.getY() - eHalf.getY(), eCenter.getZ() - eHalf.getZ(),
                    eCenter.getX() + eHalf.getX(), eCenter.getY() + eHalf.getY(), eCenter.getZ() + eHalf.getZ()
            );
            if (newBox.overlaps(existingBox)) {
                if (creator != null) creator.sendMessage(UComponent.text("Too close to another ball!", NamedTextColor.RED));
                return false;
            }
        }

        Ball ball = new Ball(size, location);
        ballMap.put(ball.getUniqueId(), ball);
        if (creator != null) creator.sendActionBar(UComponent.formatMini("Placed Ball <green>" + ballMap.size() + "/" + MAX_BALLS));
        return true;
    }

    public static Ball createAndGetBall(int size, Location location) {
        if (ballMap.size() >= MAX_BALLS) return null;
        Ball ball = new Ball(size, location);
        ballMap.put(ball.getUniqueId(), ball);
        return ball;
    }

    public static void highlight(boolean highlight) {
        ballMap.values().forEach(ball -> ball.setGlowing(highlight));
    }

    public static void tickAll() {
        ballMap.forEach((uuid, ball) -> ball.tick());
        resolveAllBallCollisions();
    }

    public static List<Ball> getBalls() {
        return new ArrayList<>(ballMap.values());
    }

    private static void resolveAllBallCollisions() {
        Ball[] balls = ballMap.values().toArray(new Ball[0]);
        for (int i = 0; i < balls.length; i++) {
            for (int j = i + 1; j < balls.length; j++) {
                double restitution = (balls[i].getRestitution() + balls[j].getRestitution()) / 2.0;
                BallUtils.resolveCollision(balls[i], balls[j], restitution);

                // AABB proximity check for collision sound — play when boxes are within 0.5 blocks
                Vector posA = balls[i].getLocation().toVector();
                Vector posB = balls[j].getLocation().toVector();
                Vector extA = balls[i].getHalfExtents();
                Vector extB = balls[j].getHalfExtents();

                boolean isNearby = Math.abs(posA.getX() - posB.getX()) < extA.getX() + extB.getX() + 0.5
                        && Math.abs(posA.getY() - posB.getY()) < extA.getY() + extB.getY() + 0.5
                        && Math.abs(posA.getZ() - posB.getZ()) < extA.getZ() + extB.getZ() + 0.5;

                if (isNearby) {
                    double strength = balls[i].getVelocity().clone().subtract(balls[j].getVelocity()).length();
                    if (strength > 0.3) {
                        balls[i].getSoundProfile().ballCollision.play(balls[i].getLocation(), strength);
                    }
                }
            }
        }
    }

    public static Ball getBall(UUID ballId) { return ballMap.get(ballId); }
    public static boolean isBall(UUID ballId) { return ballMap.containsKey(ballId); }

    public static void deleteBall(UUID ballId) {
        if (isBall(ballId)) ballMap.remove(ballId).delete();
    }

    public static int deleteAll() {
        final int amount = ballMap.size();
        ballMap.forEach((uuid, ball) -> ball.delete());
        ballMap.clear();
        return amount;
    }

    public static void register() {
        GlobalEventHandler eventHandler = GlobalEventHandler.get();

        eventHandler.addListener(EntityDeathEvent.class, event -> {
            if (isBall(event.getEntity().getUniqueId())) event.setCancelled(true);
        });

        eventHandler.addListener(EntityDamageByEntityEvent.class, event -> {
            if (isBall(event.getEntity().getUniqueId())) event.setCancelled(true);
        });

        eventHandler.addListener(PlayerToggleSneakEvent.class, event -> {
            if (!event.isSneaking()) return;
            event.getPlayer().getNearbyEntities(MAX_INTERACT_RANGE, MAX_INTERACT_RANGE, MAX_INTERACT_RANGE).stream()
                    .filter(e -> isBall(e.getUniqueId()))
                    .forEach(e -> {
                        Ball ball = getBall(e.getUniqueId());
                        if (ball == null) return;
                        if (event.getPlayer().getLocation().distanceSquared(e.getLocation())
                                > ball.getSneakRange() * ball.getSneakRange()) return;
                        if (!BallUtils.isInFront(event.getPlayer(), e, 0.1)) return;

                        boolean isTackle = event.getPlayer().isSprinting()
                                && ball.getLastInteract() != null
                                && !ball.getLastInteract().getUniqueId().equals(event.getPlayer().getUniqueId());

                        if (isTackle) ball.onSlideTackle(event);
                        else ball.onSneak(event);
                    });
        });

        eventHandler.addListener(PlayerInteractEntityEvent.class, event -> {
            if (event.getHand() != EquipmentSlot.HAND) return;
            if (!isBall(event.getRightClicked().getUniqueId())) return;
            Ball ball = getBall(event.getRightClicked().getUniqueId());
            if (ball != null) ball.onRightClick(event);
        });

        eventHandler.addListener(PlayerArmSwingEvent.class, event -> {
            event.getPlayer().getNearbyEntities(MAX_INTERACT_RANGE, MAX_INTERACT_RANGE, MAX_INTERACT_RANGE).stream()
                    .filter(e -> isBall(e.getUniqueId()))
                    .forEach(e -> {
                        Ball ball = getBall(e.getUniqueId());
                        if (ball == null) return;
                        if (event.getPlayer().getLocation().distanceSquared(e.getLocation())
                                <= ball.getM1Range() * ball.getM1Range()
                                && BallUtils.isInFront(event.getPlayer(), e, 0.3)) {
                            ball.onLeftClick(event);
                        }
                    });
        });

        eventHandler.addListener(PlayerMoveEvent.class, event -> {
            Vector delta = event.getTo().toVector().subtract(event.getFrom().toVector());
            if (delta.lengthSquared() < 0.001) return;

            Vector movementDir = delta.clone();
            if (movementDir.lengthSquared() < 0.0001) return;
            movementDir.normalize();

            event.getPlayer().getNearbyEntities(MAX_INTERACT_RANGE, MAX_INTERACT_RANGE, MAX_INTERACT_RANGE).stream()
                    .filter(e -> isBall(e.getUniqueId()))
                    .forEach(e -> {
                        Ball ball = getBall(e.getUniqueId());
                        if (ball == null) return;

                        Location playerLoc = event.getPlayer().getLocation();
                        Location ballLoc = e.getLocation();
                        double distSq = playerLoc.distanceSquared(ballLoc);

                        if (distSq > ball.getPushRange() * ball.getPushRange()) return;

                        Vector toBall = ballLoc.toVector().subtract(playerLoc.toVector()).normalize();
                        if (movementDir.dot(toBall) > 0.2) {
                            ball.onPush(event, movementDir);
                        }
                    });
        });
    }
}