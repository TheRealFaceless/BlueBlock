package dev.faceless.goal;

import dev.faceless.events.GlobalEventHandler;
import dev.faceless.region.Region3d;
import dev.faceless.util.UComponent;
import lombok.Getter;
import lombok.Setter;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class GoalSelector {
    private static final Map<UUID, SelectionData> selectionMap = new ConcurrentHashMap<>();

    public static void startSelection(Player player) {
        if(selectionMap.containsKey(player.getUniqueId())) {
            player.sendMessage(UComponent.text("Already creating a goal post!"));
            return;
        }
        selectionMap.put(player.getUniqueId(), new SelectionData());
        player.sendMessage("Select a region M1|M2");
    }

    public static void setPos1(Player player, Location pos1) {
        if(!selectionMap.containsKey(player.getUniqueId())) {
            player.sendMessage(UComponent.text("Run /goal createpost first!"));
            return;
        }
        SelectionData selectionData = selectionMap.get(player.getUniqueId());
        selectionData.setPos1(pos1);

        player.sendActionBar(UComponent.text("Pos 1 selected!", NamedTextColor.GREEN));
        if(selectionData.pos1 != null && selectionData.pos2 != null) {
            player.sendMessage(UComponent.text("Run /goal savepost to save!", NamedTextColor.GRAY));
        }
    }

    public static void setPos2(Player player, Location pos2) {
        if(!selectionMap.containsKey(player.getUniqueId())) {
            player.sendMessage(UComponent.text("Run /goal createpost first!"));
            return;
        }
        SelectionData selectionData = selectionMap.get(player.getUniqueId());
        selectionData.setPos2(pos2);

        player.sendActionBar(UComponent.text("Pos 2 selected!", NamedTextColor.GREEN));
        if(selectionData.pos1 != null && selectionData.pos2 != null) {
            player.sendMessage(UComponent.text("Run /goal savepost to save!", NamedTextColor.GRAY));
        }
    }

    public static void saveSelection(Player player, String name, GoalPost.PostType postType) {
        if(!selectionMap.containsKey(player.getUniqueId())) {
            player.sendMessage(UComponent.text("Run /goal createpost first!"));
            return;
        }
        SelectionData selectionData = selectionMap.get(player.getUniqueId());
        if(selectionData.pos1 == null || selectionData.pos2 == null) {
            player.sendMessage("Please select a region first M1|M2");
            return;
        }
        Region3d region3d = new Region3d(name, selectionData.pos1, selectionData.pos2);
        GoalManager.registerPost(player, region3d, postType);
        selectionMap.remove(player.getUniqueId());
    }

    public static void registerListeners() {
        GlobalEventHandler eventHandler = GlobalEventHandler.get();

        eventHandler.addListener(PlayerInteractEvent.class, event -> {
            Player player = event.getPlayer();
            if(event.getHand() == null) return;
            if(selectionMap.containsKey(player.getUniqueId())) {
                if(event.getClickedBlock() == null) return;
                if(!event.getHand().equals(EquipmentSlot.HAND)) return;
                switch (event.getAction()) {
                    case LEFT_CLICK_BLOCK -> setPos1(player, event.getClickedBlock().getLocation());
                    case RIGHT_CLICK_BLOCK -> setPos2(player, event.getClickedBlock().getLocation());
                }

                event.setCancelled(true);
            }
        });

        eventHandler.addListener(PlayerQuitEvent.class, event -> {
            selectionMap.remove(event.getPlayer().getUniqueId());
        });
    }

    @Getter @Setter
    private static class SelectionData {
        private Location pos1;
        private Location pos2;
    }
}
