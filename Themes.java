package me.incursion;

import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.block.Biome;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.generator.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;
import java.util.List;
import java.util.Random;

public class Themes {
    static final int SHRINE = 150;

    static BiomeProvider biomes(Biome biome) {
        return new BiomeProvider() {
            @Override public Biome getBiome(WorldInfo info, int x, int y, int z) { return biome; }
            @Override public List<Biome> getBiomes(WorldInfo info) { return List.of(biome); }
        };
    }

    /** Grows themed trees in newly generated chunks. */
    static BlockPopulator trees(Planet.Theme t) {
        return new BlockPopulator() {
            @Override public void populate(WorldInfo info, Random r, int cx, int cz, LimitedRegion region) {
                if (r.nextInt(3) != 0) return;
                int x = cx * 16 + 4 + r.nextInt(8), z = cz * 16 + 4 + r.nextInt(8);
                int y = region.getHighestBlockYAt(x, z);
                if (y < 63 || y > info.getMaxHeight() - 20 || !region.getType(x, y, z).isSolid()) return;
                int h = 6 + r.nextInt(5);
                for (int dy = 1; dy <= h; dy++) region.setType(x, y + dy, z, t.trunk);
                for (int dy = -3; dy <= 2; dy++) {
                    int rad = dy < -1 ? 3 : dy < 1 ? 2 : 1;
                    for (int dx = -rad; dx <= rad; dx++)
                        for (int dz = -rad; dz <= rad; dz++)
                            if (Math.abs(dx) + Math.abs(dz) <= rad + 1 && (dx != 0 || dz != 0 || dy > 0))
                                region.setType(x + dx, y + h + dy, z + dz, t.leaves);
                }
                region.setType(x, y + h + 3, z, t.glow);
            }
        };
    }

    private final IncursionPlugin plugin;
    private final NamespacedKey key;
    Themes(IncursionPlugin plugin) { this.plugin = plugin; key = new NamespacedKey(plugin, "relic"); }

    static String relicName(Planet.Theme t) {
        return switch (t) {
            case VERDANT -> "Life Staff";
            case EMBER -> "Inferno Blade";
            case FROST -> "Frost Scepter";
            case MYCO -> "Spore Wand";
            case VOID -> "Void Blink";
        };
    }

    ItemStack relic(Planet.Theme t) {
        Material m = t == Planet.Theme.EMBER ? Material.NETHERITE_SWORD : Material.BLAZE_ROD;
        ItemStack item = Items.icon(m, relicName(t), NamedTextColor.GOLD, "Planet relic", "Right-click: power (30s cooldown)");
        ItemMeta meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, t.name());
        meta.setItemModel(new NamespacedKey("incursion", t.name().toLowerCase()));
        if (t == Planet.Theme.EMBER) {
            meta.addEnchant(Enchantment.SHARPNESS, 7, true);
            meta.addEnchant(Enchantment.FIRE_ASPECT, 3, true);
            meta.setUnbreakable(true);
        }
        meta.setEnchantmentGlintOverride(true);
        item.setItemMeta(meta);
        return item;
    }

    /** Returns true if the item was a relic. */
    boolean use(Player p, ItemStack item) {
        if (item == null || !item.hasItemMeta()) return false;
        String s = item.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
        if (s == null) return false;
        if (p.hasCooldown(item)) return true;
        p.setCooldown(item, 600);
        Planet.Theme t = Planet.Theme.valueOf(s);
        World w = p.getWorld();
        Planet mine = plugin.team(p.getUniqueId());
        switch (t) {
            case VERDANT -> {
                for (Player o : w.getPlayers())
                    if (mine != null && mine.members.contains(o.getUniqueId()) && o.getLocation().distance(p.getLocation()) < 12) {
                        o.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 200, 2));
                        o.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 600, 3));
                        w.spawnParticle(Particle.HEART, o.getLocation().add(0, 2, 0), 8, .5, .5, .5);
                    }
            }
            case EMBER -> {
                Fireball f = p.launchProjectile(Fireball.class);
                f.setYield(3);
                f.setVelocity(p.getLocation().getDirection().multiply(2));
            }
            case FROST, MYCO -> {
                for (Entity e : p.getNearbyEntities(9, 5, 9)) {
                    if (!(e instanceof LivingEntity l) || (mine != null && mine.members.contains(e.getUniqueId()))) continue;
                    l.addPotionEffect(new PotionEffect(t == Planet.Theme.FROST ? PotionEffectType.SLOWNESS : PotionEffectType.POISON, 160, t == Planet.Theme.FROST ? 4 : 1));
                    if (t == Planet.Theme.FROST) l.setFreezeTicks(300);
                    else l.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 100, 0));
                    l.damage(6, p);
                }
                w.spawnParticle(t == Planet.Theme.FROST ? Particle.SNOWFLAKE : Particle.SPORE_BLOSSOM_AIR, p.getLocation().add(0, 1, 0), 300, 4, 2, 4);
            }
            case VOID -> {
                Vector dir = p.getEyeLocation().getDirection();
                Location dest = p.getLocation();
                for (int i = 1; i <= 25; i++) {
                    Location next = p.getLocation().add(dir.clone().multiply(i));
                    if (next.getBlock().getType().isSolid() || next.clone().add(0, 1, 0).getBlock().getType().isSolid()) break;
                    dest = next;
                }
                p.setFallDistance(0);
                p.teleport(dest);
            }
        }
        p.playSound(p, Sound.ENTITY_EVOKER_CAST_SPELL, 1, 1);
        return true;
    }

    void shrine(World w) {
        int y = Math.max(w.getHighestBlockYAt(SHRINE, SHRINE), 63) + 1;
        for (int x = -4; x <= 4; x++)
            for (int z = -4; z <= 4; z++) {
                w.getBlockAt(SHRINE + x, y, SHRINE + z).setType(Material.CHISELED_DEEPSLATE);
                for (int dy = 1; dy <= 7; dy++) w.getBlockAt(SHRINE + x, y + dy, SHRINE + z).setType(Material.AIR);
                if (Math.abs(x) == 4 && Math.abs(z) == 4)
                    for (int dy = 1; dy <= 5; dy++) w.getBlockAt(SHRINE + x, y + dy, SHRINE + z).setType(dy == 5 ? Material.SEA_LANTERN : Material.GILDED_BLACKSTONE);
            }
        w.getBlockAt(SHRINE, y + 1, SHRINE).setType(Material.REINFORCED_DEEPSLATE);
    }

    /** Planet buffs for the home team. Called every second. */
    void buffs() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            Planet here = plugin.planetOf(p.getWorld());
            if (here != null && here.members.contains(p.getUniqueId()))
                p.addPotionEffect(new PotionEffect(here.theme().effect, 60, 0, true, false, true));
        }
    }
}
