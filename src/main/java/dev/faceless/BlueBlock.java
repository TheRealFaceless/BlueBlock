package dev.faceless;

import dev.faceless.ball.BallManager;
import dev.faceless.commands.BallCommand;
import dev.faceless.commands.GoalCommand;
import dev.faceless.goal.GoalManager;
import dev.faceless.goal.GoalSelector;
import dev.faceless.player.PlayerManager;
import lombok.Getter;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

public class BlueBlock extends JavaPlugin {
    @Getter private static JavaPlugin plugin;

    @Override
    public void onEnable() {
        plugin = this;
        PluginUtils.init(this);
        PluginUtils.enablePackHosting();

        new BallCommand();
        new GoalCommand();
        BallManager.register();
        Bukkit.getScheduler().runTaskTimer(this, BallManager::tickAll, 0, 0);
        Bukkit.getScheduler().runTaskTimer(this, GoalManager::tickAll, 0, 0);

        PlayerManager.registerListeners();
        GoalSelector.registerListeners();
        GoalManager.loadAllPosts();
    }

    @Override
    public void onDisable() {
        BallManager.deleteAll();
        GoalManager.saveAll();
    }
}
