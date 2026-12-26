package me.incursion;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import java.util.*;

public class Items {
    enum Type {
        SHIELD(Material.BEACON, "Aegis Energy Shield", NamedTextColor.AQUA, "Saves your planet once. Place it early!"),
        BOMB(Material.CRYING_OBSIDIAN, "World Ender", NamedTextColor.RED, "Place deep on the enemy planet, then right-click."),
        SHIP(Material.ECHO_SHARD, "Star Cruiser", NamedTextColor.LIGHT_PURPLE, "Right-click the ground. 4 seats. No fuel."),
        TABLE(Material.LODESTONE, "Planet Table", NamedTextColor.GOLD, "View and rename planets."),
        ALARM(Material.BELL, "Planet Alarm", NamedTextColor.YELLOW, "Warns your team.");

        final Material material; final String title; final NamedTextColor color; final String info;
        Type(Material m, String t, NamedTextColor c, String i) { material = m; title = t; color = c; info = i; }
    }

    private final NamespacedKey key;
    private final IncursionPlugin plugin;
    Items(IncursionPlugin plugin) { this.plugin = plugin; key = new NamespacedKey(plugin, "item"); }

    static Component text(String s, NamedTextColor c) {
        return Component.text(s, c).decoration(TextDecoration.ITALIC, false);
    }

    static ItemStack icon(Material m, String name, NamedTextColor c, String... lore) {
        ItemStack item = new ItemStack(m);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(text(name, c));
        meta.lore(Arrays.stream(lore).map(l -> text(l, NamedTextColor.GRAY)).toList());
        item.setItemMeta(meta);
        return item;
    }

    ItemStack create(Type t) {
        ItemStack item = icon(t.material, t.title, t.color, t.info);
        ItemMeta meta = item.getItemMeta();
        meta.setItemModel(new NamespacedKey("incursion", t.name().toLowerCase()));
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, t.name());
        item.setItemMeta(meta);
        return item;
    }

    Type type(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        String s = item.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
        return s == null ? null : Type.valueOf(s);
    }

    List<NamespacedKey> recipeKeys = new ArrayList<>();

    void recipes() {
        // N netherite ingot, S nether star, C end crystal, B beacon
        add(Type.SHIELD, "NSN", "CBC", "NSN", Map.of('N', Material.NETHERITE_INGOT, 'S', Material.NETHER_STAR, 'C', Material.END_CRYSTAL, 'B', Material.BEACON));
        add(Type.BOMB, "TTT", "TST", "TTT", Map.of('T', Material.TNT, 'S', Material.NETHER_STAR));
        add(Type.SHIP, "NEN", "DHD", "NSN", Map.of('N', Material.NETHERITE_INGOT, 'E', Material.ELYTRA, 'D', Material.DIAMOND_BLOCK, 'H', Material.HEART_OF_THE_SEA, 'S', Material.NETHER_STAR));
        add(Type.TABLE, "LLL", "DCD", "OOO", Map.of('L', Material.LAPIS_BLOCK, 'D', Material.DIAMOND, 'C', Material.COMPASS, 'O', Material.OBSIDIAN));
        add(Type.ALARM, "GGG", "GRG", "III", Map.of('G', Material.GOLD_INGOT, 'R', Material.REDSTONE_BLOCK, 'I', Material.IRON_BLOCK));
    }

    private void add(Type t, String a, String b, String c, Map<Character, Material> in) {
        NamespacedKey k = new NamespacedKey(plugin, t.name().toLowerCase());
        ShapedRecipe r = new ShapedRecipe(k, create(t));
        r.shape(a, b, c);
        in.forEach(r::setIngredient);
        Bukkit.addRecipe(r);
        recipeKeys.add(k);
    }
}
