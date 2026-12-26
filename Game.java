package me.incursion;

import io.papermc.paper.scoreboard.numbers.NumberFormat;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.*;
import org.bukkit.scoreboard.*;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.*;
import java.util.Random;

public class Game {
    private final IncursionPlugin plugin;
    Planet a, b;
    int left;          // seconds until collision
    private int next;  // seconds until the next incursion
    final Map<String, Integer> bombs = new HashMap<>();
    private final Map<UUID, List<BlockDisplay>> skies = new HashMap<>();
    private final Random random = new Random();

    Game(IncursionPlugin plugin) { this.plugin = plugin; }

    boolean active() { return a != null; }
    boolean involved(Planet p) { return active() && (p == a || p == b); }

    void schedule() {
        int min = plugin.getConfig().getInt("random-min-minutes"), max = plugin.getConfig().getInt("random-max-minutes");
        next = 60 * (min + random.nextInt(Math.max(1, max - min + 1)));
    }

    boolean start() {
        if (active()) return false;
        int min = plugin.getConfig().getInt("min-players");
        List<Planet> ready = new ArrayList<>(plugin.planets.values().stream().filter(p -> !p.destroyed
                && p.members.stream().filter(id -> Bukkit.getPlayer(id) != null).count() >= min).toList());
        if (ready.size() < 2) return false;
        Collections.shuffle(ready);
        a = ready.get(0);
        b = ready.get(1);
        left = 60 * plugin.getConfig().getInt("countdown-minutes");
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.showTitle(Title.title(Items.text("INCURSION", NamedTextColor.RED), Items.text(a.name + " vs " + b.name, NamedTextColor.GOLD)));
            p.playSound(p, Sound.ENTITY_WITHER_SPAWN, 1, 0.6f);
        }
        warnAlarms();
        return true;
    }

    private void warnAlarms() {
        for (Planet p : List.of(a, b))
            alarm(p, "incursion", "ALARM: incursion! " + a.name + " and " + b.name + " are on a collision course.");
    }

    /** Sends a warning to a team if it has an alarm with that warning switched on. */
    void alarm(Planet p, String kind, String message) {
        World w = p.world();
        if (w == null) return;
        boolean has = plugin.blocks.entrySet().stream().anyMatch(e -> e.getValue() == Items.Type.ALARM
                && e.getKey().startsWith(w.getName() + ",")
                && !plugin.alarmOff.getOrDefault(e.getKey(), Set.of()).contains(kind));
        if (!has) return;
        for (UUID id : p.members) {
            Player pl = Bukkit.getPlayer(id);
            if (pl == null) continue;
            plugin.msg(pl, message, NamedTextColor.YELLOW);
            pl.playSound(pl, Sound.BLOCK_BELL_USE, 1, 1);
        }
    }

    void second() {
        if (!active()) {
            if (--next <= 0 && !start()) schedule();
        } else {
            left--;
            for (String k : new ArrayList<>(bombs.keySet())) {
                if (!active()) break;
                int t = bombs.merge(k, -1, Integer::sum);
                Block bl = block(k);
                if (bl == null) { bombs.remove(k); continue; }
                bl.getWorld().playSound(bl.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 3, t < 10 ? 2 : 1);
                Planet p = plugin.planetOf(bl.getWorld());
                if (t <= 10 || t % 15 == 0) p.world().getPlayers().forEach(pl ->
                        pl.sendActionBar(Items.text("World Ender explodes in " + t + "s", NamedTextColor.RED)));
                if (t <= 0) detonate(k, p);
            }
            if (active() && left <= 0) collide();
        }
        Bukkit.getOnlinePlayers().forEach(this::board);
    }

    Block block(String k) {
        String[] s = k.split(",");
        World w = Bukkit.getWorld(s[0]);
        return w == null ? null : w.getBlockAt(Integer.parseInt(s[1]), Integer.parseInt(s[2]), Integer.parseInt(s[3]));
    }

    private boolean useShield(Planet p) {
        String prefix = p.worldName() + ",";
        for (var e : plugin.blocks.entrySet()) {
            if (e.getValue() != Items.Type.SHIELD || !e.getKey().startsWith(prefix)) continue;
            Block bl = block(e.getKey());
            bl.setType(Material.AIR);
            plugin.blocks.remove(e.getKey());
            Bukkit.broadcast(Items.text("The energy shield saved " + p.name + "!", NamedTextColor.AQUA));
            p.world().getPlayers().forEach(pl -> pl.playSound(pl, Sound.BLOCK_BEACON_ACTIVATE, 2, 0.5f));
            return true;
        }
        return false;
    }

    private void boom(Planet p) {
        for (Player pl : p.world().getPlayers()) {
            pl.getWorld().spawnParticle(Particle.EXPLOSION_EMITTER, pl.getLocation(), 8, 8, 4, 8);
            pl.playSound(pl, Sound.ENTITY_GENERIC_EXPLODE, 3, 0.4f);
        }
    }

    private void detonate(String k, Planet p) {
        bombs.remove(k);
        plugin.blocks.remove(k);
        block(k).setType(Material.AIR);
        boom(p);
        if (useShield(p)) return;
        Bukkit.broadcast(Items.text(p.name + " was destroyed!", NamedTextColor.RED));
        clear();
        plugin.destroy(p);
    }

    private void collide() {
        Planet x = a, y = b;
        clear();
        for (Planet p : List.of(x, y)) {
            if (p.world() == null) continue;
            boom(p);
            if (!useShield(p)) {
                Bukkit.broadcast(Items.text(p.name + " was lost in the collision!", NamedTextColor.RED));
                plugin.destroy(p);
            }
        }
    }

    void clear() {
        a = b = null;
        bombs.clear();
        skies.values().forEach(l -> l.forEach(Entity::remove));
        skies.clear();
        schedule();
    }

    private String time(int s) { return String.format("%d:%02d", s / 60, s % 60); }

    private void board(Player p) {
        if (!active()) { p.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard()); return; }
        Scoreboard sb = Bukkit.getScoreboardManager().getNewScoreboard();
        Objective o = sb.registerNewObjective("incursion", Criteria.DUMMY, Items.text("⚠ INCURSION", NamedTextColor.RED));
        o.setDisplaySlot(DisplaySlot.SIDEBAR);
        o.numberFormat(NumberFormat.blank());
        line(o, 3, a.name, NamedTextColor.AQUA);
        line(o, 2, "vs " + b.name, NamedTextColor.GOLD);
        line(o, 1, "Impact in " + time(Math.max(0, left)), NamedTextColor.WHITE);
        p.setScoreboard(sb);
    }

    private void line(Objective o, int n, String s, NamedTextColor c) {
        Score score = o.getScore("line" + n);
        score.setScore(n);
        score.customName(Items.text(s, c));
    }

    /** A rounded planet in the sky that grows as impact gets closer. Each player sees their own. */
    void sky() {
        if (!active()) return;
        float progress = 1f - left / (60f * plugin.getConfig().getInt("countdown-minutes"));
        float size = 5 + 45 * Math.max(0, Math.min(1, progress));
        for (Player p : Bukkit.getOnlinePlayers()) {
            Planet here = plugin.planetOf(p.getWorld());
            List<BlockDisplay> list = skies.get(p.getUniqueId());
            if (list != null && (!involved(here) || !list.get(0).isValid() || list.get(0).getWorld() != p.getWorld())) {
                list.forEach(Entity::remove);
                skies.remove(p.getUniqueId());
                list = null;
            }
            if (!involved(here)) continue;
            Planet other = here == a ? b : a;
            Location at = p.getLocation().add(60, 70, 0);
            at.setYaw(0);
            at.setPitch(0);
            if (list == null) {
                list = new ArrayList<>();
                for (int i = 0; i < 3; i++) {
                    Material m = i == 0 ? other.sea() : other.land();
                    BlockDisplay d = p.getWorld().spawn(at, BlockDisplay.class, e -> {
                        e.setBlock(m.createBlockData());
                        e.setVisibleByDefault(false);
                        e.setPersistent(false);
                        e.setViewRange(10);
                        e.setTeleportDuration(2);
                        e.setBrightness(new Display.Brightness(15, 15));
                    });
                    p.showEntity(plugin, d);
                    list.add(d);
                }
                skies.put(p.getUniqueId(), list);
            }
            float[][] shape = {{1f, .7f, .7f}, {.7f, 1f, .7f}, {.7f, .7f, 1f}};
            for (int i = 0; i < 3; i++) {
                Vector3f s = new Vector3f(shape[i]).mul(size);
                list.get(i).setTransformation(new Transformation(new Vector3f(s).mul(-.5f), new Quaternionf(), s, new Quaternionf()));
                list.get(i).teleport(at);
            }
        }
    }
}
