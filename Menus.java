package me.incursion;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class Menus implements Listener {
    private final IncursionPlugin plugin;
    private final Set<UUID> renaming = ConcurrentHashMap.newKeySet();
    Menus(IncursionPlugin plugin) { this.plugin = plugin; }

    static class Menu implements InventoryHolder {
        final String kind, data;
        Inventory inv;
        Menu(String kind, String data, int size, String title) {
            this.kind = kind;
            this.data = data;
            inv = Bukkit.createInventory(this, size, Items.text(title, NamedTextColor.DARK_PURPLE));
        }
        @Override public Inventory getInventory() { return inv; }
    }

    void table(Player p) { planetList(p, "table", "Planet Table"); }
    void travel(Player p) { planetList(p, "travel", "Fly to which planet?"); }

    private void planetList(Player p, String kind, String title) {
        Menu m = new Menu(kind, "", 27, title);
        int slot = 0;
        for (Planet pl : plugin.planets.values()) {
            if (slot >= 27) break;
            boolean own = pl.members.contains(p.getUniqueId());
            m.inv.setItem(slot++, Items.icon(pl.destroyed ? Material.BARRIER : pl.land(), pl.id + ". " + pl.name,
                    plugin.game.involved(pl) ? NamedTextColor.RED : NamedTextColor.GREEN,
                    "Theme: " + pl.theme().title + "  |  Buff: " + pl.theme().buff,
                    "Relic: " + Themes.relicName(pl.theme()) + " at X 150 Z 150",
                    "Players: " + pl.members.size() + "/" + plugin.getConfig().getInt("max-players"),
                    pl.destroyed ? "DESTROYED" : plugin.game.involved(pl) ? "INCURSION!" : "Safe",
                    kind.equals("travel") ? "Click to fly here" : own ? "Yours: click to travel home, or rename if there" : "Click to join"));
        }
        p.openInventory(m.inv);
    }

    void alarm(Player p, String key) {
        Menu m = new Menu("alarm", key, 9, "Planet Alarm");
        toggle(m, 3, key, "intruder", Material.ENDER_EYE, "Outsiders arriving");
        toggle(m, 5, key, "incursion", Material.REDSTONE_TORCH, "Incursions");
        p.openInventory(m.inv);
    }

    private void toggle(Menu m, int slot, String key, String kind, Material icon, String name) {
        boolean on = !plugin.alarmOff.getOrDefault(key, Set.of()).contains(kind);
        m.inv.setItem(slot, Items.icon(icon, name, on ? NamedTextColor.GREEN : NamedTextColor.RED, on ? "ON" : "OFF", "Click to switch"));
    }

    @EventHandler
    public void click(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Menu m)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != m.inv || !(e.getWhoClicked() instanceof Player p)) return;
        int slot = e.getSlot();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (m.kind.equals("alarm")) {
                if (slot != 3 && slot != 5) return;
                String kind = slot == 3 ? "intruder" : "incursion";
                Set<String> off = plugin.alarmOff.computeIfAbsent(m.data, k -> new HashSet<>());
                if (!off.remove(kind)) off.add(kind);
                plugin.save();
                alarm(p, m.data);
                return;
            }
            List<Planet> list = new ArrayList<>(plugin.planets.values());
            if (slot >= list.size()) return;
            Planet pl = list.get(slot);
            p.closeInventory();
            if (m.kind.equals("travel")) plugin.ships.fly(p, pl);
            else if (pl.members.contains(p.getUniqueId()) && p.getWorld() == pl.world()) {
                renaming.add(p.getUniqueId());
                plugin.msg(p, "Type the new planet name in chat.", NamedTextColor.AQUA);
            } else plugin.join(p, pl);
        });
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void chat(AsyncChatEvent e) {
        Player p = e.getPlayer();
        if (!renaming.remove(p.getUniqueId())) return;
        e.setCancelled(true);
        String name = PlainTextComponentSerializer.plainText().serialize(e.message()).trim();
        Bukkit.getScheduler().runTask(plugin, () -> {
            Planet pl = plugin.team(p.getUniqueId());
            if (pl == null || name.isEmpty() || name.length() > 24) { plugin.msg(p, "Use 1-24 characters.", NamedTextColor.RED); return; }
            pl.name = name;
            plugin.save();
            plugin.msg(p, "Planet renamed to " + name, NamedTextColor.GREEN);
        });
    }
}
