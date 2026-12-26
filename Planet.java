package me.incursion;

import org.bukkit.*;
import java.util.*;

public class Planet {
    final int id;
    String name;
    int generation;
    boolean destroyed;
    final Set<UUID> members = new HashSet<>();
    Planet(int id) { this.id = id; this.name = kind().title; }

    enum Kind {
        DOOM("Doom Planet", Material.POLISHED_BLACKSTONE, "Monsters hit 50% harder", "Double monster loot", "Beat the castle at X 150 Z 150"),
        AVENGERS("Avengers Planet", Material.GILDED_BLACKSTONE, "You get hungry faster", "Double diamonds", "Vibranium + Uru: Storm Staff"),
        XMEN("X-Men Planet", Material.PEARLESCENT_FROGLIGHT, "You are weaker", "Double XP", "Mutant Crystal: Cards, Lens, Staff"),
        SPIDER("Spider-Man Planet", Material.OCHRE_FROGLIGHT, "Double fall damage", "Double gold and emeralds", "Web Fluid: Web Shooter"),
        STARK("Stark Planet", Material.VERDANT_FROGLIGHT, "Enemies see you glow", "Double iron, copper, redstone", "Arc Crystal: Repulsor");

        final String title, minus, plus, gear; final Material icon;
        Kind(String t, Material i, String m, String p, String g) { title = t; icon = i; minus = m; plus = p; gear = g; }
    }

    Kind kind() { return Kind.values()[(id - 1) % Kind.values().length]; }
    String worldName() { return "mv_" + id + "_" + generation; }
    World world() { return Bukkit.getWorld(worldName()); }

    /** Colours of this planet as seen in another planet's sky. */
    Material sea() {
        return switch (kind()) {
            case DOOM -> Material.BLACK_CONCRETE;
            case AVENGERS -> Material.BLUE_CONCRETE;
            case XMEN -> Material.PURPLE_CONCRETE;
            case SPIDER -> Material.RED_CONCRETE;
            case STARK -> Material.CYAN_CONCRETE;
        };
    }

    Material land() {
        return switch (kind()) {
            case DOOM -> Material.GREEN_CONCRETE;
            case AVENGERS -> Material.YELLOW_CONCRETE;
            case XMEN -> Material.PINK_CONCRETE;
            case SPIDER -> Material.BLUE_CONCRETE;
            case STARK -> Material.LIME_CONCRETE;
        };
    }
}
