package dev.faceless.player;

import dev.faceless.BlueBlock;
import dev.faceless.events.GlobalEventHandler;
import dev.faceless.ball.Ball;
import dev.faceless.ball.BallManager;
import dev.faceless.ball.BallUtils;
import dev.faceless.util.PDCStringAdapter;
import dev.faceless.util.UComponent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Dispenser;
import org.bukkit.block.data.Directional;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerToggleFlightEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class PlayerManager {
    private static final NamespacedKey BALL_KEY = new NamespacedKey(BlueBlock.getPlugin(), "football");

    private static final double jumpHorizontalPower = 1.0;
    private static final double jumpVerticalPower = 1.2;
    private static final int rechargeCooldownTicks = 60;

    private static final Set<UUID> inDoubleJump = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, BukkitRunnable> trailTasks = new ConcurrentHashMap<>();
    private static final Map<UUID, BukkitRunnable> actionBarTasks = new ConcurrentHashMap<>();

    public static void registerListeners() {
        GlobalEventHandler eventHandler = GlobalEventHandler.get();

        eventHandler.addListener(PlayerToggleFlightEvent.class, event -> {
            Player player = event.getPlayer();
            if (isExempt(player)) return;

            event.setCancelled(true);
            inDoubleJump.add(player.getUniqueId());

            player.setVelocity(player.getLocation().getDirection().multiply(jumpHorizontalPower).setY(jumpVerticalPower));
            player.getWorld().playSound(player.getLocation(), Sound.ENTITY_BAT_TAKEOFF, 0.8f, 1.4f);
            player.getWorld().playSound(player.getLocation(), Sound.ENTITY_BREEZE_JUMP, 0.5f, 1.2f);

            spawnJumpRing(player);
            startTrail(player);
            player.setAllowFlight(false);
            player.setFallDistance(0);

            new BukkitRunnable() {
                @Override
                public void run() {
                    if (!player.isOnline()) { inDoubleJump.remove(player.getUniqueId()); cancel(); return; }
                    if (!inDoubleJump.contains(player.getUniqueId())) { cancel(); return; }
                    if (BallUtils.isPlayerOnGround(player)) {
                        inDoubleJump.remove(player.getUniqueId());
                        stopTrail(player);
                        startRechargeCountdown(player);
                        cancel();
                    }
                }
            }.runTaskTimer(BlueBlock.getPlugin(), 5L, 2L);
        });

        eventHandler.addListener(PlayerMoveEvent.class, event -> {
            Player player = event.getPlayer();
            if (isExempt(player)) return;

            if (BallUtils.isPlayerOnGround(player)
                    && !inDoubleJump.contains(player.getUniqueId())
                    && !actionBarTasks.containsKey(player.getUniqueId())) {
                player.setAllowFlight(true);
            }
        });

        eventHandler.addListener(BlockBreakEvent.class, event -> {
            Player player = event.getPlayer();
            if (!player.isOp() || player.getGameMode() != GameMode.CREATIVE) {
                event.setCancelled(true);
            }
        });

        eventHandler.addListener(BlockPlaceEvent.class, event -> {
            Player player = event.getPlayer();
            if (!player.isOp() || player.getGameMode() != GameMode.CREATIVE) {
                event.setCancelled(true);
            }
        });

        eventHandler.addListener(PlayerInteractEvent.class, event -> {
            Action action = event.getAction();
            if (action != Action.RIGHT_CLICK_BLOCK) return;
            assert event.getClickedBlock() != null;
            if(event.getClickedBlock().getType().name().endsWith("_SIGN")) {
                if (!event.getPlayer().isOp() || event.getPlayer().getGameMode() != GameMode.CREATIVE) {
                    event.setCancelled(true);
                    return;
                }
            }

            Player player = event.getPlayer();

            ItemStack item = player.getInventory().getItemInMainHand();
            EquipmentSlot hand = EquipmentSlot.HAND;


            if(item.getType().isAir()) {
                item = player.getInventory().getItemInOffHand();
                hand = EquipmentSlot.OFF_HAND;
            }

            if(event.getHand() != hand) return;
            if (item.getType().isAir() || !isBallItem(item)) return;
            ItemMeta meta = item.getItemMeta();
            PDCStringAdapter adapter = new PDCStringAdapter(meta.getPersistentDataContainer(), BALL_KEY);
            int size = getBallSize(adapter);

            Location spawnLoc = event.getClickedBlock().getLocation().add(0.5, 1.0, 0.5);

            Block spawnBlock = spawnLoc.getBlock();
            Block aboveBlock = spawnLoc.clone().add(0, 1, 0).getBlock();

            if (!spawnBlock.getCollisionShape().getBoundingBoxes().isEmpty()
                    || !aboveBlock.getCollisionShape().getBoundingBoxes().isEmpty()) {
                player.sendMessage(UComponent.text("Not enough space to place ball here!", NamedTextColor.RED));
                event.setCancelled(true);
                return;
            }

            boolean success = BallManager.createBall(size, spawnLoc, player);

            if (player.getGameMode() != GameMode.CREATIVE && success) {
                item.setAmount(item.getAmount() - 1);

                if (event.getHand() == EquipmentSlot.HAND) {
                    player.getInventory().setItemInMainHand(item);
                    player.swingHand(EquipmentSlot.HAND);
                } else {
                    player.getInventory().setItemInOffHand(item);
                    player.swingHand(EquipmentSlot.OFF_HAND);
                }
            }
            event.setCancelled(true);
        });

        eventHandler.addListener(PlayerSwapHandItemsEvent.class, event -> {
            Player player = event.getPlayer();

            RayTraceResult result = player.getWorld().rayTraceEntities(
                    player.getEyeLocation(),
                    player.getLocation().getDirection(),
                    4.0,
                    entity -> BallManager.isBall(entity.getUniqueId())
            );

            if (result == null) return;
            Entity hit = result.getHitEntity();
            if (hit == null) return;

            Ball ball = BallManager.getBall(hit.getUniqueId());
            if (ball == null) return;

            event.setCancelled(true);
            BallManager.deleteBall(ball.getUniqueId());

            player.getInventory().addItem(createBallItem(ball.getSize()));

            player.getWorld().playSound(hit.getLocation(), Sound.ENTITY_ITEM_PICKUP, 1.2f, 1.7f);
        });

        eventHandler.addListener(EntityDamageEvent.class, event -> {
            if (event.getEntity() instanceof Player) {
                event.setCancelled(true);
            }

            if (event.getCause() == EntityDamageEvent.DamageCause.VOID) {
                event.setCancelled(true);
                event.getEntity().teleport(event.getEntity().getWorld().getSpawnLocation());
            }
        });

        eventHandler.addListener(BlockDispenseEvent.class, event -> {
            if (event.getBlock().getType() != Material.DISPENSER) return;
            if (!isBallItem(event.getItem())) return;

            event.setCancelled(true);

            Dispenser dispenser = (Dispenser) event.getBlock().getState();
            BlockFace facing = ((Directional) event.getBlock().getBlockData()).getFacing();
            Location spawnLoc = event.getBlock().getLocation().add(0.5, 0.5, 0.5).add(facing.getModX(), facing.getModY(), facing.getModZ());

            for (ItemStack item : dispenser.getInventory().getContents()) {
                if (!isBallItem(item)) continue;

                ItemMeta meta = item.getItemMeta();
                PDCStringAdapter adapter = new PDCStringAdapter(meta.getPersistentDataContainer(), BALL_KEY);
                int size = getBallSize(adapter);

                Ball ball = BallManager.createAndGetBall(size, spawnLoc);
                if (ball == null) continue;

                Vector direction = new Vector(facing.getModX(), facing.getModY(), facing.getModZ()).normalize();
                direction.add(new Vector(
                        (Math.random() - 0.5) * 0.3,
                        (Math.random() - 0.5) * 0.3,
                        (Math.random() - 0.5) * 0.3
                ));
                ball.setVelocity(direction.multiply(1.2 + Math.random() * 0.6));

                item.setAmount(item.getAmount() - 1);
                // return; // not returning causes multiple balls to be shot if multiple exist
            }
        });
    }

    public static boolean isBallItem(ItemStack item) {
        if (item == null || item.getType() != Material.SLIME_BALL) return false;
        if (!item.hasItemMeta()) return false;

        ItemMeta meta = item.getItemMeta();
        return meta.getPersistentDataContainer().has(BALL_KEY, PersistentDataType.STRING);
    }

    public static ItemStack createBallItem(int size) {
        ItemStack item = new ItemStack(Material.SLIME_BALL);
        ItemMeta meta = item.getItemMeta();

        meta.displayName(UComponent.text("Football"));
        PDCStringAdapter adapter = new PDCStringAdapter(meta.getPersistentDataContainer(), BALL_KEY);
        adapter.putString("size", String.valueOf(size));
        adapter.build();

        item.setItemMeta(meta);
        return item;
    }

    private static int getBallSize(PDCStringAdapter adapter) {
        String sizeStr = adapter.getString("size");
        if (sizeStr == null) return 1;

        try {
            return Integer.parseInt(sizeStr);
        } catch (NumberFormatException e) {
            return 1;
        }
    }

    private static void spawnJumpRing(Player player) {
        Location center = player.getLocation().clone().add(0, 0.1, 0);
        int points = 36;
        double radius = 0.7;
        for (int i = 0; i < points; i++) {
            double angle = 2 * Math.PI * i / points;
            center.getWorld().spawnParticle(Particle.CLOUD,
                    center.clone().add(Math.cos(angle) * radius, 0, Math.sin(angle) * radius),
                    1, 0.01, 0.01, 0.01, 0.0);
            center.getWorld().spawnParticle(Particle.CRIT,
                    center.clone().add(Math.cos(angle) * radius, 0, Math.sin(angle) * radius),
                    1, 0.01, 0.01, 0.01, 0.01);
        }
    }

    private static void startTrail(Player player) {
        stopTrail(player);

        BukkitRunnable trail = new BukkitRunnable() {
            @Override
            public void run() {
                if (!player.isOnline()) { cancel(); return; }
                Location feet = player.getLocation().clone().add(0, 0.1, 0);
                double speed = player.getVelocity().length();
                boolean ascending = player.getVelocity().getY() > 0;

                if (ascending) {
                    feet.getWorld().spawnParticle(Particle.CRIT, feet, 1, 0, 0, 0, 0.02 + speed * 0.05);
                    feet.getWorld().spawnParticle(Particle.CLOUD, feet, 1, 0, 0, 0, 0.01);
                } else {
                    feet.getWorld().spawnParticle(Particle.CRIT, feet, 1, 0, 0, 0, 0.01 + speed * 0.03);
                    feet.getWorld().spawnParticle(Particle.POOF, feet, 1, 0, 0, 0, 0.0);
                }
            }
        };

        trail.runTaskTimer(BlueBlock.getPlugin(), 0L, 1L);
        trailTasks.put(player.getUniqueId(), trail);
    }

    private static void stopTrail(Player player) {
        BukkitRunnable existing = trailTasks.remove(player.getUniqueId());
        if (existing != null) existing.cancel();
    }

    private static void startRechargeCountdown(Player player) {
        BukkitRunnable existing = actionBarTasks.remove(player.getUniqueId());
        if (existing != null) existing.cancel();

        BukkitRunnable task = new BukkitRunnable() {
            int remaining = rechargeCooldownTicks;

            @Override
            public void run() {
                if (!player.isOnline()) { cancel(); return; }

                if (remaining > 0) {
                    player.sendActionBar(buildCooldownBar(remaining, rechargeCooldownTicks));
                    remaining--;
                } else {
                    actionBarTasks.remove(player.getUniqueId());
                    player.setAllowFlight(true);
                    player.sendActionBar(Component.text("Jump ready", NamedTextColor.GREEN));
                    //player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.6f, 1.8f);
                    cancel();
                }
            }
        };

        task.runTaskTimer(BlueBlock.getPlugin(), 0L, 1L);
        actionBarTasks.put(player.getUniqueId(), task);
    }

    private static Component buildCooldownBar(int remaining, int total) {
        int segments = 10;
        int filled = (int) Math.ceil((remaining / (double) total) * segments);

        Component bar = Component.empty();
        for (int i = 0; i < segments; i++) {
            boolean isFilled = i < filled;
            bar = bar.append(Component.text(isFilled ? "█" : "░",
                    isFilled ? NamedTextColor.RED : NamedTextColor.DARK_GRAY));
        }

        double seconds = Math.ceil(remaining / 20.0);
        return Component.text("Jump recharging  ", NamedTextColor.GRAY)
                .append(bar)
                .append(Component.text("  " + (int) seconds + "s", NamedTextColor.YELLOW));
    }


    private static boolean isExempt(Player player) {
        return player.getGameMode() == GameMode.CREATIVE || player.getGameMode() == GameMode.SPECTATOR;
    }
}

