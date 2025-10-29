package org.foneya.dev.devquests;

import org.bukkit.configuration.file.FileConfiguration;
import java.util.ArrayList;
import java.util.List;

public class Quest {
    private String id;
    private String name;
    private String description;
    private String type;
    private String target;
    private int requiredAmount;
    private int progression;
    private List<Reward> rewards;
    private int progress;
    private boolean completed;

    public Quest(String id, String name, String description, String type, String target,
                 int requiredAmount, int progression, List<Reward> rewards) {
        this.id = id;
        this.name = name;
        this.description = description;
        this.type = type;
        this.target = target;
        this.requiredAmount = requiredAmount;
        this.progression = progression;
        this.rewards = rewards;
        this.progress = 0;
        this.completed = false;
    }

    public static Quest fromConfig(FileConfiguration config, String questId) {
        String path = "quests." + questId + ".";
        List<Reward> rewards = new ArrayList<>();

        if (config.contains(path + "rewards")) {
            for (String rewardId : config.getConfigurationSection(path + "rewards").getKeys(false)) {
                rewards.add(Reward.fromConfig(config, questId, rewardId));
            }
        }

        return new Quest(
                questId,
                config.getString(path + "name"),
                config.getString(path + "description"),
                config.getString(path + "type"),
                config.getString(path + "target"),
                config.getInt(path + "required_amount"),
                config.getInt(path + "progression"),
                rewards
        );
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public String getType() {
        return type;
    }

    public String getTarget() {
        return target;
    }

    public int getRequiredAmount() {
        return requiredAmount;
    }

    public List<Reward> getRewards() {
        return rewards;
    }

    public int getProgress() {
        return progress;
    }

    public int getProgression() {
        return progression;
    }

    public void setProgress(int progress) {
        this.progress = progress;
    }

    public boolean isCompleted() {
        return progress >= requiredAmount;
    }

    public void setCompleted(boolean completed) {
        this.completed = completed;
    }
    @Override
    public String toString() {
        return String.format("%s (%s) - %d/%d", name, type, progress, requiredAmount);
    }
}

