package me.incursion;

import org.bukkit.*;
import org.bukkit.block.Biome;
import org.bukkit.potion.PotionEffectType;
import java.util.*;

public class Planet {
    final int id;
    String name;
    int generation;
    boolean destroyed;
    final Set<UUID> members = new HashSet<>();
    Planet(int id) { this.id = id; this.name = theme().title; }

    enum Theme {
        VERDANT("Verdant", Biome.CHERRY_GROVE, Material.CHERRY_LOG, Material.MOSS_BLOCK, Material.SHROOMLIGHT,
                Material.GRASS_BLOCK, Material.BLUE_CONCRETE, "Regeneration", PotionEffectType.REGENERATION),
        EMBER("Ember", Biome.BADLANDS, Material.BLACKSTONE, Material.RED_STAINED_GLASS, Material.MAGMA_BLOCK,
                Material.RED_SAND, Material.ORANGE_TERRACOTTA, "Fire Resistance", PotionEffectType.FIRE_RESISTANCE),
        FROST("Frost", Biome.ICE_SPIKES, Material.PACKED_ICE, Material.LIGHT_BLUE_STAINED_GLASS, Material.SEA_LANTERN,
                Material.SNOW_BLOCK, Material.PACKED_ICE, "Resistance", PotionEffectType.RESISTANCE),
        MYCO("Myco", Biome.MUSHROOM_FIELDS, Material.MUSHROOM_STEM, Material.RED_MUSHROOM_BLOCK, Material.GLOWSTONE,
                Material.MYCELIUM, Material.PURPLE_CONCRETE, "High Jump", PotionEffectType.JUMP_BOOST),
        VOID("Void", Biome.PALE_GARDEN, Material.OBSIDIAN, Material.PURPLE_STAINED_GLASS, Material.AMETHYST_BLOCK,
                Material.END_STONE, Material.YELLOW_TERRACOTTA, "Speed", PotionEffectType.SPEED);

        final String title, buff; final Biome biome; final Material trunk, leaves, glow, land, sea; final PotionEffectType effect;
        Theme(String t, Biome b, Material trunk, Material leaves, Material glow, Material land, Material sea, String buff, PotionEffectType effect) {
            title = t; biome = b; this.trunk = trunk; this.leaves = leaves; this.glow = glow;
            this.land = land; this.sea = sea; this.buff = buff; this.effect = effect;
        }
    }

    Theme theme() { return Theme.values()[(id - 1) % Theme.values().length]; }
    String worldName() { return "inc_" + id + "_" + generation; }
    World world() { return Bukkit.getWorld(worldName()); }
    Material land() { return theme().land; }
    Material sea() { return theme().sea; }
}
