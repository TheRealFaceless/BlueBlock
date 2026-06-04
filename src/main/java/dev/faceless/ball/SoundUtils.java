package dev.faceless.ball;

import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;

public final class SoundUtils {

    private SoundUtils() {}

    /**
     * A named sound+particle profile for a single gameplay event.
     * Volume and pitch are base values — some methods apply strength-based scaling on top.
     */
    public record SoundEntry(Sound sound, float volume, float basePitch, float pitchVariance, Particle particle, int particleCount, float particleSpread) {

        /** Plays this entry at the given location with no strength scaling. */
        public void play(Location loc) {
            play(loc, 1.0);
        }

        /**
         * Plays this entry at the given location, scaling volume and pitch by strength.
         *
         * @param strength 0–1+ multiplier; 1.0 = base values, higher = louder and higher-pitched
         */
        public void play(Location loc, double strength) {
            World w = loc.getWorld();
            float vol = (float) Math.min(3.0, volume * (0.6 + strength * 0.7));
            float pitch = (float) Math.max(0.5, Math.min(2.0, basePitch + strength * 0.4 + (Math.random() - 0.5) * pitchVariance));
            w.playSound(loc, sound, vol, pitch);
            if (particle != null && particleCount > 0) {
                w.spawnParticle(particle, loc, particleCount, particleSpread, particleSpread, particleSpread, strength * 0.05);
            }
        }
    }

    /**
     * A full set of sound+effect entries for every ball event.
     * All fields have sensible defaults via {@link SoundProfile#defaultProfile()}.
     * Override individual entries per ball for custom feel.
     */
    public static class SoundProfile {

        public SoundEntry kickHard;
        public SoundEntry kickVolley;
        public SoundEntry kickWeak;
        public SoundEntry kickChip;
        public SoundEntry tackle;
        public SoundEntry trap;
        public SoundEntry bounceHard;
        public SoundEntry bounceSoft;
        public SoundEntry ballCollision;

        private SoundProfile() {}

        /**
         * Returns the shared default profile used by all balls unless overridden.
         * Tuned for a football feel: thuddy kicks, soft wool bounces, sharp tackles.
         */
        public static SoundProfile defaultProfile() {
            SoundProfile p = new SoundProfile();
            p.kickHard = new SoundEntry(Sound.ENTITY_FIREWORK_ROCKET_LARGE_BLAST_FAR, 2.0f, 0.5f, 0.1f, Particle.CRIT, 40, 0.2f);
            p.kickVolley = new SoundEntry(Sound.ENTITY_FIREWORK_ROCKET_LARGE_BLAST_FAR, 2.2f, 0.6f, 0.1f, Particle.SWEEP_ATTACK, 8, 0.3f);
            p.kickWeak = new SoundEntry(Sound.ENTITY_PLAYER_SMALL_FALL, 1.2f, 1.2f, 0.15f, Particle.CRIT, 15, 0.15f);
            p.kickChip = new SoundEntry(Sound.ENTITY_PLAYER_SMALL_FALL, 1.0f, 1.6f, 0.1f, Particle.CLOUD, 10, 0.2f);
            p.tackle = new SoundEntry(Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1.8f, 0.8f, 0.15f, Particle.SWEEP_ATTACK, 12, 0.4f);
            p.trap = new SoundEntry(Sound.BLOCK_WOOL_HIT, 1.0f, 1.4f, 0.1f, Particle.POOF, 8, 0.1f);
            p.bounceHard = new SoundEntry(Sound.BLOCK_WOOL_HIT, 1.5f, 1.6f, 0.2f, Particle.POOF, 5, 0.1f);
            p.bounceSoft = new SoundEntry(Sound.BLOCK_WOOL_HIT, 0.8f, 1.0f, 0.15f, null, 0, 0f);
            p.ballCollision = new SoundEntry(Sound.BLOCK_WOOL_HIT, 1.2f, 1.3f, 0.15f, Particle.CRIT, 10, 0.15f);

            return p;
        }

        /** Returns a deep copy of this profile so per-ball overrides don't affect the default. */
        public SoundProfile copy() {
            SoundProfile copy = new SoundProfile();
            copy.kickHard = this.kickHard;
            copy.kickVolley = this.kickVolley;
            copy.kickWeak = this.kickWeak;
            copy.kickChip = this.kickChip;
            copy.tackle = this.tackle;
            copy.trap = this.trap;
            copy.bounceHard = this.bounceHard;
            copy.bounceSoft = this.bounceSoft;
            copy.ballCollision = this.ballCollision;
            return copy;
        }
    }

    public static final SoundProfile DEFAULT = SoundProfile.defaultProfile();
}