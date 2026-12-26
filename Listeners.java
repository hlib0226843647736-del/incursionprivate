package me.incursion;

import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class Listeners implements Listener {
    private final IncursionPlugin plugin;
    Listeners(IncursionPlugin plugin) { this.plugin = plugin; }

    @EventHandler(ignoreCancelled = true)
    public void place(BlockPlaceEvent e) {
        Items.Type t = plugin.items.type(e.getItemInHand());
        if (t == null || t == Items.Type.SHIP) return;
        Player p = e.getPlayer();
        Planet here = plugin.planetOf(e.getBlock().getWorld()), mine = plugin.team(p.getUniqueId());
        String error = null;
        if (here == null) error = "This only works on a planet.";
        else if (t == Items.Type.SHIELD && here != mine) error = "Place shields on your own planet.";
        else if (t == Items.Type.SHIELD && plugin.bombs.on(here)) error = "A bomb is already armed. Too late!";
        else if (t == Items.Type.SHIELD && plugin.game.involved(here)
                && plugin.game.left < 60 * plugin.getConfig().getInt("shield-deadline-minutes"))
            error = "Too late to set up a shield!";
        if (error != null) { plugin.msg(p, error, NamedTextColor.RED); e.setCancelled(true); return; }
        plugin.addBlock(e.getBlock(), t);
        plugin.save();
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void broke(BlockBreakEvent e) {
        String k = IncursionPlugin.key(e.getBlock());
        Block block = e.getBlock();
        if (plugin.bombs.isBeacon(block) || k.equals(plugin.lobby) || block.getType() == Material.REINFORCED_DEEPSLATE) {
            e.setCancelled(true);
            return;
        }
        Items.Type t = plugin.removeBlock(k);
        if (t == null) return;
        e.setDropItems(false);
        if (plugin.bombs.remove(k)) Bukkit.broadcast(Items.text("A World Ender was defused!", NamedTextColor.GREEN));
        if (e.getPlayer().getGameMode() != GameMode.CREATIVE)
            e.getBlock().getWorld().dropItemNaturally(e.getBlock().getLocation(), plugin.items.create(t));
        plugin.save();
    }

    @EventHandler
    public void use(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if ((e.getAction() == Action.RIGHT_CLICK_AIR || e.getAction() == Action.RIGHT_CLICK_BLOCK)
                && plugin.themes.use(e.getPlayer(), e.getItem())) { e.setCancelled(true); return; }
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (claim(e.getPlayer(), e.getClickedBlock())) { e.setCancelled(true); return; }
        Block b = e.getClickedBlock();
        String k = IncursionPlugin.key(b);
        Items.Type t = plugin.blocks.get(k);
        Player p = e.getPlayer();
        if (t == null || p.isSneaking()) return;
        e.setCancelled(true);
        if (t == Items.Type.TABLE) plugin.menus.table(p);
        if (t == Items.Type.ALARM) plugin.menus.alarm(p, k);
        if (t == Items.Type.BOMB) arm(p, b, k);
    }

    private final Map<String, Long> claimed = new HashMap<>();

    private boolean claim(Player p, Block b) {
        Planet here = plugin.planetOf(b.getWorld());
        if (here == null || b.getType() != Material.REINFORCED_DEEPSLATE
                || b.getX() != Themes.SHRINE || b.getZ() != Themes.SHRINE) return false;
        long wait = claimed.getOrDefault(here.worldName(), 0L) - System.currentTimeMillis();
        if (wait > 0) { plugin.msg(p, "The shrine recharges in " + (wait / 1000) + "s.", NamedTextColor.RED); return true; }
        claimed.put(here.worldName(), System.currentTimeMillis() + 600_000);
        p.getInventory().addItem(plugin.themes.relic(here.theme()));
        Bukkit.broadcast(Items.text(p.getName() + " claimed the " + Themes.relicName(here.theme()) + "!", NamedTextColor.GOLD));
        return true;
    }

    private void arm(Player p, Block b, String k) {
        Planet here = plugin.planetOf(b.getWorld()), mine = plugin.team(p.getUniqueId());
        String error = null;
        if (here == null || mine == null || mine == here) error = "Arm this on an enemy planet.";
        else if (b.getY() > plugin.getConfig().getInt("bomb-max-y")) error = "Too high! Go to Y -50 or lower.";
        else if (plugin.bombs.on(here)) error = "A bomb is already armed here.";
        if (error != null) { plugin.msg(p, error, NamedTextColor.RED); return; }
        plugin.bombs.arm(b, here);
    }

    @EventHandler public void explode(EntityExplodeEvent e) { protect(e.blockList()); }
    @EventHandler public void explode(BlockExplodeEvent e) { protect(e.blockList()); }
    private void protect(List<Block> list) { list.removeIf(b -> plugin.blocks.containsKey(IncursionPlugin.key(b)) || plugin.bombs.isBeacon(b)
            || b.getType() == Material.REINFORCED_DEEPSLATE); }

    @EventHandler public void piston(BlockPistonExtendEvent e) { if (custom(e.getBlocks())) e.setCancelled(true); }
    @EventHandler public void piston(BlockPistonRetractEvent e) { if (custom(e.getBlocks())) e.setCancelled(true); }
    private boolean custom(List<Block> l) { return l.stream().anyMatch(b -> plugin.blocks.containsKey(IncursionPlugin.key(b))); }

    @EventHandler
    public void craft(PrepareItemCraftEvent e) {
        for (ItemStack i : e.getInventory().getMatrix())
            if (plugin.items.type(i) != null) e.getInventory().setResult(null);
    }

    @EventHandler
    public void join(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        p.discoverRecipes(plugin.items.recipeKeys);
        String pack = plugin.getConfig().getString("resource-pack-url", "");
        if (!pack.isEmpty()) p.setResourcePack(pack);
        if (plugin.team(p.getUniqueId()) == null) {
            p.teleport(plugin.lobbySpot());
            plugin.msg(p, "Right-click the Planet Table to pick your planet.", NamedTextColor.AQUA);
        }
        intruder(p);
    }

    @EventHandler public void changed(PlayerChangedWorldEvent e) { intruder(e.getPlayer()); }

    private void intruder(Player p) {
        Planet here = plugin.planetOf(p.getWorld());
        if (here == null || here == plugin.team(p.getUniqueId())) return;
        Location l = p.getLocation();
        plugin.game.alarm(here, "intruder", "ALARM: " + p.getName() + " arrived at " + l.getBlockX() + " " + l.getBlockY() + " " + l.getBlockZ());
    }

    /** Planets wrap around: walk off one edge and you appear on the other. */
    @EventHandler(ignoreCancelled = true)
    public void wrap(PlayerMoveEvent e) {
        Player p = e.getPlayer();
        if (p.isInsideVehicle() || plugin.planetOf(p.getWorld()) == null) return;
        Location to = e.getTo().clone();
        int half = plugin.getConfig().getInt("planet-size") / 2;
        if (Math.abs(to.getX()) <= half && Math.abs(to.getZ()) <= half) return;
        if (Math.abs(to.getX()) > half) to.setX(-Math.signum(to.getX()) * (half - 2));
        if (Math.abs(to.getZ()) > half) to.setZ(-Math.signum(to.getZ()) * (half - 2));
        to.getChunk().load();
        to.setY(Math.max(to.getY(), to.getWorld().getHighestBlockYAt(to) + 1));
        p.setFallDistance(0);
        e.setTo(to);
    }

    @EventHandler
    public void respawn(PlayerRespawnEvent e) {
        Planet p = plugin.team(e.getPlayer().getUniqueId());
        if (p != null && p.world() != null && !e.isBedSpawn() && !e.isAnchorSpawn())
            e.setRespawnLocation(p.world().getSpawnLocation().add(0.5, 0, 0.5));
    }

    /** Coming back from the Nether returns you to your own planet. */
    @EventHandler
    public void portal(PlayerPortalEvent e) {
        Planet p = plugin.team(e.getPlayer().getUniqueId());
        if (p != null && p.world() != null && e.getFrom().getWorld().getEnvironment() == World.Environment.NETHER) {
            e.setTo(p.world().getSpawnLocation());
        }
    }
}
