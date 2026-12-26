package me.incursion;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.*;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.*;

public class Bombs {
    static class Bomb {
        Block block;
        Planet planet;
        int left, total;
        BossBar bar;
        final List<Entity> beam = new ArrayList<>();
    }

    private final IncursionPlugin plugin;
    final Map<String, Bomb> armed = new HashMap<>();
    Bombs(IncursionPlugin plugin) { this.plugin = plugin; }

    boolean on(Planet p) { return armed.values().stream().anyMatch(b -> b.planet == p); }

    boolean isBeacon(Block b) {
        return armed.values().stream().anyMatch(x -> x.block.getRelative(0, 1, 0).equals(b));
    }

    void arm(Block block, Planet planet) {
        Bomb b = new Bomb();
        b.block = block;
        b.planet = planet;
        b.left = b.total = plugin.getConfig().getInt("bomb-timer-seconds");
        String where = "X " + block.getX() + "  Y " + block.getY() + "  Z " + block.getZ();
        b.bar = BossBar.bossBar(Items.text(planet.name, NamedTextColor.RED), 1, BossBar.Color.RED, BossBar.Overlay.PROGRESS);
        block.getChunk().addPluginChunkTicket(plugin);
        block.getRelative(0, 1, 0).setType(Material.BEACON);
        beam(b, Material.RED_STAINED_GLASS, 1.8f);
        beam(b, Material.SEA_LANTERN, .5f);
        armed.put(IncursionPlugin.key(block), b);
        Bukkit.broadcast(Items.text("A World Ender is armed on " + planet.name + " at " + where + "!", NamedTextColor.RED));
        for (Player p : Bukkit.getOnlinePlayers()) p.playSound(p, Sound.ENTITY_ENDER_DRAGON_GROWL, 1, .7f);
    }

    private void beam(Bomb b, Material m, float width) {
        Location at = b.block.getLocation().add(.5, 2, .5);
        float height = b.block.getWorld().getMaxHeight() - (b.block.getY() + 2);
        b.beam.add(b.block.getWorld().spawn(at, BlockDisplay.class, d -> {
            d.setBlock(m.createBlockData());
            d.setTransformation(new Transformation(new Vector3f(-width / 2, 0, -width / 2), new Quaternionf(),
                    new Vector3f(width, height, width), new Quaternionf()));
            d.setBrightness(new Display.Brightness(15, 15));
            d.setViewRange(20);
            d.setPersistent(false);
        }));
    }

    /** The laser burns a 3x3 shaft from the bomb to the sky. */
    private void burn(Bomb b) {
        World w = b.block.getWorld();
        for (int y = b.block.getY() + 1; y < w.getMaxHeight(); y++)
            for (int x = -1; x <= 1; x++)
                for (int z = -1; z <= 1; z++) {
                    Block t = w.getBlockAt(b.block.getX() + x, y, b.block.getZ() + z);
                    Material m = t.getType();
                    if (m.isAir() || m == Material.BEDROCK || m == Material.REINFORCED_DEEPSLATE) continue;
                    if (plugin.blocks.containsKey(IncursionPlugin.key(t)) || isBeacon(t)) continue;
                    t.setType(Material.AIR, false);
                }
    }

    void second() {
        for (var entry : new ArrayList<>(armed.entrySet())) {
            Bomb b = entry.getValue();
            if (!armed.containsKey(entry.getKey())) continue;
            b.left--;
            burn(b);
            b.bar.name(Items.text(String.format("World Ender on %s  %d:%02d  [%d %d %d]", b.planet.name,
                    Math.max(0, b.left) / 60, Math.max(0, b.left) % 60, b.block.getX(), b.block.getY(), b.block.getZ()), NamedTextColor.RED));
            b.bar.progress(Math.max(0f, Math.min(1f, (float) b.left / b.total)));
            Bukkit.getOnlinePlayers().forEach(p -> p.showBossBar(b.bar));
            b.block.getWorld().playSound(b.block.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 3, b.left < 10 ? 2 : 1);
            if (b.left <= 0) {
                remove(entry.getKey());
                plugin.game.detonate(b.block, b.planet);
            }
        }
    }

    boolean remove(String key) {
        Bomb b = armed.remove(key);
        if (b == null) return false;
        Bukkit.getOnlinePlayers().forEach(p -> p.hideBossBar(b.bar));
        b.beam.forEach(Entity::remove);
        b.block.getRelative(0, 1, 0).setType(Material.AIR);
        b.block.getChunk().removePluginChunkTicket(plugin);
        return true;
    }

    void removeOn(Planet p) {
        for (var e : new ArrayList<>(armed.entrySet())) if (e.getValue().planet == p) remove(e.getKey());
    }

    void removeAll() { new ArrayList<>(armed.keySet()).forEach(this::remove); }
}
