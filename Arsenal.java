package me.incursion;

import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.generator.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.*;

/** Materials, weapons, ores and planet perks. */
public class Arsenal implements Listener {
    enum Gear {
        VIBRANIUM(Material.PRISMARINE_SHARD, "Vibranium"),
        URU(Material.PRISMARINE_CRYSTALS, "Uru"),
        MUTANT_CRYSTAL(Material.QUARTZ, "Mutant Crystal"),
        WEB_FLUID(Material.SLIME_BALL, "Web Fluid"),
        ARC_CRYSTAL(Material.GLOWSTONE_DUST, "Arc Crystal"),
        DOOM_GAUNTLET(Material.BLAZE_ROD, "Power of Doom", "Left: 10 hex bolts (30s)", "Right: great hex (60s)"),
        STORM_STAFF(Material.BLAZE_ROD, "Storm Staff", "Left: lightning x5 (20s)", "Right: thunder burst (45s)"),
        CARD_DECK(Material.BLAZE_ROD, "Gambit Deck", "Left: 12 charged cards (20s)", "Right: card fan (30s)"),
        RUBY_LENS(Material.BLAZE_ROD, "Cyclops Eyes", "Left: 8 ruby beams (20s)", "Right: mega beam (45s)"),
        MUTANT_STAFF(Material.BLAZE_ROD, "Mutant Staff", "Left: force bolt x8 (15s)", "Right: vault (5s)"),
        WEB_SHOOTER(Material.BLAZE_ROD, "Web Shooter", "Left: 10 web shots (15s)", "Right: web swing (2s)"),
        REPULSOR(Material.BLAZE_ROD, "Stark Repulsor", "Left: 10 blasts (20s)", "Right: big blast (45s)", "Sneak + right: jet boost");

        final Material material; final String title; final String[] lore;
        Gear(Material m, String t, String... l) { material = m; title = t; lore = l; }
    }

    /** ore block -> material, per planet */
    static final Map<Material, Gear> ORES = Map.of(
            Material.GILDED_BLACKSTONE, Gear.VIBRANIUM, Material.RAW_GOLD_BLOCK, Gear.URU,
            Material.PEARLESCENT_FROGLIGHT, Gear.MUTANT_CRYSTAL, Material.OCHRE_FROGLIGHT, Gear.WEB_FLUID,
            Material.VERDANT_FROGLIGHT, Gear.ARC_CRYSTAL);

    static class Bolt {
        LivingEntity owner; Location at; Vector velocity; ItemDisplay look;
        int life = 60; float power; double damage; boolean breaks; String effect; Color color;
    }

    private final IncursionPlugin plugin;
    private final NamespacedKey key;
    private final List<Bolt> bolts = new ArrayList<>();
    private final Map<String, Integer> used = new HashMap<>();
    private final Map<String, Long> ready = new HashMap<>();
    private final Set<Block> webs = new HashSet<>();
    private boolean hurting;

    Arsenal(IncursionPlugin plugin) { this.plugin = plugin; key = new NamespacedKey(plugin, "gear"); }

    ItemStack create(Gear g) {
        ItemStack item = Items.icon(g.material, g.title, NamedTextColor.GOLD, g.lore);
        ItemMeta meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, g.name());
        meta.setItemModel(new NamespacedKey("incursion", g.name().toLowerCase()));
        item.setItemMeta(meta);
        return item;
    }

    Gear gear(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        String s = item.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
        return s == null ? null : Gear.valueOf(s);
    }

    void recipes() {
        add(Gear.STORM_STAFF, new String[]{"VUV", " S ", " S "}, Map.of('V', mat(Gear.VIBRANIUM), 'U', mat(Gear.URU), 'S', any(Material.STICK)));
        add(Gear.CARD_DECK, new String[]{"PPP", "PCP", "PPP"}, Map.of('P', any(Material.PAPER), 'C', mat(Gear.MUTANT_CRYSTAL)));
        add(Gear.RUBY_LENS, new String[]{"GGG", "CRC", "GGG"}, Map.of('G', any(Material.GLASS), 'C', mat(Gear.MUTANT_CRYSTAL), 'R', any(Material.REDSTONE_BLOCK)));
        add(Gear.MUTANT_STAFF, new String[]{"  C", " I ", "C  "}, Map.of('C', mat(Gear.MUTANT_CRYSTAL), 'I', any(Material.IRON_BLOCK)));
        add(Gear.WEB_SHOOTER, new String[]{"WIW", "S S"}, Map.of('W', mat(Gear.WEB_FLUID), 'I', any(Material.IRON_BLOCK), 'S', any(Material.STRING)));
        add(Gear.REPULSOR, new String[]{"IAI", "IRI", " I "}, Map.of('I', any(Material.IRON_INGOT), 'A', mat(Gear.ARC_CRYSTAL), 'R', any(Material.REDSTONE_BLOCK)));
    }

    private RecipeChoice mat(Gear g) { return new RecipeChoice.ExactChoice(create(g)); }
    private RecipeChoice any(Material m) { return new RecipeChoice.MaterialChoice(m); }

    private void add(Gear g, String[] shape, Map<Character, RecipeChoice> in) {
        NamespacedKey k = new NamespacedKey(plugin, g.name().toLowerCase());
        ShapedRecipe r = new ShapedRecipe(k, create(g));
        r.shape(shape);
        in.forEach(r::setIngredient);
        Bukkit.addRecipe(r);
        plugin.items.recipeKeys.add(k);
    }

    BlockPopulator ores(Planet.Kind kind) {
        List<Material> list = switch (kind) {
            case AVENGERS -> List.of(Material.GILDED_BLACKSTONE, Material.RAW_GOLD_BLOCK);
            case XMEN -> List.of(Material.PEARLESCENT_FROGLIGHT);
            case SPIDER -> List.of(Material.OCHRE_FROGLIGHT);
            case STARK -> List.of(Material.VERDANT_FROGLIGHT);
            default -> List.of();
        };
        return new BlockPopulator() {
            @Override public void populate(WorldInfo info, Random r, int cx, int cz, LimitedRegion region) {
                for (Material ore : list)
                    for (int vein = 0; vein < 4; vein++) {
                        int x = cx * 16 + 2 + r.nextInt(12), y = -30 + r.nextInt(90), z = cz * 16 + 2 + r.nextInt(12);
                        for (int i = 0; i < 3; i++) {
                            int bx = x + (i == 1 ? 1 : 0), by = y + (i == 2 ? 1 : 0);
                            Material there = region.getType(bx, by, z);
                            if (there.isSolid() && there != Material.BEDROCK) region.setType(bx, by, z, ore);
                        }
                    }
            }
        };
    }

    // ---------- shooting ----------

    /** True when the player still has a shot; starts the cooldown after the last one. */
    private boolean shot(Player p, Gear g, boolean right, int shots, int seconds) {
        String id = p.getUniqueId() + g.name() + right;
        long wait = ready.getOrDefault(id, 0L) - System.currentTimeMillis();
        if (wait > 0) { p.sendActionBar(Items.text(g.title + " recharging: " + (wait / 1000 + 1) + "s", NamedTextColor.RED)); return false; }
        int n = used.merge(id, 1, Integer::sum);
        if (n >= shots) { used.remove(id); ready.put(id, System.currentTimeMillis() + seconds * 1000L); }
        if (shots > 1) p.sendActionBar(Items.text(g.title + ": " + (shots - n) + " left", NamedTextColor.GREEN));
        return true;
    }

    Bolt bolt(LivingEntity owner, Vector dir, String model, float size, float power, double damage, boolean breaks, Color color) {
        Bolt b = new Bolt();
        b.owner = owner;
        b.at = owner.getEyeLocation().add(dir.clone().multiply(1.2));
        b.velocity = dir.clone().normalize().multiply(1.6);
        b.power = power; b.damage = damage; b.breaks = breaks; b.color = color;
        ItemStack item = new ItemStack(Material.SNOWBALL);
        ItemMeta meta = item.getItemMeta();
        meta.setItemModel(new NamespacedKey("incursion", model));
        item.setItemMeta(meta);
        b.look = owner.getWorld().spawn(b.at, ItemDisplay.class, d -> {
            d.setItemStack(item);
            d.setBillboard(Display.Billboard.CENTER);
            d.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(size), new Quaternionf()));
            d.setBrightness(new Display.Brightness(15, 15));
            d.setTeleportDuration(1);
            d.setPersistent(false);
        });
        bolts.add(b);
        owner.getWorld().playSound(b.at, Sound.ENTITY_BLAZE_SHOOT, 1, 1.4f);
        return b;
    }

    private void dust(Location l, Color c, int count, double spread, float size) {
        l.getWorld().spawnParticle(Particle.DUST, l, count, spread, spread, spread, 0, new Particle.DustOptions(c, size));
    }

    private void hurt(LivingEntity target, double amount, LivingEntity from) {
        hurting = true;
        target.damage(amount, from);
        hurting = false;
    }

    void tick() {
        for (Bolt b : new ArrayList<>(bolts)) {
            World w = b.at.getWorld();
            RayTraceResult hit = w.rayTrace(b.at, b.velocity.clone().normalize(), b.velocity.length(), FluidCollisionMode.NEVER,
                    true, .4, e -> e instanceof LivingEntity && e != b.owner);
            if (hit == null && --b.life > 0 && b.at.clone().add(b.velocity).isChunkLoaded()) {
                b.at.add(b.velocity);
                b.look.teleport(b.at);
                dust(b.at, b.color, 6, .2, 1.3f);
                continue;
            }
            bolts.remove(b);
            b.look.remove();
            Location end = hit == null ? b.at : hit.getHitPosition().toLocation(w);
            dust(end, b.color, 60, 1.2, 2f);
            if (hit != null && hit.getHitEntity() instanceof LivingEntity target) {
                hurt(target, b.damage, b.owner);
                if ("force".equals(b.effect)) target.setVelocity(b.velocity.clone().setY(.6));
            }
            if ("web".equals(b.effect)) web(end);
            if (b.power > 0) w.createExplosion(end, b.power, false, b.breaks, b.owner);
        }
    }

    private void web(Location l) {
        List<Block> placed = new ArrayList<>();
        for (int x = -1; x <= 1; x++)
            for (int y = 0; y <= 1; y++)
                for (int z = -1; z <= 1; z++) {
                    Block block = l.clone().add(x, y, z).getBlock();
                    if (block.getType().isAir()) { block.setType(Material.COBWEB, false); webs.add(block); placed.add(block); }
                }
        Bukkit.getScheduler().runTaskLater(plugin, () -> placed.forEach(this::unweb), 100);
    }

    private void unweb(Block b) {
        if (webs.remove(b) && b.getType() == Material.COBWEB) b.setType(Material.AIR);
    }

    void clear() {
        bolts.forEach(b -> b.look.remove());
        bolts.clear();
        new ArrayList<>(webs).forEach(this::unweb);
    }

    private void beam(Player p, double range, double damage, float power, float thickness) {
        World w = p.getWorld();
        Location from = p.getEyeLocation();
        Vector dir = from.getDirection();
        RayTraceResult hit = w.rayTrace(from, dir, range, FluidCollisionMode.NEVER, true, thickness, e -> e instanceof LivingEntity && e != p);
        double length = hit == null ? range : hit.getHitPosition().distance(from.toVector());
        for (double d = 1; d < length; d += .4) dust(from.clone().add(dir.clone().multiply(d)), Color.RED, 3, thickness / 3, 1.2f);
        w.playSound(from, Sound.ENTITY_GUARDIAN_ATTACK, 1, 2);
        if (hit == null) return;
        Location end = hit.getHitPosition().toLocation(w);
        if (hit.getHitEntity() instanceof LivingEntity t) hurt(t, damage, p);
        w.createExplosion(end, power, false, true, p);
    }

    private void fire(Player p, Gear g, boolean right) {
        Vector look = p.getEyeLocation().getDirection();
        switch (g) {
            case DOOM_GAUNTLET -> {
                if (!right && shot(p, g, false, 10, 30)) bolt(p, look, "hex", .7f, 1.3f, 9, true, Color.LIME);
                if (right && shot(p, g, true, 1, 60)) bolt(p, look, "hex", 3f, 6f, 30, true, Color.LIME);
            }
            case STORM_STAFF -> {
                if (!right && shot(p, g, false, 5, 20)) {
                    Block target = p.getTargetBlockExact(60);
                    if (target != null) p.getWorld().strikeLightning(target.getLocation().add(.5, 1, .5));
                }
                if (right && shot(p, g, true, 1, 45)) bolt(p, look, "storm", 2f, 4f, 22, true, Color.AQUA);
            }
            case CARD_DECK -> {
                if (!right && shot(p, g, false, 12, 20)) bolt(p, look, "card", .6f, 1f, 7, true, Color.FUCHSIA);
                if (right && shot(p, g, true, 1, 30))
                    for (int i = -4; i <= 4; i++) bolt(p, look.clone().rotateAroundY(i * .1), "card", .6f, 1.2f, 8, true, Color.FUCHSIA);
            }
            case RUBY_LENS -> {
                if (!right && shot(p, g, false, 8, 20)) beam(p, 40, 9, 1f, .3f);
                if (right && shot(p, g, true, 1, 45)) beam(p, 60, 28, 4f, 1.2f);
            }
            case MUTANT_STAFF -> {
                if (!right && shot(p, g, false, 8, 15)) bolt(p, look, "force", .8f, 0, 8, false, Color.PURPLE).effect = "force";
                if (right && shot(p, g, true, 1, 5)) p.setVelocity(look.clone().multiply(1.3).setY(1));
            }
            case WEB_SHOOTER -> {
                if (!right && shot(p, g, false, 10, 15)) bolt(p, look, "web", .6f, 0, 3, false, Color.WHITE).effect = "web";
                if (right) {
                    Block target = p.getTargetBlockExact(50);
                    if (target == null || !shot(p, g, true, 1, 2)) return;
                    Vector pull = target.getLocation().toVector().subtract(p.getLocation().toVector());
                    for (double d = 1; d < pull.length(); d += .5)
                        dust(p.getEyeLocation().add(pull.clone().normalize().multiply(d)), Color.WHITE, 1, 0, .7f);
                    p.setVelocity(pull.clone().normalize().multiply(Math.min(2.4, pull.length() / 8 + .6)).add(new Vector(0, .35, 0)));
                    p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 80, 0));
                }
            }
            case REPULSOR -> {
                if (!right && shot(p, g, false, 10, 20)) bolt(p, look, "repulse", .6f, 1f, 8, true, Color.fromRGB(150, 220, 255));
                if (right && p.isSneaking()) {
                    if (shot(p, g, false, 10, 20)) {
                        p.setVelocity(look.clone().multiply(2));
                        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 160, 0));
                    }
                } else if (right && shot(p, g, true, 1, 45)) bolt(p, look, "repulse", 2.2f, 4f, 22, true, Color.fromRGB(150, 220, 255));
            }
            default -> { }
        }
    }

    private boolean weapon(Gear g) { return g != null && g.material == Material.BLAZE_ROD; }

    @EventHandler
    public void click(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || e.getAction() == Action.PHYSICAL) return;
        Gear g = gear(e.getItem());
        if (!weapon(g)) return;
        boolean right = e.getAction().isRightClick();
        Block b = e.getClickedBlock();
        // tables, alarms and the castle altar keep working while holding a weapon
        if (right && b != null && (plugin.blocks.containsKey(IncursionPlugin.key(b)) || b.getType() == Material.REINFORCED_DEEPSLATE)) return;
        e.setCancelled(true);
        fire(e.getPlayer(), g, right);
    }

    @EventHandler
    public void punch(EntityDamageByEntityEvent e) {
        if (hurting || e.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK || !(e.getDamager() instanceof Player p)) return;
        Gear g = gear(p.getInventory().getItemInMainHand());
        if (!weapon(g)) return;
        e.setCancelled(true);
        fire(p, g, false);
    }

    // ---------- ores and planet perks ----------

    @EventHandler(ignoreCancelled = true)
    public void mine(BlockBreakEvent e) {
        Block b = e.getBlock();
        if (webs.remove(b)) { e.setDropItems(false); return; }
        Planet here = plugin.planetOf(b.getWorld());
        if (here == null || plugin.blocks.containsKey(IncursionPlugin.key(b)) || e.getPlayer().getGameMode() == GameMode.CREATIVE) return;
        ItemStack tool = e.getPlayer().getInventory().getItemInMainHand();
        Gear ore = ORES.get(b.getType());
        if (ore != null) {
            e.setDropItems(false);
            if (tool.getType().name().endsWith("_PICKAXE")) {
                ItemStack drop = create(ore);
                drop.setAmount(1 + new Random().nextInt(2));
                b.getWorld().dropItemNaturally(b.getLocation(), drop);
            }
            return;
        }
        if (tool.containsEnchantment(Enchantment.SILK_TOUCH)) return;
        String name = b.getType().name();
        boolean bonus = switch (here.kind()) {
            case AVENGERS -> name.endsWith("DIAMOND_ORE");
            case SPIDER -> name.endsWith("GOLD_ORE") || name.endsWith("EMERALD_ORE");
            case STARK -> name.endsWith("IRON_ORE") || name.endsWith("COPPER_ORE") || name.endsWith("REDSTONE_ORE");
            default -> false;
        };
        if (bonus) b.getDrops(tool, e.getPlayer()).forEach(d -> b.getWorld().dropItemNaturally(b.getLocation(), d));
    }

    private Planet.Kind kindAt(Entity e) {
        Planet p = plugin.planetOf(e.getWorld());
        return p == null ? null : p.kind();
    }

    @EventHandler(ignoreCancelled = true)
    public void damage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        Planet.Kind k = kindAt(p);
        if (k == Planet.Kind.SPIDER && e.getCause() == EntityDamageEvent.DamageCause.FALL) e.setDamage(e.getDamage() * 2);
        if (k == Planet.Kind.DOOM && e instanceof EntityDamageByEntityEvent by && by.getDamager() instanceof Monster) e.setDamage(e.getDamage() * 1.5);
    }

    @EventHandler
    public void loot(EntityDeathEvent e) {
        if (!(e.getEntity() instanceof Monster m) || m.getCanPickupItems() || m.getKiller() == null || kindAt(m) != Planet.Kind.DOOM) return;
        e.getDrops().addAll(e.getDrops().stream().map(ItemStack::clone).toList());
    }

    @EventHandler
    public void xp(PlayerExpChangeEvent e) {
        if (kindAt(e.getPlayer()) == Planet.Kind.XMEN) e.setAmount(e.getAmount() * 2);
    }

    void downsides() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            Planet.Kind k = kindAt(p);
            PotionEffectType t = k == Planet.Kind.AVENGERS ? PotionEffectType.HUNGER
                    : k == Planet.Kind.XMEN ? PotionEffectType.WEAKNESS
                    : k == Planet.Kind.STARK ? PotionEffectType.GLOWING : null;
            if (t != null) p.addPotionEffect(new PotionEffect(t, 60, 0, true, false, true));
        }
    }
}
