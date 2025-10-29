package org.foneya.dev.devquests;

import org.bukkit.configuration.file.FileConfiguration;

public class Reward {
    private String type;
    private String value;
    private int amount;

    public Reward(String type, String value, int amount) {
        this.type = type;
        this.value = value;
        this.amount = amount;
    }

    public String getType() {
        return type;
    }

    public String getValue() {
        return value;
    }

    public int getAmount() {
        return amount;
    }

    public static Reward fromConfig(FileConfiguration config, String questId, String rewardId) {
        String path = "quests." + questId + ".rewards." + rewardId + ".";
        String type = config.getString(path + "type");
        
        return new Reward(
                type,
                config.getString(path + "value"),
                config.getInt(path + "amount")
        );
    }

    @Override
    public String toString() {
        return String.format("%dx %s (%s)", amount, value, type);
    }
}