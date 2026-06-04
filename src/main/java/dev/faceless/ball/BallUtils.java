package dev.faceless.ball;

import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Slime;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.stream.Stream;

public final class BallUtils {

    private BallUtils() {}

    /**
     * Returns the AABB half-extents of the slime's bounding box as (halfX, halfY, halfZ).
     * Reads from the slime's actual BoundingBox, so the scale attribute and any other
     * size modifiers are accounted for automatically.
     */
    public static Vector getHalfExtents(Slime slime) {
        BoundingBox bb = slime.getBoundingBox();
        return new Vector(
                bb.getWidthX() / 2.0,
                bb.getHeight() / 2.0,
                bb.getWidthZ() / 2.0
        );
    }

    /**
     * Casts a ray from the player's eye to find the contact point on the ball surface,
     * returning the outward normal at that point for swerve / curve calculation.
     * <p>
     * Uses the average of the horizontal half-extents as a sphere radius for this
     * calculation — fully axis-locked AABB normals would make swerve feel binary and
     * unnatural, so a smooth sphere approximation is intentional here.
     */
    public static Vector hitNormal(Player player, Vector ballCenter, Vector halfExtents) {
        Vector eye = player.getEyeLocation().toVector();
        Vector dir = player.getLocation().getDirection().clone().normalize();
        double radius = (halfExtents.getX() + halfExtents.getZ()) / 2.0;

        Vector oc = eye.clone().subtract(ballCenter);
        double b = 2.0 * oc.dot(dir);
        double c = oc.dot(oc) - radius * radius;
        double disc = b * b - 4.0 * c;

        if (disc < 0) return dir.clone();

        double t = (-b - Math.sqrt(disc)) / 2.0;
        if (t < 0) t = (-b + Math.sqrt(disc)) / 2.0;
        if (t < 0) return dir.clone();

        Vector hit = eye.clone().add(dir.clone().multiply(t)).subtract(ballCenter);
        return hit.lengthSquared() < 0.0001 ? dir.clone() : hit.normalize();
    }

    /**
     * Builds the kick impulse vector from three blended directional inputs:
     * look direction, player movement direction, and the surface normal at the hit point.
     * <p>
     * {@code movementInfluence} and {@code hitInfluence} must sum to ≤ 1.0 or the
     * look direction gets no weight and kicks feel unresponsive to aim.
     *
     * @param player            the kicking player
     * @param ballCenter        world position of the ball center
     * @param halfExtents       AABB half-extents (halfX, halfY, halfZ) of the ball
     * @param power             base speed magnitude in blocks/tick
     * @param momentumBlend     fraction of player velocity added on top (0–1)
     * @param movementInfluence fraction steering by player movement direction (0–1)
     * @param hitInfluence      fraction steering by off-center contact (0–1); produces swerve
     * @param lobMultiplier     vertical amplification when looking upward
     * @param minLift           minimum Y velocity added to every kick; must exceed bounceDeadzone
     */
    public static Vector buildKick(Player player, Vector ballCenter, Vector halfExtents,
                                   double power, double momentumBlend,
                                   double movementInfluence, double hitInfluence,
                                   double lobMultiplier, double minLift) {
        float pitch = player.getLocation().getPitch();
        Vector playerVel = player.getVelocity().clone();

        Vector horiz = safeHorizontal(player);

        if (movementInfluence > 0) {
            Vector movement = playerVel.clone().setY(0);
            if (movement.lengthSquared() > 0.0001)
                horiz = blend(horiz, movement.normalize(), movementInfluence);
        }

        if (hitInfluence > 0) {
            Vector normal = hitNormal(player, ballCenter, halfExtents);
            Vector horizNormal = new Vector(normal.getX(), 0, normal.getZ());
            if (horizNormal.lengthSquared() > 0.0001)
                horiz = blend(horiz, horizNormal.normalize(), hitInfluence);
        }

        double horizontal = Math.cos(Math.toRadians(pitch));
        double vertical = -Math.sin(Math.toRadians(pitch));

        Vector kick = horiz.normalize().multiply(power * horizontal);
        kick.setY(vertical * power * lobMultiplier + minLift);
        kick.add(playerVel.multiply(momentumBlend));

        return kick;
    }

    /**
     * Builds a push impulse from the player's actual movement direction this tick,
     * not their look direction.
     *
     * @param movementDir     normalized direction the player moved this tick
     * @param player          the pushing player
     * @param power           base push speed in blocks/tick
     * @param momentumBlend   fraction of player velocity added to the push (0–1)
     */
    public static Vector buildPush(Vector movementDir, Player player, double power, double momentumBlend) {
        return movementDir.clone()
                .multiply(power)
                .add(player.getVelocity().clone().multiply(momentumBlend));
    }

    /**
     * Resolves an AABB collision between two balls using the Separating Axis Theorem.
     * <p>
     * All three axes are tested; the one with minimum penetration depth determines the
     * collision normal. Positions are separated evenly, then velocity components along
     * that axis are exchanged and scaled by restitution. Equal mass is assumed.
     * No-ops if the boxes are not overlapping or are already separating.
     *
     * @param restitution coefficient of restitution — 0 = fully inelastic, 1 = fully elastic
     */
    public static void resolveCollision(Ball a, Ball b, double restitution) {
        Vector posA = a.getLocation().toVector();
        Vector posB = b.getLocation().toVector();
        Vector extA = a.getHalfExtents();
        Vector extB = b.getHalfExtents();

        double dx = posB.getX() - posA.getX();
        double dy = posB.getY() - posA.getY();
        double dz = posB.getZ() - posA.getZ();

        double overlapX = (extA.getX() + extB.getX()) - Math.abs(dx);
        double overlapY = (extA.getY() + extB.getY()) - Math.abs(dy);
        double overlapZ = (extA.getZ() + extB.getZ()) - Math.abs(dz);

        // Any axis clear means no AABB overlap
        if (overlapX <= 0 || overlapY <= 0 || overlapZ <= 0) return;

        // Resolve on the axis of minimum penetration
        Vector axis;
        double penetration;

        if (overlapX <= overlapY && overlapX <= overlapZ) {
            penetration = overlapX;
            axis = new Vector(Math.signum(posA.getX() - posB.getX()), 0, 0);
        } else if (overlapY <= overlapX && overlapY <= overlapZ) {
            penetration = overlapY;
            axis = new Vector(0, Math.signum(posA.getY() - posB.getY()), 0);
        } else {
            penetration = overlapZ;
            axis = new Vector(0, 0, Math.signum(posA.getZ() - posB.getZ()));
        }

        // Separate positions evenly
        a.offsetPosition(axis.clone().multiply(penetration * 0.5));
        b.offsetPosition(axis.clone().multiply(-penetration * 0.5));

        // Exchange velocities along collision axis (equal mass impulse)
        Vector velA = a.getVelocity();
        Vector velB = b.getVelocity();

        double relVel = (velA.getX() - velB.getX()) * axis.getX()
                + (velA.getY() - velB.getY()) * axis.getY()
                + (velA.getZ() - velB.getZ()) * axis.getZ();

        if (relVel >= 0) return; // Already separating, nothing to do

        // j = -(1 + e) * relVel / 2  (equal mass, so divided by 2)
        double impulse = relVel * (1.0 + restitution) * 0.5;
        a.setVelocity(velA.subtract(axis.clone().multiply(impulse)));
        b.setVelocity(velB.add(axis.clone().multiply(impulse)));
    }

    public static boolean isInFront(Player player, Entity entity) {
        return isInFront(player, entity, 0.7);
    }

    public static boolean isInFront(Player player, Entity entity, double threshold) {
        Vector toEntity = entity.getLocation().toVector()
                .subtract(player.getLocation().toVector());
        if (toEntity.lengthSquared() < 0.001) return true;
        return player.getLocation().getDirection().dot(toEntity.normalize()) > threshold;
    }

    private static Vector safeHorizontal(Player player) {
        Vector look = player.getLocation().getDirection();
        Vector horiz = new Vector(look.getX(), 0, look.getZ());
        if (horiz.lengthSquared() < 0.001) {
            double yaw = Math.toRadians(player.getLocation().getYaw());
            return new Vector(-Math.sin(yaw), 0, Math.cos(yaw));
        }
        return horiz.normalize();
    }

    private static Vector blend(Vector a, Vector b, double t) {
        Vector result = a.clone().multiply(1.0 - t).add(b.clone().multiply(t));
        return result.lengthSquared() < 0.0001 ? a.clone() : result.normalize();
    }

    public static boolean isPlayerOnGround(Player player) {
        if (player.isFlying()) return false;
        if (player.getVelocity().getY() > 0.1) return false;

        Location loc = player.getLocation().clone().subtract(0, 0.1, 0);
        double w = 0.3;

        return Stream.of(
                loc,
                loc.clone().add( w, 0,  0),
                loc.clone().add(-w, 0,  0),
                loc.clone().add( 0, 0,  w),
                loc.clone().add( 0, 0, -w),
                loc.clone().add( w, 0,  w),
                loc.clone().add(-w, 0,  w),
                loc.clone().add( w, 0, -w),
                loc.clone().add(-w, 0, -w)
        ).anyMatch(p -> p.getBlock().getType().isSolid());
    }
}