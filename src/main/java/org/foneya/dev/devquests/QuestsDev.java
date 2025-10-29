package org.foneya.dev.devquests;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.plugin.RegisteredServiceProvider;
import net.md_5.bungee.api.ChatColor;
import net.milkbowl.vault.economy.Economy;

import java.io.File;
import java.sql.*;
import java.util.*;
import java.util.logging.Level;

public class QuestsDev extends JavaPlugin implements Listener {
    private FileConfiguration config;
    private FileConfiguration questsConfig;
    private Map<UUID, List<Quest>> playerQuests;
    private List<Quest> availableQuests;
    private Connection connection;
    private Economy economy;

    private boolean setupEconomy() {
        if (getServer().getPluginManager().getPlugin("Vault") == null) {
            getLogger().severe("Vault plugin is not installed! Please install Vault.");
            return false;
        }
        RegisteredServiceProvider<Economy> rsp = getServer().getServicesManager().getRegistration(Economy.class);
        if (rsp == null) {
            getLogger().severe("No economy service provider found! Make sure an economy plugin (like EssentialsX) is installed.");
            return false;
        }
        economy = rsp.getProvider();
        if (economy == null) {
            getLogger().severe("Failed to get economy provider from Vault!");
            return false;
        }
        getLogger().info("Successfully hooked into Vault economy!");
        return true;
    }

    @Override
    public void onEnable() {
        loadConfigurations();
        if (!initializeDatabase()) {
            getLogger().severe("Failed to initialize database. Disabling plugin.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        if (!setupEconomy()) {
            getLogger().warning("Vault not found - economy features will be disabled.");
        }
        initializeCollections();
        registerEvents();
        registerCommands();
        getLogger().info(ChatColor.AQUA + "Foneya Dev Quests enabled successfully!");
    }

    private void loadConfigurations() {
        saveDefaultConfig();
        config = getConfig();
        loadQuestsConfig();
    }

    private void initializeCollections() {
        playerQuests = new HashMap<>();
        availableQuests = loadQuestsFromConfig();
    }

    private void registerEvents() {
        getServer().getPluginManager().registerEvents(this, this);
    }

    private void registerCommands() {
        getCommand("quests").setExecutor(this);
        getCommand("questprogress").setExecutor(this);
        getCommand("qtest").setExecutor(this);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("quests")) {
            if (args.length > 0 && args[0].equalsIgnoreCase("reload")) {
                if (sender.hasPermission("quests.reload")) {
                    reloadPlugin();
                    sender.sendMessage(ChatColor.GREEN + "Quests configuration reloaded successfully!");
                    return true;
                } else {
                    sender.sendMessage(ChatColor.RED + "You don't have permission to use this command.");
                    return true;
                }
            } else if (sender instanceof Player) {
                openQuestGUI((Player) sender);
                return true;
            }
        } else if (command.getName().equalsIgnoreCase("questprogress")) {
            if (sender instanceof Player) {
                displayQuestProgress((Player) sender);
                return true;
            }
        }
        return false;
    }
    private void reloadPlugin() {
        reloadConfig();
        config = getConfig();
        loadQuestsConfig();
        availableQuests = loadQuestsFromConfig();
    }

    private void loadQuestsConfig() {
        File questsFile = new File(getDataFolder(), "quests.yml");
        if (!questsFile.exists()) {
            saveResource("quests.yml", false);
        }
        questsConfig = YamlConfiguration.loadConfiguration(questsFile);
    }

    private boolean initializeDatabase() {
        try {
            String dbFile = config.getString("database.file", "quests.db");
            connection = DriverManager.getConnection("jdbc:sqlite:" + new File(getDataFolder(), dbFile).getAbsolutePath());
            createTables();
            return true;
        } catch (SQLException e) {
            getLogger().log(Level.SEVERE, "Failed to setup database", e);
            return false;
        }
    }

    private void createTables() {
        try (Statement statement = connection.createStatement()) {
            statement.execute(
                    "CREATE TABLE IF NOT EXISTS quest_progress (" +
                            "player_uuid TEXT, " +
                            "quest_id TEXT, " +
                            "progress INTEGER, " +
                            "status TEXT, " +
                            "PRIMARY KEY (player_uuid, quest_id))"
            );
            statement.execute(
                    "CREATE TABLE IF NOT EXISTS quests (" +
                            "id TEXT PRIMARY KEY, " +
                            "name TEXT, " +
                            "description TEXT, " +
                            "type TEXT, " +
                            "target TEXT, " +
                            "required_amount INTEGER, " +
                            "progression INTEGER)"
            );
            statement.execute(
                    "CREATE TABLE IF NOT EXISTS player_progression (" +
                            "player_uuid TEXT PRIMARY KEY, " +
                            "progression INTEGER)"
            );
        } catch (SQLException e) {
            getLogger().log(Level.SEVERE, "Failed to create tables", e);
        }
    }

    private List<Quest> loadQuestsFromConfig() {
        List<Quest> quests = new ArrayList<>();
        if (questsConfig.contains("quests")) {
            for (String questId : questsConfig.getConfigurationSection("quests").getKeys(false)) {
                Quest quest = Quest.fromConfig(questsConfig, questId);
                quests.add(quest);
                updateQuestInDatabase(quest);
            }
        }
        return quests;
    }

    private void updateQuestInDatabase(Quest quest) {
        if (connection == null) {
            getLogger().severe("Database connection is not available. Operation cancelled.");
            return;
        }
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT OR REPLACE INTO quests (id, name, description, type, target, required_amount, progression) " +
                        "VALUES (?, ?, ?, ?, ?, ?, ?)")) {
            statement.setString(1, quest.getId());
            statement.setString(2, quest.getName());
            statement.setString(3, quest.getDescription());
            statement.setString(4, quest.getType());
            statement.setString(5, quest.getTarget());
            statement.setInt(6, quest.getRequiredAmount());
            statement.setInt(7, quest.getProgression());
            statement.executeUpdate();
        } catch (SQLException e) {
            getLogger().log(Level.SEVERE, "Failed to update quest in database", e);
        }
    }

    private void openQuestGUI(Player player) {
        openQuestGUI(player, 0);
    }

    private void openQuestGUI(Player player, int page) {
        String title = config.getString("gui.title", "§eДоступные квесты");
        int size = 54; 
        Inventory gui = Bukkit.createInventory(null, size, title + " - Страница " + (page + 1));

        int itemsPerPage = 45; 
        int startIndex = page * itemsPerPage;
        int endIndex = Math.min(startIndex + itemsPerPage, availableQuests.size());


        for (int i = startIndex; i < endIndex; i++) {
            gui.addItem(createQuestItem(availableQuests.get(i), player));
        }
        ItemStack filler = new ItemStack(Material.PURPLE_STAINED_GLASS_PANE);
        ItemMeta fillerMeta = filler.getItemMeta();
        fillerMeta.setDisplayName(" ");
        filler.setItemMeta(fillerMeta);


        for (int i = 45; i < 54; i++) {
            gui.setItem(i, filler);
        }

        if (page > 0) {
            ItemStack prevButton = new ItemStack(Material.ARROW);
            ItemMeta prevMeta = prevButton.getItemMeta();
            prevMeta.setDisplayName("§aПредыдущая страница");
            prevButton.setItemMeta(prevMeta);
            gui.setItem(45, prevButton);
        }

        if (endIndex < availableQuests.size()) {
            ItemStack nextButton = new ItemStack(Material.ARROW);
            ItemMeta nextMeta = nextButton.getItemMeta();
            nextMeta.setDisplayName("§aСледующая страница");
            nextButton.setItemMeta(nextMeta);
            gui.setItem(53, nextButton);
        }

        ItemStack compass = new ItemStack(Material.COMPASS);
        ItemMeta compassMeta = compass.getItemMeta();
        compassMeta.setDisplayName("§6Статистика игрока");
        List<String> lore = new ArrayList<>();
        lore.add("§7Завершено квестов: " + getCompletedQuestsCount(player));
        lore.add("§7Текущий прогресс: " + getPlayerProgression(player));
        lore.add("§7Активные квесты: " + playerQuests.getOrDefault(player.getUniqueId(), new ArrayList<>()).size());
        compassMeta.setLore(lore);
        compass.setItemMeta(compassMeta);
        gui.setItem(49, compass);

        player.openInventory(gui);
    }

    private ItemStack createQuestItem(Quest quest, Player player) {
        Material material = getQuestMaterial(getQuestStatus(player, quest));
        ItemStack questItem = new ItemStack(material);
        ItemMeta meta = questItem.getItemMeta();
        meta.setDisplayName(ChatColor.GOLD + quest.getName());

        List<String> lore = createQuestLore(quest, player);
        meta.setLore(lore);
        questItem.setItemMeta(meta);
        return questItem;
    }

    private Material getQuestMaterial(String status) {
        switch (status) {
            case "UNAVAILABLE":
                return Material.RED_CONCRETE;
            case "AVAILABLE":
                return Material.YELLOW_CONCRETE;
            case "COMPLETED":
                return Material.ORANGE_CONCRETE;
            case "FINISHED":
                return Material.LIME_CONCRETE;
            default:
                return Material.GRAY_CONCRETE;
        }
    }

    private String getLocalizedQuestType(String type) {
        switch (type.toUpperCase()) {
            case "KILL":
                return "Убийство моба";
            case "MINE":
                return "Добыча ресурсов";
            case "FISH":
                return "Рыбалка";
            case "CRAFT":
                return "Крафт предметов";
            case "PLAYTIME":
                return "Время игры";
            case "COLLECT":
                return "Сбор предметов";
            default:
                return type;
        }
    }

    private List<String> createQuestLore(Quest quest, Player player) {
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + quest.getDescription());
        lore.add(ChatColor.GRAY + "Тип: " + getLocalizedQuestType(quest.getType()));
        lore.add(ChatColor.GRAY + "Прогресс: " + generateProgressBar(getQuestProgress(player, quest), quest.getRequiredAmount()));
        lore.add(ChatColor.GREEN + "Награды:");
        quest.getRewards().forEach(reward -> lore.add(ChatColor.GRAY + "- " + formatReward(reward)));
        return lore;
    }

    private String formatReward(Reward reward) {
        switch (reward.getType().toUpperCase()) {
            case "ITEM":
                return reward.getAmount() + "x " + getLocalizedItemName(reward.getValue());
            case "MONEY":
                return reward.getAmount() + " монет";
            case "EXP":
                return reward.getAmount() + " опыта";
            case "COMMAND":
                return "Особая награда";
            default:
                return "Специальная награда";
        }
    }

    private String getLocalizedItemName(String itemId) {
        switch (itemId.toUpperCase()) {
            case "DIAMOND_SWORD":
                return "алмазный меч";
            case "DIAMOND_BLOCK":
                return "алмазный блок";
            case "NETHERITE_PICKAXE":
                return "незеритовая кирка";
            case "BOW":
                return "лук";
            case "IRON_SWORD":
                return "железный меч";
            case "TNT":
                return "динамит";
            case "TORCH":
                return "факел";
            case "ENCHANTING_TABLE":
                return "стол зачарований";
            case "BREAD":
                return "хлеб";
            case "BAKED_POTATO":
                return "печёная картошка";
            case "GOLDEN_CARROT":
                return "золотая морковь";
            case "BEETROOT_SOUP":
                return "свекольный суп";
            case "PUMPKIN_PIE":
                return "тыквенный пирог";
            case "GLISTERING_MELON_SLICE":
                return "сверкающий ломтик арбуза";
            case "SHEARS":
                return "ножницы";
            case "LEATHER":
                return "кожа";
            case "FEATHER":
                return "перо";
            case "COOKED_PORKCHOP":
                return "жареная свинина";
            case "ENDER_PEARL":
                return "эндер-жемчуг";
            case "BLAZE_ROD":
                return "стержень ифрита";
            case "GHAST_TEAR":
                return "слеза гаста";
            case "WITHER_SKELETON_SKULL":
                return "череп визер-скелета";
            default:
                return itemId.toLowerCase().replace("_", " ");
        }
    }

    private String generateProgressBar(int progress, int required) {
        int percent = (int) ((double) progress / required * 10);
        return ChatColor.GREEN + "█".repeat(Math.min(percent, 10)) +
                ChatColor.GRAY + "█".repeat(Math.max(0, 10 - percent));
    }

    private String getQuestStatus(Player player, Quest quest) {
        if (connection == null) {
            getLogger().severe("Database connection is not available. Operation cancelled.");
            return "UNAVAILABLE";
        }
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT status FROM quest_progress WHERE player_uuid = ? AND quest_id = ?")) {
            statement.setString(1, player.getUniqueId().toString());
            statement.setString(2, quest.getId());

            try (ResultSet rs = statement.executeQuery()) {
                if (rs.next()) {
                    return rs.getString("status");
                }
            }
        } catch (SQLException e) {
            getLogger().log(Level.SEVERE, "Failed to get quest status", e);
        }

        return isQuestAvailable(player, quest) ? "AVAILABLE" : "UNAVAILABLE";
    }

    private boolean isQuestAvailable(Player player, Quest quest) {
        int playerProgression = getPlayerProgression(player);
        return playerProgression >= quest.getProgression();
    }

    private int getPlayerProgression(Player player) {
        if (connection == null) {
            getLogger().severe("Database connection is not available. Operation cancelled.");
            return 0;
        }
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT progression FROM player_progression WHERE player_uuid = ?")) {
            statement.setString(1, player.getUniqueId().toString());

            try (ResultSet rs = statement.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt("progression");
                }
            }
        } catch (SQLException e) {
            getLogger().log(Level.SEVERE, "Failed to get player progression", e);
        }
        return 0;
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!event.getView().getTitle().startsWith(config.getString("gui.title", "§eДоступные квесты"))) {
            return;
        }

        event.setCancelled(true);
        if (event.getCurrentItem() == null) return;

        Player player = (Player) event.getWhoClicked();
        ItemStack clickedItem = event.getCurrentItem();
        String itemName = clickedItem.getItemMeta().getDisplayName();

        if (clickedItem.getType() == Material.ARROW) {
            int currentPage = Integer.parseInt(event.getView().getTitle().split("Страница ")[1]) - 1;
            if (itemName.equals("§aПредыдущая страница")) {
                openQuestGUI(player, currentPage - 1);
            } else if (itemName.equals("§aСледующая страница")) {
                openQuestGUI(player, currentPage + 1);
            }
            return;
        }

        String questName = ChatColor.stripColor(itemName);
        Quest selectedQuest = availableQuests.stream()
                .filter(q -> q.getName().equals(questName))
                .findFirst()
                .orElse(null);

        if (selectedQuest != null) {
            handleQuestSelection(player, selectedQuest);
        }
    }

    private void handleQuestSelection(Player player, Quest quest) {
        String status = getQuestStatus(player, quest);
        switch (status) {
            case "AVAILABLE":
                acceptQuest(player, quest);
                break;
            case "COMPLETED":
                giveReward(player, quest);
                break;
            case "UNAVAILABLE":
                player.sendMessage(config.getString("messages.quest_unavailable", "§cЭтот квест пока недоступен!"));
                break;
            case "FINISHED":
                player.sendMessage(config.getString("messages.quest_already_finished", "§cВы уже выполнили этот квест!"));
                break;
        }
        openQuestGUI(player);
    }

    private void acceptQuest(Player player, Quest quest) {
        List<Quest> playerActiveQuests = playerQuests.computeIfAbsent(player.getUniqueId(), k -> new ArrayList<>());

        if (playerActiveQuests.stream().anyMatch(q -> q.getId().equals(quest.getId()))) {
            player.sendMessage(config.getString("messages.quest_already_active", "§cЭтот квест уже активен!"));
            return;
        }

        if (playerActiveQuests.size() >= config.getInt("defaults.max_active_quests", 5)) {
            player.sendMessage(config.getString("messages.max_quests_reached", "§cВы достигли максимального количества активных квестов!"));
            return;
        }

        playerActiveQuests.add(quest);
        updateQuestStatus(player, quest, "ACTIVE");
        player.sendMessage(config.getString("messages.quest_accepted", "§aВы приняли квест: %quest_name%")
                .replace("%quest_name%", quest.getName()));
    }

    private void updateQuestStatus(Player player, Quest quest, String status) {
        if (connection == null) {
            getLogger().severe("Database connection is not available. Operation cancelled.");
            return;
        }
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO quest_progress (player_uuid, quest_id, progress, status) VALUES (?, ?, ?, ?) " +
                        "ON CONFLICT(player_uuid, quest_id) DO UPDATE SET status = ?, progress = ?")) {
            statement.setString(1, player.getUniqueId().toString());
            statement.setString(2, quest.getId());
            int progress = status.equals("ACTIVE") ? 0 : quest.getRequiredAmount();
            statement.setInt(3, progress);
            statement.setString(4, status);
            statement.setString(5, status);
            statement.setInt(6, progress);
            statement.executeUpdate();
        } catch (SQLException e) {
            getLogger().log(Level.SEVERE, "Failed to update quest status", e);
        }
    }

    private void checkQuestProgress(Player player, String type, String target, int itemCount) {
        if (!playerQuests.containsKey(player.getUniqueId())) return;

        List<Quest> completedQuests = new ArrayList<>();
        boolean questCompleted = false;

        for (Quest quest : playerQuests.get(player.getUniqueId())) {
            if (quest.getType().equals(type) && (quest.getTarget().equals(target) || quest.getTarget().equals("ANY"))) {
                if (quest.getType().equals("COLLECT")) {
                    quest.setProgress(itemCount);
                } else {
                    incrementQuestProgress(player, quest);
                    quest.setProgress(getQuestProgress(player, quest));
                }

                if (quest.isCompleted()) {
                    questCompleted = true;
                    player.sendMessage(config.getString("messages.quest_complete", "§aКвест выполнен: %quest_name%")
                            .replace("%quest_name%", quest.getName()));
                    updateQuestStatus(player, quest, "COMPLETED");
                    completedQuests.add(quest);
                }
            }
        }

        completedQuests.forEach(quest -> playerQuests.get(player.getUniqueId()).remove(quest));
    }

    private void checkQuestProgress(Player player, String type, String target) {
        checkQuestProgress(player, type, target, 1);
    }

    private void incrementQuestProgress(Player player, Quest quest) {
        if (connection == null) {
            getLogger().severe("Database connection is not available. Operation cancelled.");
            return;
        }
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO quest_progress (player_uuid, quest_id, progress) VALUES (?, ?, 1) " +
                        "ON CONFLICT(player_uuid, quest_id) DO UPDATE SET progress = progress + 1")) {
            statement.setString(1, player.getUniqueId().toString());
            statement.setString(2, quest.getId());
            statement.executeUpdate();
        } catch (SQLException e) {
            getLogger().log(Level.SEVERE, "Failed to update quest progress", e);
        }
    }

    private int getQuestProgress(Player player, Quest quest) {
        if (connection == null) {
            getLogger().severe("Database connection is not available. Operation cancelled.");
            return 0;
        }
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT progress FROM quest_progress WHERE player_uuid = ? AND quest_id = ?")) {
            statement.setString(1, player.getUniqueId().toString());
            statement.setString(2, quest.getId());

            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? rs.getInt("progress") : 0;
            }
        } catch (SQLException e) {
            getLogger().log(Level.SEVERE, "Failed to get quest progress", e);
            return 0;
        }
    }

    private void giveReward(Player player, Quest quest) {
        for (Reward reward : quest.getRewards()) {
            switch (reward.getType().toUpperCase()) {
                case "ITEM":
                    ItemStack item = new ItemStack(Material.valueOf(reward.getValue().toUpperCase()));
                    item.setAmount(reward.getAmount());
                    player.getInventory().addItem(item);
                    break;
                case "MONEY":
                    if (economy != null) {
                        economy.depositPlayer(player, reward.getAmount());
                    }
                    break;
                case "EXP":
                    player.giveExp(reward.getAmount());
                    break;
                case "COMMAND":
                    String command = reward.getValue()
                            .replace("%player%", player.getName())
                            .replace("%amount%", String.valueOf(reward.getAmount()));
                    getServer().dispatchCommand(getServer().getConsoleSender(), command);
                    break;
            }
        }
        updateQuestStatus(player, quest, "FINISHED");
        playerQuests.getOrDefault(player.getUniqueId(), new ArrayList<>()).remove(quest);
        
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE player_progression SET progression = progression + 1 WHERE player_uuid = ?")) {
            statement.setString(1, player.getUniqueId().toString());
            int updated = statement.executeUpdate();
            
            if (updated == 0) {

                try (PreparedStatement insertStatement = connection.prepareStatement(
                        "INSERT INTO player_progression (player_uuid, progression) VALUES (?, 1)")) {
                    insertStatement.setString(1, player.getUniqueId().toString());
                    insertStatement.executeUpdate();
                }
            }
        } catch (SQLException e) {
            getLogger().log(Level.SEVERE, "Failed to update player progression", e);
        }
        
        player.sendMessage(config.getString("messages.quest_reward_received", "§aВы получили награду за выполнение квеста!"));
    }

    private void updatePlayerProgression(Player player, int progression) {
        if (connection == null) {
            getLogger().severe("Database connection is not available. Operation cancelled.");
            return;
        }
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO player_progression (player_uuid, progression) VALUES (?, ?) " +
                "ON CONFLICT(player_uuid) DO UPDATE SET progression = CASE " +
                "WHEN progression < ? THEN ? ELSE progression END")) {
            statement.setString(1, player.getUniqueId().toString());
            statement.setInt(2, progression);
            statement.setInt(3, progression);
            statement.setInt(4, progression);
            statement.executeUpdate();
        } catch (SQLException e) {
            getLogger().log(Level.SEVERE, "Failed to update player progression", e);
        }
    }

    private void displayQuestProgress(Player player) {
        String title = config.getString("messages.quest_progress_title", "§eВаши текущие квесты:");
        player.sendMessage(title);

        List<Quest> activeQuests = playerQuests.getOrDefault(player.getUniqueId(), new ArrayList<>());
        if (activeQuests.isEmpty()) {
            player.sendMessage("§7У вас нет активных квестов");
            return;
        }

        for (Quest quest : activeQuests) {
            int progress = getQuestProgress(player, quest);
            int required = quest.getRequiredAmount();
            String progressBar = generateProgressBar(progress, required);
            player.sendMessage(String.format("§6%s: §7%s §7(%d/%d)",
                    quest.getName(), progressBar, progress, required));
        }
    }

    @EventHandler
    public void onEntityKill(EntityDeathEvent event) {
        if (event.getEntity().getKiller() != null) {
            checkQuestProgress(event.getEntity().getKiller(), "KILL", event.getEntityType().toString());
        }
    }

    @EventHandler
    public void onBlockBreak(BlockBreakEvent event) {
        checkQuestProgress(event.getPlayer(), "MINE", event.getBlock().getType().toString());
    }


    private int getCompletedQuestsCount(Player player) {
        if (connection == null) {
            getLogger().severe("Database connection is not available. Operation cancelled.");
            return 0;
        }
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT COUNT(*) as count FROM quest_progress WHERE player_uuid = ? AND (status = 'COMPLETED' OR status = 'FINISHED')")) {
            statement.setString(1, player.getUniqueId().toString());

            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? rs.getInt("count") : 0;
            }
        } catch (SQLException e) {
            getLogger().log(Level.SEVERE, "Failed to get completed quests count", e );
            return 0;
        }
    }

    @EventHandler
    public void onPlayerFish(org.bukkit.event.player.PlayerFishEvent event) {
        if (event.getState() == org.bukkit.event.player.PlayerFishEvent.State.CAUGHT_FISH) {
            checkQuestProgress(event.getPlayer(), "FISH", "ANY");
        }
    }

    @EventHandler
    public void onCraftItem(org.bukkit.event.inventory.CraftItemEvent event) {
        if (event.getWhoClicked() instanceof Player && event.getCurrentItem() != null) {
            Player player = (Player) event.getWhoClicked();
            checkQuestProgress(player, "CRAFT", event.getCurrentItem().getType().toString());
        }
    }

    @EventHandler
    public void onItemPickup(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player) {
            Player player = (Player) event.getEntity();
            ItemStack item = event.getItem().getItemStack();
            Material itemType = item.getType();
            int itemCount = countItemsInInventory(player, itemType);
            checkQuestProgress(player, "COLLECT", itemType.toString(), itemCount);
        }
    }

    private int countItemsInInventory(Player player, Material material) {
        return player.getInventory().all(material).values().stream()
                .mapToInt(ItemStack::getAmount)
                .sum();
    }

    private void startPlaytimeTracker() {
        getServer().getScheduler().runTaskTimer(this, () -> {
            for (Player player : getServer().getOnlinePlayers()) {
                checkQuestProgress(player, "PLAYTIME", "ANY");
            }
        }, 1200L, 1200L);
    }

    @Override
    public void onDisable() {
        if (connection != null) {
            try {
                connection.close();
            } catch (SQLException e) {
                getLogger().log(Level.SEVERE, "Failed to close database connection", e);
            }
        }
    }
}

