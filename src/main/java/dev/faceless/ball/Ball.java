package dev.faceless.ball;

import io.papermc.paper.event.player.PlayerArmSwingEvent;
import lombok.Getter;
import lombok.Setter;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.entity.Slime;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.UUID;

public class Ball {

    private final Slime slime;
    private Vector velocity = new Vector(0, 0, 0);

    @Getter private Player lastInteract;
    @Getter private Player secondLastInteract;

    @Getter @Setter private double m1Range = 3.0;
    @Getter @Setter private double pushRange = 1.2;
    @Getter @Setter private double sneakRange = 2.0;

    /** Downward acceleration per airborne tick (blocks/tick²). */
    @Getter @Setter private double gravity = -0.058;

    /** Horizontal speed fraction retained per grounded tick. Hard max: strictly below 1.0. */
    @Getter @Setter private double friction = 0.92;

    /** Speed fraction retained per airborne tick. Hard max: strictly below 1.0. */
    @Getter @Setter private double airDrag = 0.988;

    /**
     * Coefficient of restitution after any surface bounce (0 = dead stop, 1 = no energy loss).
     * Also used as the default restitution for ball-to-ball collisions.
     */
    @Getter @Setter private double restitution = 0.72;

    /**
     * Perpendicular speed threshold (blocks/tick) below which a bounce is killed and the
     * ball settles flat. Must be less than {@link #kickMinLift} or kicked balls never bounce.
     */
    @Getter @Setter private double bounceDeadzone = 0.09;

    /** Hard speed cap in blocks/tick. */
    @Getter @Setter private double maxSpeed = 4.0;

    /** Base speed of a ground left-click shot (blocks/tick). */
    @Getter @Setter private double kickStrong = 1.8;

    /** Base speed of an airborne volley. */
    @Getter @Setter private double kickVolley = 2.0;

    /** Base speed of a sneak pass. */
    @Getter @Setter private double kickWeak = 0.85;

    /** Speed added per push tick when walking into the ball. */
    @Getter @Setter private double kickPush = 0.22;

    /** Fraction of player velocity added to kick impulses (0–1). */
    @Getter @Setter private double kickMomentumBlend = 0.85;

    /** Fraction of player velocity added to passive push impulses (0–1). */
    @Getter @Setter private double pushMomentumBlend = 0.1;

    /** Speed fraction retained after a trap. 0 = dead stop. */
    @Getter @Setter private double trapRetention = 0.1;

    /** Vertical amplification when looking upward during a kick. */
    @Getter @Setter private double lobMultiplier = 1.45;

    /**
     * Minimum Y velocity added to every kick.
     * Must be greater than bounceDeadzone or kicked balls never bounce.
     */
    @Getter @Setter private double kickMinLift = 0.12;

    /** Fraction (0–1) that player movement direction steers the kick away from pure aim. */
    @Getter @Setter private double movementInfluence = 0.25;

    /** Fraction (0–1) that the contact point curves the kick (swerve/spin effect). */
    @Getter @Setter private double hitInfluence = 0.25;

    @Getter @Setter private SoundUtils.SoundProfile soundProfile = SoundUtils.DEFAULT;

    public Ball(int size, Location location) {
        this.slime = location.getWorld().spawn(location, Slime.class, s -> {
            s.setSize(size);
            s.setSilent(true);
            s.setInvulnerable(true);
            s.setAI(false);
            s.setGravity(false);
        });
    }

    public void tick() {
        if (!slime.getLocation().getChunk().isLoaded()) return;
        if (!Double.isFinite(velocity.getX()) || !Double.isFinite(velocity.getY()) || !Double.isFinite(velocity.getZ())) {
            velocity = new Vector(0, 0, 0);
        }

        if (velocity.lengthSquared() > maxSpeed * maxSpeed) {
            velocity = velocity.normalize().multiply(maxSpeed);
        }

        Location loc = slime.getLocation();
        Vector half = getHalfExtents();

        boolean grounded = resolveGround(loc, half.getY());
        resolveCeiling(loc, half.getY());
        resolveWalls(loc, half.getX(), half.getZ());
        applyForces(grounded);
        playRollSound(loc, grounded);

        slime.teleport(loc.add(velocity));
    }

    /**
     * Casts a ray downward from the bottom face of the AABB.
     * Corrects position so the AABB bottom rests on the surface.
     */
    private boolean resolveGround(Location loc, double halfY) {
        if (velocity.getY() > 0) return false;

        Location bottomFace = loc.clone();
        bottomFace.setY(loc.getY() - halfY);

        RayTraceResult ray = bottomFace.getWorld()
                .rayTraceBlocks(bottomFace, new Vector(0, -1, 0), Math.abs(velocity.getY()) + 0.05);

        if (ray == null) return false;

        double strength = Math.abs(velocity.getY());
        if (strength < bounceDeadzone) {
            velocity.setY(0);
        } else {
            velocity.setY(-velocity.getY() * restitution);
            if (strength > 0.4) soundProfile.bounceHard.play(loc, strength);
            else soundProfile.bounceSoft.play(loc, strength);
        }

        velocity.setX(velocity.getX() * friction);
        velocity.setZ(velocity.getZ() * friction);
        // Place bottom face exactly on the surface
        loc.setY(ray.getHitPosition().getY() + halfY + 0.01);
        return true;
    }

    /**
     * Casts a ray upward from the top face of the AABB.
     * Corrects position so the AABB top clears the ceiling.
     */
    private void resolveCeiling(Location loc, double halfY) {
        if (velocity.getY() <= 0) return;

        Location topFace = loc.clone();
        topFace.setY(loc.getY() + halfY);

        RayTraceResult ray = topFace.getWorld()
                .rayTraceBlocks(topFace, new Vector(0, 1, 0), Math.abs(velocity.getY()) + 0.05);

        if (ray == null) return;

        double strength = Math.abs(velocity.getY());
        if (strength < bounceDeadzone) {
            velocity.setY(0);
        } else {
            velocity.setY(-velocity.getY() * restitution);
            if (strength > 0.4) soundProfile.bounceSoft.play(loc, strength);
            else soundProfile.bounceHard.play(loc, strength);
        }

        // Pull top face away from the ceiling surface
        loc.setY(ray.getHitPosition().getY() - halfY - 0.01);
    }

    /**
     * Casts rays from the leading X and Z faces of the AABB.
     * Each axis is tested independently so corner collisions resolve cleanly.
     */
    private void resolveWalls(Location loc, double halfX, double halfZ) {
        if (Math.abs(velocity.getX()) > 0.01) {
            double signX = Math.signum(velocity.getX());
            // Start from the leading X face of the AABB
            Location faceX = loc.clone().add(signX * halfX, 0, 0);

            RayTraceResult ray = faceX.getWorld()
                    .rayTraceBlocks(faceX, new Vector(signX, 0, 0), Math.abs(velocity.getX()) + 0.05);
            if (ray != null) {
                BlockFace face = ray.getHitBlockFace();
                if (face == BlockFace.EAST || face == BlockFace.WEST) {
                    double strength = Math.abs(velocity.getX());
                    velocity.setX(-velocity.getX() * restitution);
                    if (strength > 0.4) soundProfile.bounceSoft.play(loc, strength);
                    else soundProfile.bounceHard.play(loc, strength);
                }
            }
        }

        if (Math.abs(velocity.getZ()) > 0.01) {
            double signZ = Math.signum(velocity.getZ());
            // Start from the leading Z face of the AABB
            Location faceZ = loc.clone().add(0, 0, signZ * halfZ);

            RayTraceResult ray = faceZ.getWorld()
                    .rayTraceBlocks(faceZ, new Vector(0, 0, signZ), Math.abs(velocity.getZ()) + 0.05);
            if (ray != null) {
                BlockFace face = ray.getHitBlockFace();
                if (face == BlockFace.NORTH || face == BlockFace.SOUTH) {
                    double strength = Math.abs(velocity.getZ());
                    velocity.setZ(-velocity.getZ() * restitution);
                    soundProfile.bounceHard.play(loc, strength);
                }
            }
        }
    }

    private void applyForces(boolean grounded) {
        if (grounded) return;
        velocity.setY(velocity.getY() + gravity);
        velocity.setX(velocity.getX() * airDrag);
        velocity.setZ(velocity.getZ() * airDrag);
    }

    private void playRollSound(Location loc, boolean grounded) {
        if (!grounded) return;
        double horizSpeed = Math.sqrt(velocity.getX() * velocity.getX() + velocity.getZ() * velocity.getZ());
        if (horizSpeed > 0.08) {
            // roll sound = p.roll = new SoundEntry(Sound.BLOCK_MOSS_STEP, 0.2f, 1.0f, 0.3f, null, 0, 0f);
            Block block = loc.clone().subtract(0, 1, 0).getBlock();
            if(block.getType().isAir()) return;
            SoundUtils.SoundEntry roll = new SoundUtils.SoundEntry(block.getBlockSoundGroup().getStepSound(), 0.2f, 1.0f, 0.3f, null, 0, 0f);
            roll.play(loc);
        }
    }

    public void onPush(PlayerMoveEvent event, Vector movementDir) {
        applyImpulse(BallUtils.buildPush(movementDir, event.getPlayer(), kickPush, pushMomentumBlend));
    }

    public void onLeftClick(PlayerArmSwingEvent event) {
        Player p = event.getPlayer();
        Vector ballCenter = getLocation().toVector();
        Vector halfExtents = getHalfExtents();

        if (!BallUtils.isPlayerOnGround(p)) {
            setVelocity(BallUtils.buildKick(p, ballCenter, halfExtents,
                    kickVolley, kickMomentumBlend * 1.3,
                    movementInfluence, hitInfluence,
                    lobMultiplier * 0.5, 0.05));
            soundProfile.kickVolley.play(slime.getLocation(), kickVolley);
        } else {
            setVelocity(BallUtils.buildKick(p, ballCenter, halfExtents,
                    kickStrong, kickMomentumBlend,
                    movementInfluence, hitInfluence,
                    lobMultiplier, kickMinLift));
            soundProfile.kickHard.play(slime.getLocation(), kickStrong);
        }

        setLastInteract(p);
    }

    public void onRightClick(PlayerInteractEntityEvent event) {
        Player p = event.getPlayer();
        Vector horizVel = p.getVelocity().clone().setY(0);

        if (horizVel.lengthSquared() > 0.01) {
            Vector redirect = p.getLocation().getDirection().clone().setY(0);
            if (redirect.lengthSquared() > 0.0001)
                setVelocity(redirect.normalize().multiply(velocity.length() * trapRetention * 1.5));
        } else {
            velocity.multiply(trapRetention);
        }

        soundProfile.trap.play(slime.getLocation());
        setLastInteract(p);
    }

    public void onSneak(PlayerToggleSneakEvent event) {
        Player p = event.getPlayer();
        Vector ballCenter = getLocation().toVector();
        Vector halfExtents = getHalfExtents();

        boolean isChip = p.getLocation().getPitch() < -10;

        setVelocity(BallUtils.buildKick(p, ballCenter, halfExtents,
                kickWeak, kickMomentumBlend,
                movementInfluence, hitInfluence,
                lobMultiplier, kickMinLift));

        if (isChip) soundProfile.kickChip.play(slime.getLocation(), kickWeak);
        else soundProfile.kickWeak.play(slime.getLocation(), kickWeak);

        setLastInteract(p);
    }

    public void onSlideTackle(PlayerToggleSneakEvent event) {
        Player p = event.getPlayer();
        Vector ballCenter = getLocation().toVector();
        Vector halfExtents = getHalfExtents();

        setVelocity(BallUtils.buildKick(p, ballCenter, halfExtents,
                kickStrong * 1.1, kickMomentumBlend * 1.5,
                movementInfluence, hitInfluence * 0.2,
                lobMultiplier * 0.4, 0.05));

        p.setVelocity(p.getLocation().getDirection().multiply(-0.4).setY(0.2));
        soundProfile.tackle.play(slime.getLocation(), kickStrong);
        setLastInteract(p);
    }

    public void applyImpulse(Vector impulse) {
        velocity.add(impulse);
    }

    public void setVelocity(Vector v) {
        this.velocity = v.clone();
    }

    public Vector getVelocity() {
        return velocity.clone();
    }

    public Location getLocation() {
        return slime.getLocation();
    }

    /**
     * Returns the AABB half-extents (halfX, halfY, halfZ) of this ball's slime hitbox.
     * Reads from the live bounding box, so the scale attribute is always reflected.
     */
    public Vector getHalfExtents() {
        return BallUtils.getHalfExtents(slime);
    }

    public void offsetPosition(Vector offset) {
        slime.teleport(slime.getLocation().add(offset));
    }

    private void setLastInteract(Player player) {
        if (lastInteract != null && !lastInteract.getUniqueId().equals(player.getUniqueId())) secondLastInteract = lastInteract;
        lastInteract = player;
    }

    public void setGlowing(boolean glowing) {
        slime.setGlowing(glowing);
    }

    public int getSize() {
        return slime.getSize();
    }

    public UUID getUniqueId() {
        return slime.getUniqueId();
    }

    public void delete() {
        slime.remove();
    }
}