package me.incursion;

import org.bukkit.*;
import java.util.*;

public class Planet {
    final int id;
    String name;
    int generation;
    boolean destroyed;
    final Set<UUID> members = new HashSet<>();
    Planet(int id) { this.id = id; this.name = "Planet " + id; }

    String worldName() { return "planet_" + id + "_" + generation; }
    World world() { return Bukkit.getWorld(worldName()); }

    static final Material[] LAND = {Material.GRASS_BLOCK, Material.RED_SAND, Material.SNOW_BLOCK, Material.MYCELIUM, Material.END_STONE};
    static final Material[] SEA = {Material.BLUE_CONCRETE, Material.ORANGE_TERRACOTTA, Material.PACKED_ICE, Material.PURPLE_CONCRETE, Material.YELLOW_TERRACOTTA};
    Material land() { return LAND[(id - 1) % LAND.length]; }
    Material sea() { return SEA[(id - 1) % SEA.length]; }
}
