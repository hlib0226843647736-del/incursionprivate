package me.incursion;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import java.util.*;

/** The fortress on the Doom planet: three waves, then the boss. */
public class Castle implements Listener {
    static final int AT = 150;
    private final IncursionPlugin plugin;
    private final List<Mob> mobs = new ArrayList<>();
    private final BossBar bar = BossBar.bossBar(Items.text("DOOM", NamedTextColor.GREEN), 1, BossBar.Color.GREEN, BossBar.Overlay.PROGRESS);
    private Block altar;
    private Mob boss;
    private int wave, empty, clock;
    private long next;

    Castle(IncursionPlugin plugin) { this.plugin = plugin; }

    private void box(World w, int x1, int y1, int z1, int x2, int y2, int z2, Material m) {
        for (int x = x1; x <= x2; x++)
            for (int y = y1; y <= y2; y++)
                for (int z = z1; z <= z2; z++) w.getBlockAt(AT + x, y, AT + z).setType(m, false);
    }

    void build(World w) {
        int y = Math.max(w.getHighestBlockYAt(AT, AT), 66);
        box(w, -26, y + 1, -26, 26, y + 30, 26, Material.AIR);
        box(w, -24, y - 8, -24, 24, y, 24, Material.DEEPSLATE);
        box(w, -20, y, -20, 20, y, 20, Material.DEEPSLATE_TILES);
        box(w, -2, y, -20, 2, y, 0, Material.CRACKED_POLISHED_BLACKSTONE_BRICKS);
        Material wall = Material.POLISHED_BLACKSTONE_BRICKS;
        for (int s : new int[]{-20, 20}) {
            box(w, s, y + 1, -20, s, y + 9, 20, wall);
            box(w, -20, y + 1, s, 20, y + 9, s, wall);
            for (int i = -20; i <= 20; i += 2) {
                box(w, s, y + 10, i, s, y + 10, i, wall);
                box(w, i, y + 10, s, i, y + 10, s, wall);
            }
        }
        box(w, -3, y + 1, -20, 3, y + 6, -20, Material.AIR); // gate
        for (int tx : new int[]{-20, 20})
            for (int tz : new int[]{-20, 20}) {
                box(w, tx - 4, y + 1, tz - 4, tx + 4, y + 18, tz + 4, wall);
                box(w, tx - 3, y + 1, tz - 3, tx + 3, y + 17, tz + 3, Material.AIR);
                for (int k = 0; k <= 5; k++) box(w, tx - 5 + k, y + 19 + k, tz - 5 + k, tx + 5 - k, y + 19 + k, tz + 5 - k, Material.DEEPSLATE_TILES);
                box(w, tx, y + 25, tz, tx, y + 27, tz, Material.IRON_BARS);
                for (int h = 6; h <= 14; h += 8) {
                    box(w, tx - 4, y + h, tz, tx - 4, y + h + 2, tz, Material.LIME_STAINED_GLASS);
                    box(w, tx + 4, y + h, tz, tx + 4, y + h + 2, tz, Material.LIME_STAINED_GLASS);
                }
                box(w, tx - (int) Math.signum(tx) * 4, y + 1, tz - 1, tx - (int) Math.signum(tx) * 4, y + 3, tz + 1, Material.AIR);
            }
        // throne hall at the back
        box(w, -10, y + 1, 10, 10, y + 14, 19, wall);
        box(w, -9, y + 1, 11, 9, y + 13, 18, Material.AIR);
        box(w, -3, y + 1, 10, 3, y + 7, 10, Material.AIR);
        box(w, -1, y + 1, 11, 1, y + 1, 17, Material.GREEN_CARPET);
        box(w, -2, y + 1, 18, 2, y + 2, 18, Material.GILDED_BLACKSTONE);
        box(w, -2, y + 3, 18, -2, y + 6, 18, Material.CHISELED_POLISHED_BLACKSTONE);
        box(w, 2, y + 3, 18, 2, y + 6, 18, Material.CHISELED_POLISHED_BLACKSTONE);
        for (int x = -12; x <= 12; x += 8)
            for (int z = -12; z <= 4; z += 8) {
                box(w, x, y + 1, z, x, y + 3, z, Material.POLISHED_BLACKSTONE_WALL);
                box(w, x, y + 4, z, x, y + 4, z, Material.SOUL_LANTERN);
            }
        box(w, 0, y + 1, 0, 0, y + 1, 0, Material.REINFORCED_DEEPSLATE);
    }

    @EventHandler
    public void start(PlayerInteractEvent e) {
        Block b = e.getClickedBlock();
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getHand() != EquipmentSlot.HAND || b == null
                || b.getType() != Material.REINFORCED_DEEPSLATE || b.getX() != AT || b.getZ() != AT) return;
        Planet p = plugin.planetOf(b.getWorld());
        if (p == null || p.kind() != Planet.Kind.DOOM) return;
        e.setCancelled(true);
        if (altar != null) return;
        if (b.getWorld().getDifficulty() == Difficulty.PEACEFUL) { plugin.msg(e.getPlayer(), "Set the difficulty above peaceful first.", NamedTextColor.RED); return; }
        long wait = next - System.currentTimeMillis();
        if (wait > 0) { plugin.msg(e.getPlayer(), "Doom returns in " + (wait / 60000 + 1) + " min.", NamedTextColor.RED); return; }
        altar = b;
        wave = 0;
        empty = 0;
        advance();
    }

    private Mob spawn(EntityType type, String name, double health) {
        Random r = new Random();
        Location l = altar.getLocation().add(r.nextInt(17) - 8 + .5, 0, r.nextInt(13) - 10 + .5);
        Mob m = (Mob) altar.getWorld().spawnEntity(l, type);
        m.customName(Items.text(name, NamedTextColor.GREEN));
        m.setPersistent(false);
        m.setRemoveWhenFarAway(false);
        m.getAttribute(Attribute.MAX_HEALTH).setBaseValue(health);
        m.setHealth(health);
        mobs.add(m);
        return m;
    }

    private void advance() {
        wave++;
        int bots = wave == 1 ? 6 : wave == 2 ? 8 : 0;
        for (int i = 0; i < bots; i++) spawn(EntityType.VINDICATOR, "Doombot", 40);
        if (wave == 2) for (int i = 0; i < 4; i++) spawn(EntityType.WITCH, "Doom Witch", 40);
        if (wave == 3) boss = spawn(EntityType.EVOKER, "DOOM", 500);
        for (Player p : altar.getWorld().getPlayers())
            plugin.msg(p, wave == 3 ? "DOOM has arrived!" : "Wave " + wave + " of 2", NamedTextColor.GREEN);
    }

    private void end() {
        mobs.forEach(Entity::remove);
        mobs.clear();
        Bukkit.getOnlinePlayers().forEach(p -> p.hideBossBar(bar));
        altar = null;
        boss = null;
    }

    void second() {
        if (altar == null) return;
        if (plugin.planetOf(altar.getWorld()) == null) { end(); return; }
        List<Player> near = altar.getWorld().getPlayers().stream()
                .filter(p -> !p.isDead() && p.getLocation().distance(altar.getLocation()) < 60).toList();
        empty = near.isEmpty() ? empty + 1 : 0;
        if (empty > 30) { end(); return; }
        if (near.isEmpty()) return;
        if (boss != null && boss.isValid()) {
            bar.progress((float) Math.max(0, Math.min(1, boss.getHealth() / 500)));
            near.forEach(p -> p.showBossBar(bar));
            Player t = near.get(new Random().nextInt(near.size()));
            boss.setTarget(t);
            var dir = t.getEyeLocation().toVector().subtract(boss.getEyeLocation().toVector()).normalize();
            plugin.arsenal.bolt(boss, dir, "hex", ++clock % 6 == 0 ? 2.5f : .9f, clock % 6 == 0 ? 3f : 1f, 10, false, Color.LIME);
        }
        mobs.removeIf(m -> m.isDead() || !m.isValid());
        for (Mob m : mobs) if (m.getTarget() == null) m.setTarget(near.get(0));
        if (boss != null && boss.isDead()) {
            altar.getWorld().dropItem(altar.getLocation().add(.5, 1.2, .5), plugin.arsenal.create(Arsenal.Gear.DOOM_GAUNTLET));
            altar.getWorld().dropItem(altar.getLocation().add(.5, 1.2, .5), new ItemStack(Material.DIAMOND, 16));
            Bukkit.broadcast(Items.text("DOOM has fallen! His power lies on the altar.", NamedTextColor.GREEN));
            next = System.currentTimeMillis() + 1_200_000;
            end();
        } else if (boss == null && mobs.isEmpty()) advance();
    }
}
