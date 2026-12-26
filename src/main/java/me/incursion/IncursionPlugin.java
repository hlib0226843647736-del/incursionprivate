package me.incursion;

import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.command.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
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

    @Override public void onEnable() {
        saveDefaultConfig();
        items = new Items(this);
        items.recipes();
        game = new Game(this);
        ships = new Ships(this);
        menus = new Menus(this);
        load();
        for (int i = 1; i <= Math.min(getConfig().getInt("planets"), getConfig().getInt("max-planets")); i++)
            planets.computeIfAbsent(i, Planet::new);
        planets.values().forEach(p -> { p.destroyed = false; createWorld(p); });
        for (Object o : new Object[]{new Listeners(this), ships, menus})
            getServer().getPluginManager().registerEvents((org.bukkit.event.Listener) o, this);
        game.schedule();
        Bukkit.getScheduler().runTaskTimer(this, game::second, 20, 20);
        Bukkit.getScheduler().runTaskTimer(this, game::sky, 2, 2);
        Bukkit.getScheduler().runTaskTimer(this, ships::tick, 1, 1);
    }

    @Override public void onDisable() {
        if (game != null) game.clear();
        if (ships != null) ships.removeAll();
        save();
    }

    void createWorld(Planet p) {
        boolean fresh = !new File(Bukkit.getWorldContainer(), p.worldName()).exists();
        World w = new WorldCreator(p.worldName()).createWorld();
        if (w == null) return;
        if (fresh) buildSpawn(w);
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
        blocks.put(key(w.getBlockAt(0, y + 1, 0)), Items.Type.TABLE);
        w.setSpawnLocation(0, y + 1, 3);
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
        World w = p.world();
        p.destroyed = true;
        p.members.clear();
        if (w != null) {
            Location safe = Bukkit.getWorlds().get(0).getSpawnLocation();
            ships.removeIn(w);
            for (Player pl : w.getPlayers()) {
                pl.leaveVehicle();
                pl.teleport(safe);
                msg(pl, "The planet is gone. Use /planet to pick a new one later.", NamedTextColor.RED);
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
        if (!(s instanceof Player p)) return true;
        String sub = a.length == 0 ? "list" : a[0].toLowerCase();
        if (sub.equals("list")) { menus.table(p); return true; }
        if (sub.equals("join") && a.length > 1) {
            try { join(p, planets.get(Integer.parseInt(a[1]))); }
            catch (NumberFormatException e) { msg(p, "Use a planet number.", NamedTextColor.RED); }
            return true;
        }
        if (!p.isOp()) { msg(p, "Operators only.", NamedTextColor.RED); return true; }
        switch (sub) {
            case "create" -> {
                int id = planets.size() + 1;
                if (id > getConfig().getInt("max-planets")) { msg(p, "Planet limit reached (see config).", NamedTextColor.RED); return true; }
                Planet n = new Planet(id);
                planets.put(id, n);
                createWorld(n);
                msg(p, "Created " + n.name, NamedTextColor.GREEN);
            }
            case "start" -> { if (!game.start()) msg(p, "Need 2 planets with enough online players, and no active incursion.", NamedTextColor.RED); }
            case "give" -> {
                try { p.getInventory().addItem(items.create(Items.Type.valueOf(a[1].toUpperCase()))); }
                catch (RuntimeException e) { msg(p, "shield, bomb, ship, table or alarm", NamedTextColor.RED); }
            }
            default -> msg(p, c.getUsage(), NamedTextColor.GRAY);
        }
        return true;
    }
}
