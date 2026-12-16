package pl.pvpbots;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class PvPBotsPlugin extends JavaPlugin {
    private NamespacedKey botKey;
    private BukkitTask aiTask;

    @Override
    public void onEnable() {
        botKey = new NamespacedKey(this, "pvpbot");
        getLogger().info("PvPBotsAI 1.0.0 enabled.");
        aiTask = Bukkit.getScheduler().runTaskTimer(this, this::tickBots, 10L, 10L);
    }

    @Override
    public void onDisable() {
        if (aiTask != null) aiTask.cancel();
        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : world.getEntities()) {
                if (isBot(entity)) entity.remove();
            }
        }
    }

    private boolean isBot(Entity entity) {
        return entity instanceof Zombie z
                && z.getPersistentDataContainer().has(botKey, PersistentDataType.BYTE);
    }

    private List<Zombie> getBots() {
        List<Zombie> bots = new ArrayList<>();
        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : world.getEntities()) {
                if (isBot(entity)) bots.add((Zombie) entity);
            }
        }
        return bots;
    }

    private void tickBots() {
        List<Zombie> bots = getBots();
        for (Zombie bot : bots) {
            if (bot.isDead() || !bot.isValid()) continue;

            LivingEntity target = findTarget(bot, bots);
            if (target == null) {
                bot.setTarget(null);
                continue;
            }

            bot.setTarget(target);
            // Keep the bot aggressive without letting it burn in daylight.
            bot.setShouldBurnInDay(false);
            if (bot.getLocation().distanceSquared(target.getLocation()) <= 3.2 * 3.2
                    && bot.hasLineOfSight(target)) {
                // Vanilla mob AI performs the actual melee hit and pathfinding.
                // This plugin selects targets and equips the bot; it does not fake player packets.
            }
        }
    }

    private LivingEntity findTarget(Zombie bot, List<Zombie> bots) {
        double maxDistanceSq = 24 * 24;
        LivingEntity best = null;
        double bestDistance = maxDistanceSq;

        for (Zombie other : bots) {
            if (other.equals(bot) || other.isDead() || !other.getWorld().equals(bot.getWorld())) continue;
            double d = bot.getLocation().distanceSquared(other.getLocation());
            if (d < bestDistance) {
                best = other;
                bestDistance = d;
            }
        }
        for (Player player : bot.getWorld().getPlayers()) {
            if (player.isDead() || player.getGameMode().name().equals("SPECTATOR")) continue;
            double d = bot.getLocation().distanceSquared(player.getLocation());
            if (d < bestDistance) {
                best = player;
                bestDistance = d;
            }
        }
        return best;
    }

    private void equip(Zombie bot) {
        EntityEquipment equipment = bot.getEquipment();
        if (equipment == null) return;
        equipment.setHelmet(new ItemStack(Material.NETHERITE_HELMET));
        equipment.setChestplate(new ItemStack(Material.NETHERITE_CHESTPLATE));
        equipment.setLeggings(new ItemStack(Material.NETHERITE_LEGGINGS));
        equipment.setBoots(new ItemStack(Material.NETHERITE_BOOTS));
        equipment.setItemInMainHand(new ItemStack(Material.NETHERITE_SWORD));
        equipment.setItemInOffHand(new ItemStack(Material.TOTEM_OF_UNDYING));
        equipment.setHelmetDropChance(0);
        equipment.setChestplateDropChance(0);
        equipment.setLeggingsDropChance(0);
        equipment.setBootsDropChance(0);
        equipment.setItemInMainHandDropChance(0);
        equipment.setItemInOffHandDropChance(0);
    }

    private void createBot(Player creator, String name) {
        String cleanName = name.length() > 16 ? name.substring(0, 16) : name;
        Location spawn = creator.getLocation().clone().add(1.5, 0, 0);
        Zombie bot = creator.getWorld().spawn(spawn, Zombie.class, z -> {
            z.setAdult();
            z.setCustomName(ChatColor.AQUA + cleanName);
            z.setCustomNameVisible(true);
            z.setRemoveWhenFarAway(false);
            z.setPersistent(true);
            z.setCanPickupItems(false);
            z.setShouldBurnInDay(false);
            z.getPersistentDataContainer().set(botKey, PersistentDataType.BYTE, (byte) 1);
        });
        equip(bot);
        creator.sendMessage(ChatColor.GREEN + "Utworzono bota " + cleanName + ".");
        creator.sendMessage(ChatColor.GRAY + "To wersja 1.0: bot jest NPC typu mob, nie fake-playerem.");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("pvpbot")) return false;
        if (!sender.hasPermission("pvpbot.admin")) {
            sender.sendMessage(ChatColor.RED + "Nie masz uprawnienia pvpbot.admin.");
            return true;
        }
        if (args.length == 0) {
            sender.sendMessage(ChatColor.YELLOW + "/pvpbot create <nick>");
            sender.sendMessage(ChatColor.YELLOW + "/pvpbot remove <nick>");
            sender.sendMessage(ChatColor.YELLOW + "/pvpbot removeall");
            sender.sendMessage(ChatColor.YELLOW + "/pvpbot list");
            sender.sendMessage(ChatColor.YELLOW + "/pvpbot target <nick> <gracz>");
            sender.sendMessage(ChatColor.YELLOW + "/pvpbot skin <nick> <skin-gracza> (zapisuje nazwę; skin w kolejnej wersji)");
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "create" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage("Tej komendy musi uzyc gracz.");
                    return true;
                }
                if (args.length < 2) {
                    sender.sendMessage(ChatColor.RED + "Uzycie: /pvpbot create <nick>");
                    return true;
                }
                createBot(player, args[1]);
            }
            case "remove" -> {
                if (args.length < 2) {
                    sender.sendMessage(ChatColor.RED + "Uzycie: /pvpbot remove <nick>");
                    return true;
                }
                Zombie bot = getBots().stream()
                        .filter(z -> z.getCustomName() != null && ChatColor.stripColor(z.getCustomName()).equalsIgnoreCase(args[1]))
                        .findFirst().orElse(null);
                if (bot == null) sender.sendMessage(ChatColor.RED + "Nie znaleziono bota.");
                else {
                    bot.remove();
                    sender.sendMessage(ChatColor.GREEN + "Usunieto bota.");
                }
            }
            case "removeall" -> {
                int count = 0;
                for (Zombie bot : getBots()) { bot.remove(); count++; }
                sender.sendMessage(ChatColor.GREEN + "Usunieto boty: " + count);
            }
            case "list" -> {
                List<Zombie> bots = getBots();
                sender.sendMessage(ChatColor.GOLD + "Boty (" + bots.size() + "):");
                for (Zombie bot : bots) sender.sendMessage(ChatColor.YELLOW + "- " + ChatColor.stripColor(bot.getCustomName()));
            }
            case "target" -> {
                if (args.length < 3) {
                    sender.sendMessage(ChatColor.RED + "Uzycie: /pvpbot target <nick-bota> <gracz>");
                    return true;
                }
                Zombie bot = getBots().stream()
                        .filter(z -> z.getCustomName() != null && ChatColor.stripColor(z.getCustomName()).equalsIgnoreCase(args[1]))
                        .findFirst().orElse(null);
                Player target = Bukkit.getPlayerExact(args[2]);
                if (bot == null || target == null) sender.sendMessage(ChatColor.RED + "Nie znaleziono bota lub gracza online.");
                else {
                    bot.setTarget(target);
                    sender.sendMessage(ChatColor.GREEN + "Ustawiono cel bota.");
                }
            }
            case "skin" -> sender.sendMessage(ChatColor.YELLOW + "Skiny fake-playerow beda w wersji 1.1. Ta wersja zapisuje tylko NPC z nickiem; komenda skin nie zmienia jeszcze wygladu.");
            default -> sender.sendMessage(ChatColor.RED + "Nieznana komenda. Uzyj /pvpbot.");
        }
        return true;
    }
}
