package pl.pvpbots;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.protocol.player.TextureProperty;
import com.github.retrooper.packetevents.protocol.player.UserProfile;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDestroyEntities;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityEquipment;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityHeadLook;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityRelativeMoveAndRotation;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoRemove;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoUpdate;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnPlayer;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.retrooper.packetevents.util.SpigotConversionUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public final class PvPBotsPlugin extends JavaPlugin implements Listener {
    private static final class BotNpc {
        final int entityId;
        final UUID uuid;
        final String name;
        Location location;
        UUID manualTarget;
        List<TextureProperty> textures = new ArrayList<>();

        BotNpc(int entityId, UUID uuid, String name, Location location) {
            this.entityId = entityId;
            this.uuid = uuid;
            this.name = name;
            this.location = location.clone();
        }
    }

    private final Map<String, BotNpc> botsByName = new HashMap<>();
    private NamespacedKey skinKey;
    private BukkitTask tickTask;

    @Override
    public void onEnable() {
        skinKey = new NamespacedKey(this, "bot_skin");
        Bukkit.getPluginManager().registerEvents(this, this);
        tickTask = Bukkit.getScheduler().runTaskTimer(this, this::tickBots, 5L, 5L);
        getLogger().info("PvPBotsAI (Player NPC mode) enabled.");
    }

    @Override
    public void onDisable() {
        if (tickTask != null) tickTask.cancel();
        for (BotNpc bot : new ArrayList<>(botsByName.values())) {
            for (Player viewer : Bukkit.getOnlinePlayers()) {
                despawnBotFor(bot, viewer);
            }
        }
        botsByName.clear();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Bukkit.getScheduler().runTaskLater(this, () -> {
            for (BotNpc bot : botsByName.values()) {
                if (bot.location.getWorld() != null && bot.location.getWorld().equals(event.getPlayer().getWorld())) {
                    spawnBotFor(bot, event.getPlayer());
                }
            }
        }, 15L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID left = event.getPlayer().getUniqueId();
        for (BotNpc bot : botsByName.values()) {
            if (left.equals(bot.manualTarget)) bot.manualTarget = null;
        }
    }

    private void createBot(Player creator, String name, String skinSource) {
        String cleanName = name.length() > 16 ? name.substring(0, 16) : name;
        String key = cleanName.toLowerCase(Locale.ROOT);
        if (botsByName.containsKey(key)) {
            creator.sendMessage(ChatColor.RED + "Bot o takim nicku juz istnieje.");
            return;
        }

        int fakeEntityId = ThreadLocalRandom.current().nextInt(500_000_000, 999_999_999);
        BotNpc bot = new BotNpc(fakeEntityId, UUID.randomUUID(), cleanName, creator.getLocation().clone().add(1.5, 0, 0));
        botsByName.put(key, bot);

        for (Player viewer : creator.getWorld().getPlayers()) {
            spawnBotFor(bot, viewer);
        }

        if (skinSource != null && !skinSource.isBlank()) {
            fetchSkinAsync(skinSource, textures -> {
                bot.textures = textures;
                for (Player viewer : creator.getWorld().getPlayers()) {
                    despawnBotFor(bot, viewer);
                    spawnBotFor(bot, viewer);
                }
            });
        }

        creator.sendMessage(ChatColor.GREEN + "Utworzono bota-gracza " + cleanName + ".");
    }

    private void fetchSkinAsync(String username, java.util.function.Consumer<List<TextureProperty>> callback) {
        Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
            try {
                URL uuidUrl = new URL("https://api.mojang.com/users/profiles/minecraft/" + username);
                HttpURLConnection conn = (HttpURLConnection) uuidUrl.openConnection();
                conn.setConnectTimeout(4000);
                conn.setReadTimeout(4000);
                if (conn.getResponseCode() != 200) return;

                JsonObject profileJson;
                try (InputStreamReader reader = new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8)) {
                    profileJson = JsonParser.parseReader(reader).getAsJsonObject();
                }
                String id = profileJson.get("id").getAsString();

                URL sessionUrl = new URL("https://sessionserver.mojang.com/session/minecraft/profile/" + id + "?unsigned=false");
                HttpURLConnection sConn = (HttpURLConnection) sessionUrl.openConnection();
                sConn.setConnectTimeout(4000);
                sConn.setReadTimeout(4000);
                if (sConn.getResponseCode() != 200) return;

                JsonObject sessionJson;
                try (InputStreamReader reader = new InputStreamReader(sConn.getInputStream(), StandardCharsets.UTF_8)) {
                    sessionJson = JsonParser.parseReader(reader).getAsJsonObject();
                }

                List<TextureProperty> props = new ArrayList<>();
                for (var el : sessionJson.getAsJsonArray("properties")) {
                    JsonObject prop = el.getAsJsonObject();
                    if ("textures".equals(prop.get("name").getAsString())) {
                        String value = prop.get("value").getAsString();
                        String sig = prop.has("signature") ? prop.get("signature").getAsString() : null;
                        props.add(new TextureProperty("textures", value, sig));
                    }
                }
                Bukkit.getScheduler().runTask(this, () -> callback.accept(props));
            } catch (Exception ignored) {
            }
        });
    }

    private void spawnBotFor(BotNpc bot, Player viewer) {
        UserProfile profile = new UserProfile(bot.uuid, bot.name, bot.textures);
        WrapperPlayServerPlayerInfoUpdate.PlayerData data = new WrapperPlayServerPlayerInfoUpdate.PlayerData(
                null,
                profile,
                false,
                0,
                com.github.retrooper.packetevents.protocol.player.GameMode.SURVIVAL,
                null,
                null
        );

        var api = PacketEvents.getAPI().getPlayerManager();
        api.sendPacket(viewer, new WrapperPlayServerPlayerInfoUpdate(
                EnumSet.of(
                        WrapperPlayServerPlayerInfoUpdate.Action.ADD_PLAYER,
                        WrapperPlayServerPlayerInfoUpdate.Action.UPDATE_LISTED
                ),
                List.of(data)
        ));

        com.github.retrooper.packetevents.protocol.world.Location peLoc = SpigotConversionUtil.fromBukkitLocation(bot.location);
        api.sendPacket(viewer, new WrapperPlayServerSpawnPlayer(bot.entityId, bot.uuid, peLoc));
        sendEquipment(bot, viewer);
    }

    private void despawnBotFor(BotNpc bot, Player viewer) {
        var api = PacketEvents.getAPI().getPlayerManager();
        api.sendPacket(viewer, new WrapperPlayServerDestroyEntities(bot.entityId));
        api.sendPacket(viewer, new WrapperPlayServerPlayerInfoRemove(bot.uuid));
    }

    private void sendEquipment(BotNpc bot, Player viewer) {
        List<com.github.retrooper.packetevents.protocol.player.Equipment> items = List.of(
                new com.github.retrooper.packetevents.protocol.player.Equipment(
                        com.github.retrooper.packetevents.protocol.player.EquipmentSlot.HELMET,
                        SpigotConversionUtil.fromBukkitItemStack(new ItemStack(Material.NETHERITE_HELMET))
                ),
                new com.github.retrooper.packetevents.protocol.player.Equipment(
                        com.github.retrooper.packetevents.protocol.player.EquipmentSlot.CHEST_PLATE,
                        SpigotConversionUtil.fromBukkitItemStack(new ItemStack(Material.NETHERITE_CHESTPLATE))
                ),
                new com.github.retrooper.packetevents.protocol.player.Equipment(
                        com.github.retrooper.packetevents.protocol.player.EquipmentSlot.LEGGINGS,
                        SpigotConversionUtil.fromBukkitItemStack(new ItemStack(Material.NETHERITE_LEGGINGS))
                ),
                new com.github.retrooper.packetevents.protocol.player.Equipment(
                        com.github.retrooper.packetevents.protocol.player.EquipmentSlot.BOOTS,
                        SpigotConversionUtil.fromBukkitItemStack(new ItemStack(Material.NETHERITE_BOOTS))
                ),
                new com.github.retrooper.packetevents.protocol.player.Equipment(
                        com.github.retrooper.packetevents.protocol.player.EquipmentSlot.MAIN_HAND,
                        SpigotConversionUtil.fromBukkitItemStack(new ItemStack(Material.NETHERITE_SWORD))
                ),
                new com.github.retrooper.packetevents.protocol.player.Equipment(
                        com.github.retrooper.packetevents.protocol.player.EquipmentSlot.OFF_HAND,
                        SpigotConversionUtil.fromBukkitItemStack(new ItemStack(Material.TOTEM_OF_UNDYING))
                )
        );
        PacketEvents.getAPI().getPlayerManager().sendPacket(viewer, new WrapperPlayServerEntityEquipment(bot.entityId, items));
    }

    private void tickBots() {
        for (BotNpc bot : botsByName.values()) {
            World world = bot.location.getWorld();
            if (world == null || world.getPlayers().isEmpty()) continue;

            Player target = null;
            if (bot.manualTarget != null) {
                Player p = Bukkit.getPlayer(bot.manualTarget);
                if (p != null && p.isOnline() && p.getWorld().equals(world) && !p.isDead()) {
                    target = p;
                }
            }
            if (target == null) {
                double bestDistSq = 24.0 * 24.0;
                for (Player p : world.getPlayers()) {
                    if (p.isDead() || p.getGameMode().name().equals("SPECTATOR")) continue;
                    double d = p.getLocation().distanceSquared(bot.location);
                    if (d < bestDistSq) {
                        bestDistSq = d;
                        target = p;
                    }
                }
            }
            if (target == null) continue;

            Location oldLoc = bot.location.clone();
            Vector dir = target.getLocation().toVector().subtract(bot.location.toVector()).setY(0);
            if (dir.lengthSquared() > 0.001) {
                dir.normalize().multiply(0.32);
                Location next = bot.location.clone().add(dir);
                double y = world.getHighestBlockYAt(next.getBlockX(), next.getBlockZ()) + 1.0;
                next.setY(Math.max(y, bot.location.getY() - 1.0));

                float yaw = (float) Math.toDegrees(Math.atan2(-dir.getX(), dir.getZ()));
                next.setYaw(yaw);
                next.setPitch(0f);

                double dx = (next.getX() - oldLoc.getX()) * 4096.0;
                double dy = (next.getY() - oldLoc.getY()) * 4096.0;
                double dz = (next.getZ() - oldLoc.getZ()) * 4096.0;

                bot.location = next;
                var api = PacketEvents.getAPI().getPlayerManager();
                for (Player viewer : world.getPlayers()) {
                    api.sendPacket(viewer, new WrapperPlayServerEntityRelativeMoveAndRotation(
                            bot.entityId, dx, dy, dz, yaw, 0f, true
                    ));
                    api.sendPacket(viewer, new WrapperPlayServerEntityHeadLook(bot.entityId, yaw));
                }
            }
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("pvpbot")) return false;
        if (!sender.hasPermission("pvpbot.admin")) {
            sender.sendMessage(ChatColor.RED + "Nie masz uprawnienia pvpbot.admin.");
            return true;
        }
        if (args.length == 0) {
            sender.sendMessage(ChatColor.YELLOW + "/pvpbot create <nick> [skin]");
            sender.sendMessage(ChatColor.YELLOW + "/pvpbot remove <nick>");
            sender.sendMessage(ChatColor.YELLOW + "/pvpbot removeall");
            sender.sendMessage(ChatColor.YELLOW + "/pvpbot list");
            sender.sendMessage(ChatColor.YELLOW + "/pvpbot target <nick> <gracz>");
            sender.sendMessage(ChatColor.YELLOW + "/pvpbot skin <nick> <skin-gracza>");
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "create" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage("Tej komendy musi uzyc gracz.");
                    return true;
                }
                if (args.length < 2) {
                    sender.sendMessage(ChatColor.RED + "Uzycie: /pvpbot create <nick> [skin]");
                    return true;
                }
                String skin = args.length >= 3 ? args[2] : args[1];
                createBot(player, args[1], skin);
            }
            case "remove" -> {
                if (args.length < 2) {
                    sender.sendMessage(ChatColor.RED + "Uzycie: /pvpbot remove <nick>");
                    return true;
                }
                BotNpc bot = botsByName.remove(args[1].toLowerCase(Locale.ROOT));
                if (bot == null) {
                    sender.sendMessage(ChatColor.RED + "Nie znaleziono bota.");
                } else {
                    for (Player viewer : Bukkit.getOnlinePlayers()) despawnBotFor(bot, viewer);
                    sender.sendMessage(ChatColor.GREEN + "Usunieto bota.");
                }
            }
            case "removeall" -> {
                int count = botsByName.size();
                for (BotNpc bot : botsByName.values()) {
                    for (Player viewer : Bukkit.getOnlinePlayers()) despawnBotFor(bot, viewer);
                }
                botsByName.clear();
                sender.sendMessage(ChatColor.GREEN + "Usunieto boty: " + count);
            }
            case "list" -> {
                sender.sendMessage(ChatColor.GOLD + "Boty (" + botsByName.size() + "):");
                for (BotNpc bot : botsByName.values()) sender.sendMessage(ChatColor.YELLOW + "- " + bot.name);
            }
            case "target" -> {
                if (args.length < 3) {
                    sender.sendMessage(ChatColor.RED + "Uzycie: /pvpbot target <nick-bota> <gracz>");
                    return true;
                }
                BotNpc bot = botsByName.get(args[1].toLowerCase(Locale.ROOT));
                Player target = Bukkit.getPlayerExact(args[2]);
                if (bot == null || target == null) {
                    sender.sendMessage(ChatColor.RED + "Nie znaleziono bota lub gracza online.");
                } else {
                    bot.manualTarget = target.getUniqueId();
                    sender.sendMessage(ChatColor.GREEN + "Ustawiono cel bota.");
                }
            }
            case "skin" -> {
                if (args.length < 3) {
                    sender.sendMessage(ChatColor.RED + "Uzycie: /pvpbot skin <nick> <skin-gracza>");
                    return true;
                }
                BotNpc bot = botsByName.get(args[1].toLowerCase(Locale.ROOT));
                if (bot == null) {
                    sender.sendMessage(ChatColor.RED + "Nie znaleziono bota.");
                    return true;
                }
                fetchSkinAsync(args[2], textures -> {
                    bot.textures = textures;
                    for (Player viewer : Bukkit.getOnlinePlayers()) {
                        despawnBotFor(bot, viewer);
                        spawnBotFor(bot, viewer);
                    }
                    sender.sendMessage(ChatColor.GREEN + "Zaktualizowano skin bota.");
                });
            }
            default -> sender.sendMessage(ChatColor.RED + "Nieznana komenda. Uzyj /pvpbot.");
        }
        return true;
    }
}
