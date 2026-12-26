package me.incursion;

import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.command.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.bukkit.plugin.java.JavaPlugin;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public class IncursionPlugin extends JavaPlugin {
    final Map<Integer, Planet> planets = new TreeMap<>();
    final Map<String, Items.Type> blocks = new HashMap<>();   // placed custom blocks
    final Map<String, Set<String>> alarmOff = new HashMap<>(); // alarm key -> disabled warnings
    Items items;
    Game game;
    Ships ships;
    Menus menus;
    Bombs bombs;
    Arsenal arsenal;
    Castle castle;
    String lobby;

    @Override public void onEnable() {
        saveDefaultConfig();
        items = new Items(this);
        items.recipes();
        game = new Game(this);
        ships = new Ships(this);
        menus = new Menus(this);
        bombs = new Bombs(this);
        arsenal = new Arsenal(this);
        arsenal.recipes();
        castle = new Castle(this);
        load();
        for (int i = 1; i <= Math.min(getConfig().getInt("planets"), getConfig().getInt("max-planets")); i++)
            planets.computeIfAbsent(i, Planet::new);
        planets.values().forEach(p -> { p.destroyed = false; createWorld(p); });
        for (Object o : new Object[]{new Listeners(this), ships, menus, arsenal, castle})
            getServer().getPluginManager().registerEvents((org.bukkit.event.Listener) o, this);
        buildLobby();
        game.schedule();
        Bukkit.getScheduler().runTaskTimer(this, game::second, 20, 20);
        Bukkit.getScheduler().runTaskTimer(this, game::sky, 2, 2);
        Bukkit.getScheduler().runTaskTimer(this, ships::tick, 1, 1);
        Bukkit.getScheduler().runTaskTimer(this, arsenal::tick, 1, 1);
    }

    @Override public void onDisable() {
        if (bombs != null) bombs.removeAll();
        if (arsenal != null) arsenal.clear();
        if (game != null) game.clear();
        if (ships != null) ships.removeAll();
        save();
    }

    void createWorld(Planet p) {
        boolean fresh = !new File(Bukkit.getWorldContainer(), p.worldName()).exists();
        World w = new WorldCreator(p.worldName()).createWorld();
        if (w == null) return;
        w.getPopulators().add(arsenal.ores(p.kind()));
        if (fresh) { buildSpawn(w); if (p.kind() == Planet.Kind.DOOM) castle.build(w); }
        save();
    }

    private void set(World w, int x, int y, int z, Material m) { w.getBlockAt(x, y, z).setType(m, false); }

    private void buildSpawn(World w) {
        int y = Math.max(w.getHighestBlockYAt(0, 0), 63) + 1;
        for (int x = -12; x <= 12; x++)
            for (int z = -12; z <= 12; z++) {
                double d = Math.sqrt(x * x + z * z);
                if (d > 12.3) continue;
                for (int dy = 1; dy <= 10; dy++) set(w, x, y + dy, z, Material.AIR);
                Material m = d > 11 ? Material.POLISHED_DEEPSLATE : d > 7 ? Material.SMOOTH_QUARTZ
                        : d > 6 ? Material.SEA_LANTERN : Material.DEEPSLATE_TILES;
                set(w, x, y, z, m);
                for (int dy = 1; dy <= 4; dy++) set(w, x, y - dy, z, Material.DEEPSLATE);
            }
        int[][] pillars = {{9, 0}, {-9, 0}, {0, 9}, {0, -9}};
        for (int[] c : pillars) {
            for (int dy = 1; dy <= 6; dy++) set(w, c[0], y + dy, c[1], Material.QUARTZ_PILLAR);
            set(w, c[0], y + 7, c[1], Material.SEA_LANTERN);
            set(w, c[0], y + 8, c[1], Material.END_ROD);
        }
        set(w, 0, y + 1, 0, Material.LODESTONE);
        addBlock(w.getBlockAt(0, y + 1, 0), Items.Type.TABLE);
        w.setSpawnLocation(0, y + 1, 3);
    }

    private void buildLobby() {
        if (lobby != null) return;
        World w = Bukkit.getWorlds().get(0);
        Location s = w.getSpawnLocation();
        Block b = w.getHighestBlockAt(s.getBlockX() + 2, s.getBlockZ()).getRelative(0, 1, 0);
        b.setType(Material.LODESTONE);
        addBlock(b, Items.Type.TABLE);
        lobby = key(b);
        save();
    }

    Location lobbySpot() {
        Block b = game.block(lobby);
        return b.getLocation().add(-1.5, 0, 0.5);
    }

    private NamespacedKey overlayKey() { return new NamespacedKey(this, "overlay"); }

    /** Registers a custom block and covers it with its own texture. */
    void addBlock(Block b, Items.Type t) {
        String k = key(b);
        blocks.put(k, t);
        if (t == Items.Type.ALARM) return;
        ItemStack look = items.create(t);
        b.getWorld().spawn(b.getLocation().add(.5, .5, .5), ItemDisplay.class, d -> {
            d.setItemStack(look);
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            d.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(1.004f), new Quaternionf()));
            d.setBrightness(new Display.Brightness(15, 15));
            d.getPersistentDataContainer().set(overlayKey(), PersistentDataType.STRING, k);
        });
    }

    Items.Type removeBlock(String k) {
        Items.Type t = blocks.remove(k);
        Block b = game.block(k);
        if (b != null)
            b.getWorld().getNearbyEntities(b.getLocation().add(.5, .5, .5), .3, .3, .3).stream()
                    .filter(e -> k.equals(e.getPersistentDataContainer().get(overlayKey(), PersistentDataType.STRING)))
                    .forEach(Entity::remove);
        return t;
    }

    static String key(Block b) { return b.getWorld().getName() + "," + b.getX() + "," + b.getY() + "," + b.getZ(); }

    Planet planetOf(World w) {
        return planets.values().stream().filter(p -> p.worldName().equals(w.getName())).findFirst().orElse(null);
    }

    Planet team(UUID id) {
        return planets.values().stream().filter(p -> p.members.contains(id)).findFirst().orElse(null);
    }

    void msg(Player p, String s, NamedTextColor c) { p.sendMessage(Items.text(s, c)); }

    void join(Player player, Planet p) {
        if (p == null || p.destroyed || p.world() == null) { msg(player, "That planet is not available.", NamedTextColor.RED); return; }
        if (!p.members.contains(player.getUniqueId()) && p.members.size() >= getConfig().getInt("max-players")) {
            msg(player, "The planet is full!", NamedTextColor.RED); return;
        }
        Planet old = team(player.getUniqueId());
        if (old != null && old != p) { msg(player, "You already belong to " + old.name + ".", NamedTextColor.RED); return; }
        p.members.add(player.getUniqueId());
        player.teleport(p.world().getSpawnLocation().add(0.5, 0, 0.5));
        msg(player, "Welcome to " + p.name + "!", NamedTextColor.GREEN);
        save();
    }

    /** Wipes a destroyed planet and brings a fresh one back later. */
    void destroy(Planet p) {
        bombs.removeOn(p);
        World w = p.world();
        p.destroyed = true;
        p.members.clear();
        if (w != null) {
            Location safe = lobbySpot();
            ships.removeIn(w);
            for (Player pl : w.getPlayers()) {
                pl.leaveVehicle();
                pl.teleport(safe);
                msg(pl, "The planet is gone. Use the Planet Table to pick a new one.", NamedTextColor.RED);
            }
            blocks.keySet().removeIf(k -> k.startsWith(w.getName() + ","));
            File folder = w.getWorldFolder();
            if (Bukkit.unloadWorld(w, false)) delete(folder.toPath());
        }
        p.generation++;
        save();
        Bukkit.getScheduler().runTaskLater(this, () -> {
            createWorld(p);
            p.destroyed = false;
            Bukkit.broadcast(Items.text("A new world formed: " + p.name, NamedTextColor.GREEN));
        }, 20L * 60 * getConfig().getInt("respawn-planet-minutes"));
    }

    private void delete(Path root) {
        try (var walk = Files.walk(root)) {
            walk.sorted(Comparator.reverseOrder()).forEach(f -> f.toFile().delete());
        } catch (IOException e) { getLogger().warning("Could not delete " + root); }
    }

    void load() {
        YamlConfiguration y = YamlConfiguration.loadConfiguration(new File(getDataFolder(), "data.yml"));
        lobby = y.getString("lobby");
        var sec = y.getConfigurationSection("planets");
        if (sec != null) for (String k : sec.getKeys(false)) {
            Planet p = new Planet(Integer.parseInt(k));
            p.name = sec.getString(k + ".name", p.name);
            p.generation = sec.getInt(k + ".generation");
            sec.getStringList(k + ".members").forEach(s -> p.members.add(UUID.fromString(s)));
            planets.put(p.id, p);
        }
        for (String s : y.getStringList("blocks")) {
            String[] a = s.split("=");
            blocks.put(a[0], Items.Type.valueOf(a[1]));
        }
        for (String s : y.getStringList("alarm-off")) {
            String[] a = s.split("=");
            alarmOff.computeIfAbsent(a[0], k -> new HashSet<>()).add(a[1]);
        }
    }

    void save() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("lobby", lobby);
        for (Planet p : planets.values()) {
            String k = "planets." + p.id;
            y.set(k + ".name", p.name);
            y.set(k + ".generation", p.generation);
            y.set(k + ".members", p.members.stream().map(UUID::toString).toList());
        }
        y.set("blocks", blocks.entrySet().stream().map(e -> e.getKey() + "=" + e.getValue()).toList());
        List<String> off = new ArrayList<>();
        alarmOff.forEach((k, v) -> v.forEach(s -> off.add(k + "=" + s)));
        y.set("alarm-off", off);
        try { y.save(new File(getDataFolder(), "data.yml")); }
        catch (IOException e) { getLogger().warning("Save failed: " + e.getMessage()); }
    }

    @Override public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        if (!s.isOp()) { s.sendMessage(Items.text("Operators only.", NamedTextColor.RED)); return true; }
        String sub = a.length == 0 ? "" : a[0].toLowerCase();
        String reply = null;
        switch (sub) {
            case "start" -> reply = game.start() ? "Incursion started." : "Need 2 planets with online players, and no active incursion.";
            case "stop" -> { bombs.removeAll(); game.clear(); reply = "Incursion stopped and all bombs disarmed."; }
            case "create" -> {
                int id = planets.size() + 1;
                if (id > getConfig().getInt("max-planets")) reply = "Planet limit reached (see config).";
                else {
                    Planet n = new Planet(id);
                    planets.put(id, n);
                    createWorld(n);
                    reply = "Created " + n.name;
                }
            }
            case "give" -> {
                if (!(s instanceof Player p)) break;
                String want = a.length > 1 ? a[1].toUpperCase() : "";
                for (Items.Type t : Items.Type.values()) if (t.name().equals(want)) p.getInventory().addItem(items.create(t));
                for (Arsenal.Gear g : Arsenal.Gear.values()) if (g.name().equals(want)) p.getInventory().addItem(arsenal.create(g));
                reply = "Items: shield bomb ship table alarm " + String.join(" ", Arrays.stream(Arsenal.Gear.values()).map(g -> g.name().toLowerCase()).toList());
            }
            default -> reply = c.getUsage();
        }
        if (reply != null) s.sendMessage(Items.text(reply, NamedTextColor.GRAY));
        return true;
    }
}
