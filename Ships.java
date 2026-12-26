package me.incursion;

import io.papermc.paper.entity.TeleportFlag;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.*;

public class Ships implements Listener {
    private final IncursionPlugin plugin;
    private final List<Ship> ships = new ArrayList<>();
    Ships(IncursionPlugin plugin) { this.plugin = plugin; }

    static class Ship {
        Location at;
        final List<Entity> parts = new ArrayList<>();
        final List<ItemDisplay> seats = new ArrayList<>(); // seat 0 is the pilot
        Interaction hitbox;
    }

    private static final double[][] SEATS = {{0, 1.6}, {-.8, .4}, {.8, .4}, {0, -.8}}; // side, forward

    private Location seat(Location at, int i) {
        double r = java.lang.Math.toRadians(at.getYaw()), side = SEATS[i][0], fwd = SEATS[i][1];
        return at.clone().add(-java.lang.Math.sin(r) * fwd - java.lang.Math.cos(r) * side, 1,
                java.lang.Math.cos(r) * fwd - java.lang.Math.sin(r) * side);
    }

    private void part(Ship s, Material m, float x, float y, float z, float sx, float sy, float sz) {
        s.parts.add(s.at.getWorld().spawn(s.at, BlockDisplay.class, d -> {
            d.setBlock(m.createBlockData());
            d.setTransformation(new Transformation(new Vector3f(x, y, z), new Quaternionf(), new Vector3f(sx, sy, sz), new Quaternionf()));
            d.setTeleportDuration(2);
            d.setPersistent(false);
        }));
    }

    Ship spawn(Location where) {
        Ship s = new Ship();
        s.at = where.clone();
        s.at.setPitch(0);
        part(s, Material.POLISHED_DEEPSLATE, -1.5f, 0, -2f, 3f, .5f, 4f);   // hull
        part(s, Material.QUARTZ_BLOCK, -.9f, 0, 2f, 1.8f, .4f, 1.2f);       // nose
        part(s, Material.QUARTZ_BLOCK, -3.5f, .15f, -1.6f, 2f, .2f, 1.6f);  // wings
        part(s, Material.QUARTZ_BLOCK, 1.5f, .15f, -1.6f, 2f, .2f, 1.6f);
        part(s, Material.SEA_LANTERN, -1.2f, 0, -2.4f, .7f, .7f, .5f);      // engines
        part(s, Material.SEA_LANTERN, .5f, 0, -2.4f, .7f, .7f, .5f);
        part(s, Material.PURPLE_STAINED_GLASS, -.6f, .5f, 2f, 1.2f, .5f, .8f);
        part(s, Material.GOLD_BLOCK, -3.7f, .2f, -1.6f, .25f, .3f, 1.8f);  // wing tips
        part(s, Material.GOLD_BLOCK, 3.45f, .2f, -1.6f, .25f, .3f, 1.8f);
        part(s, Material.CRYING_OBSIDIAN, -.15f, .5f, -2f, .3f, 1.3f, 1f);   // tail fin
        part(s, Material.BLACKSTONE, -1.6f, .4f, -1.4f, .2f, .5f, 3f);       // side rails
        part(s, Material.BLACKSTONE, 1.4f, .4f, -1.4f, .2f, .5f, 3f);
        part(s, Material.SHROOMLIGHT, -.25f, .1f, 3.2f, .5f, .2f, .3f);      // headlight
        for (int i = 0; i < 4; i++) {
            ItemDisplay d = s.at.getWorld().spawn(seat(s.at, i), ItemDisplay.class, x -> {
                x.setPersistent(false);
                x.setTeleportDuration(2);
            });
            s.seats.add(d);
            s.parts.add(d);
        }
        s.hitbox = s.at.getWorld().spawn(s.at, Interaction.class, h -> {
            h.setInteractionWidth(4);
            h.setInteractionHeight(1);
            h.setPersistent(false);
        });
        s.parts.add(s.hitbox);
        s.at.getChunk().addPluginChunkTicket(plugin);
        ships.add(s);
        return s;
    }

    private void remove(Ship s) {
        s.seats.forEach(Entity::eject);
        s.parts.forEach(Entity::remove);
        ships.remove(s);
        release(s.at.getChunk());
    }

    private void release(Chunk c) {
        if (ships.stream().noneMatch(o -> o.at.getChunk().equals(c))) c.removePluginChunkTicket(plugin);
    }

    void removeIn(World w) { new ArrayList<>(ships).stream().filter(s -> s.at.getWorld() == w).forEach(this::remove); }

    /** On shutdown, drop each ship as an item so nobody loses it. */
    void removeAll() {
        for (Ship s : new ArrayList<>(ships)) {
            s.at.getWorld().dropItem(s.at, plugin.items.create(Items.Type.SHIP)).setUnlimitedLifetime(true);
            remove(s);
        }
    }

    private Ship of(Entity e) { return ships.stream().filter(s -> s.parts.contains(e)).findFirst().orElse(null); }

    @EventHandler
    public void deploy(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getHand() != EquipmentSlot.HAND) return;
        if (plugin.items.type(e.getItem()) != Items.Type.SHIP) return;
        e.setCancelled(true);
        Location l = e.getClickedBlock().getLocation().add(.5, 1.5, .5);
        l.setYaw(e.getPlayer().getLocation().getYaw());
        spawn(l);
        e.getItem().setAmount(e.getItem().getAmount() - 1);
    }

    @EventHandler
    public void board(PlayerInteractEntityEvent e) {
        Ship s = of(e.getRightClicked());
        if (s == null || e.getHand() != EquipmentSlot.HAND) return;
        e.setCancelled(true);
        for (ItemDisplay seat : s.seats)
            if (seat.getPassengers().isEmpty()) {
                seat.addPassenger(e.getPlayer());
                plugin.msg(e.getPlayer(), "Pilot: look to steer, W forward, Space up, Shift to leave.", NamedTextColor.AQUA);
                return;
            }
        plugin.msg(e.getPlayer(), "The ship is full.", NamedTextColor.RED);
    }

    @EventHandler
    public void pickUp(EntityDamageByEntityEvent e) {
        Ship s = of(e.getEntity());
        if (s == null || !(e.getDamager() instanceof Player p)) return;
        e.setCancelled(true);
        if (!p.isSneaking() || s.seats.stream().anyMatch(x -> !x.getPassengers().isEmpty())) return;
        remove(s);
        p.getWorld().dropItemNaturally(p.getLocation(), plugin.items.create(Items.Type.SHIP));
    }

    void tick() {
        double speed = plugin.getConfig().getDouble("ship-speed");
        int half = plugin.getConfig().getInt("planet-size") / 2;
        for (Ship s : new ArrayList<>(ships)) {
            var riders = s.seats.get(0).getPassengers();
            if (riders.isEmpty() || !(riders.get(0) instanceof Player p)) continue;
            Input in = p.getCurrentInput();
            Vector v = new Vector();
            if (in.isForward()) v.add(p.getLocation().getDirection().multiply(speed));
            if (in.isBackward()) v.subtract(p.getLocation().getDirection().multiply(speed / 2));
            if (in.isJump()) v.setY(v.getY() + speed / 2);
            Location to = s.at.clone().add(v);
            to.setYaw(p.getLocation().getYaw());
            if (plugin.planetOf(to.getWorld()) != null) {
                if (java.lang.Math.abs(to.getX()) > half) to.setX(-java.lang.Math.signum(to.getX()) * (half - 5));
                if (java.lang.Math.abs(to.getZ()) > half) to.setZ(-java.lang.Math.signum(to.getZ()) * (half - 5));
            }
            if (to.getY() >= 320) {
                to.setY(300);
                move(s, to);
                plugin.menus.travel(p);
                continue;
            }
            to.setY(java.lang.Math.max(to.getY(), to.getWorld().getMinHeight() + 1));
            // check along the path so a fast ship cannot pass through walls
            boolean blocked = false;
            if (v.lengthSquared() > 0 && v.length() < speed * 3)
                for (double d = .5; d <= v.length() && !blocked; d += .5)
                    blocked = s.at.clone().add(v.clone().normalize().multiply(d)).add(0, .3, 0).getBlock().getType().isSolid();
            if (blocked) { to = s.at.clone(); to.setYaw(p.getLocation().getYaw()); }
            move(s, to);
            if (in.isForward()) to.getWorld().spawnParticle(Particle.END_ROD, seat(to, 3), 3, .5, .1, .5, .02);
        }
    }

    private void move(Ship s, Location to) {
        Chunk old = s.at.getChunk();
        s.at = to;
        if (!old.equals(to.getChunk())) {
            to.getChunk().addPluginChunkTicket(plugin);
            release(old);
        }
        for (Entity e : s.parts) {
            int i = s.seats.indexOf(e);
            e.teleport(i < 0 ? to : seat(to, i), TeleportFlag.EntityState.RETAIN_PASSENGERS);
        }
    }

    /** Takes the ship and everyone aboard to another planet. */
    void fly(Player pilot, Planet target) {
        Ship s = ships.stream().filter(x -> x.seats.get(0).getPassengers().contains(pilot)).findFirst().orElse(null);
        if (s == null || target.destroyed || target.world() == null || target.world() == s.at.getWorld()) return;
        List<Player> crew = new ArrayList<>();
        s.seats.forEach(seat -> seat.getPassengers().forEach(x -> { if (x instanceof Player p) crew.add(p); }));
        remove(s);
        Location dest = new Location(target.world(), 40, 250, 40);
        dest.getChunk().load();
        crew.forEach(p -> p.teleport(dest));
        Ship n = spawn(dest);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            for (int i = 0; i < crew.size(); i++)
                if (crew.get(i).isOnline()) n.seats.get(i).addPassenger(crew.get(i));
        }, 10);
    }

    @EventHandler
    public void fall(org.bukkit.event.entity.EntityDismountEvent e) {
        if (e.getEntity() instanceof Player p && of(e.getDismounted()) != null)
            p.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.SLOW_FALLING, 200, 0));
    }
}
