package yoka.legend;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.*;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.*;

public class LegendWeapons extends JavaPlugin implements Listener {

    private record Weapon(String name, Material material, int cooldown, String info) {}

    private static final List<Weapon> WEAPONS = List.of(
            new Weapon("Pedang Naga", Material.NETHERITE_SWORD, 8, "Klik kanan: semburan api naga"),
            new Weapon("Pedang Black Hole", Material.NETHERITE_SWORD, 20, "Klik kanan: menyedot musuh"),
            new Weapon("Sabit Bulan", Material.NETHERITE_HOE, 6, "Klik kanan: tebasan jarak jauh"),
            new Weapon("Pedang Waktu", Material.DIAMOND_SWORD, 30, "Klik kanan: menghentikan waktu"),
            new Weapon("Katana Sakura", Material.IRON_SWORD, 8, "Klik kanan: dash sakura"),
            new Weapon("Tombak Dewa", Material.TRIDENT, 10, "Klik kanan: lempar, lalu kembali"),
            new Weapon("Palu Thor", Material.MACE, 12, "Klik kanan: lempar palu petir"),
            new Weapon("Busur Galaxy", Material.BOW, 5, "Panah mengejar musuh"),
            new Weapon("Kapak Berserker", Material.NETHERITE_AXE, 0, "Makin sekarat makin sakit"),
            new Weapon("Pedang Jiwa", Material.NETHERITE_SWORD, 0, "Makin banyak kill makin kuat"));

    private NamespacedKey idKey;
    private NamespacedKey killKey;
    private final Map<String, Long> cooldowns = new HashMap<>();
    private final Set<Mob> frozen = new HashSet<>();
    private boolean skillDamage;
    private boolean lastHitAllowed;
    private Entity lastTarget;

    @Override
    public void onEnable() {
        idKey = new NamespacedKey(this, "id");
        killKey = new NamespacedKey(this, "kills");
        getServer().getPluginManager().registerEvents(this, this);
    }

    @Override
    public void onDisable() {
        frozen.forEach(m -> m.setAI(true));
        frozen.clear();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            for (int i = 0; i < WEAPONS.size(); i++) {
                sender.sendMessage((i + 1) + ". " + WEAPONS.get(i).name());
            }
            return false;
        }
        if (args[0].equalsIgnoreCase("damage") || args[0].equalsIgnoreCase("cd")) {
            setValue(sender, args);
            return true;
        }
        Player target = args.length > 1 ? Bukkit.getPlayerExact(args[1])
                : sender instanceof Player p ? p : null;
        if (target == null) {
            sender.sendMessage("Player tidak ditemukan.");
            return true;
        }
        if (args[0].equalsIgnoreCase("all")) {
            for (int i = 0; i < WEAPONS.size(); i++) give(target, i);
            return true;
        }
        try {
            int id = Integer.parseInt(args[0]) - 1;
            if (id < 0 || id >= WEAPONS.size()) return false;
            give(target, id);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /** /legend damage <1-7> <angka>  atau  /legend cd <1-8> <detik> */
    private void setValue(CommandSender sender, String[] args) {
        String type = args[0].toLowerCase(Locale.ROOT);
        int max = type.equals("damage") ? 7 : 8;
        try {
            int no = Integer.parseInt(args[1]);
            int value = Integer.parseInt(args[2]);
            if (no < 1 || no > max || value < 0 || value > 1000) throw new NumberFormatException();
            getConfig().set(type + "." + no, value);
            saveConfig();
            sender.sendMessage(WEAPONS.get(no - 1).name() + ": " + type + " = " + value);
        } catch (NumberFormatException | ArrayIndexOutOfBoundsException e) {
            sender.sendMessage("Pakai: /legend " + type + " <1-" + max + "> <angka 0-1000>");
        }
    }

    private int damage(int id, int normal) {
        return getConfig().getInt("damage." + (id + 1), normal);
    }

    private void give(Player player, int id) {
        Weapon w = WEAPONS.get(id);
        ItemStack item = new ItemStack(w.material());
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(w.name(), NamedTextColor.GOLD, TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(Component.text(w.info(), NamedTextColor.GRAY),
                Component.text("Legend by yoka_sl", NamedTextColor.DARK_PURPLE)));
        meta.setUnbreakable(true);
        meta.getPersistentDataContainer().set(idKey, PersistentDataType.INTEGER, id);
        item.setItemMeta(meta);
        player.getInventory().addItem(item).values()
                .forEach(left -> player.getWorld().dropItemNaturally(player.getLocation(), left));
    }

    private int idOf(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return -1;
        Integer id = item.getItemMeta().getPersistentDataContainer().get(idKey, PersistentDataType.INTEGER);
        return id == null ? -1 : id;
    }

    private boolean ready(Player p, int id) {
        String key = p.getUniqueId() + ":" + id;
        long now = System.currentTimeMillis();
        long until = cooldowns.getOrDefault(key, 0L);
        if (now < until) {
            p.sendActionBar(Component.text("Cooldown " + ((until - now) / 1000 + 1) + " detik", NamedTextColor.RED));
            return false;
        }
        cooldowns.put(key, now + getConfig().getInt("cd." + (id + 1), WEAPONS.get(id).cooldown()) * 1000L);
        return true;
    }

    @EventHandler
    public void onUse(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        int id = idOf(e.getItem());
        if (id < 0 || id > 6) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        if (!ready(p, id)) return;
        switch (id) {
            case 0 -> dragon(p);
            case 1 -> blackHole(p);
            case 2 -> flying(p, Particle.SWEEP_ATTACK, damage(2, 10), 20, false, false);
            case 3 -> stopTime(p);
            case 4 -> sakura(p);
            case 5 -> flying(p, Particle.END_ROD, damage(5, 12), 18, true, false);
            case 6 -> flying(p, Particle.ELECTRIC_SPARK, damage(6, 10), 16, true, true);
            default -> { }
        }
    }

    private List<LivingEntity> near(Player p, Location at, double radius) {
        List<LivingEntity> list = new ArrayList<>();
        for (Entity en : at.getWorld().getNearbyEntities(at, radius, radius, radius)) {
            if (en == p || !(en instanceof LivingEntity le) || en instanceof ArmorStand) continue;
            if (en instanceof Player other && (other.getGameMode() == GameMode.CREATIVE
                    || other.getGameMode() == GameMode.SPECTATOR)) continue;
            list.add(le);
        }
        return list;
    }

    /** Damage biasa, jadi proteksi area (WorldGuard, PvP off) tetap berlaku. */
    private boolean hit(Player p, LivingEntity target, double damage) {
        lastTarget = target;
        lastHitAllowed = false;
        skillDamage = true;
        try {
            target.damage(damage, p);
        } finally {
            skillDamage = false;
        }
        return lastHitAllowed;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onResult(EntityDamageByEntityEvent e) {
        if (skillDamage && e.getEntity() == lastTarget) lastHitAllowed = !e.isCancelled();
    }

    private void dragon(Player p) {
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 1f, 1f);
        Vector dir = p.getEyeLocation().getDirection();
        Set<LivingEntity> done = new HashSet<>();
        for (double d = 1; d <= 8; d++) {
            Location at = p.getEyeLocation().add(dir.clone().multiply(d));
            at.getWorld().spawnParticle(Particle.FLAME, at, 30, d * 0.1, d * 0.1, d * 0.1, 0.02);
            for (LivingEntity le : near(p, at, 1.5)) {
                if (done.add(le) && hit(p, le, damage(0, 8))) le.setFireTicks(100);
            }
        }
    }

    private void blackHole(Player p) {
        org.bukkit.block.Block looked = p.getTargetBlockExact(15);
        Location center = looked != null ? looked.getLocation().add(0.5, 1.5, 0.5)
                : p.getEyeLocation().add(p.getEyeLocation().getDirection().multiply(10));
        center.getWorld().playSound(center, Sound.BLOCK_PORTAL_TRIGGER, 0.6f, 1.6f);
        new BukkitRunnable() {
            int ticks;

            @Override
            public void run() {
                if (ticks >= 60 || !p.isOnline() || p.getWorld() != center.getWorld()) {
                    cancel();
                    return;
                }
                center.getWorld().spawnParticle(Particle.PORTAL, center, 80, 0.5, 0.5, 0.5, 1);
                for (LivingEntity le : near(p, center, 7)) {
                    if (ticks % 20 == 0 && !hit(p, le, damage(1, 3))) continue;
                    Vector pull = center.toVector().subtract(le.getLocation().toVector());
                    if (pull.lengthSquared() > 1) le.setVelocity(pull.normalize().multiply(0.45));
                }
                ticks += 5;
            }
        }.runTaskTimer(this, 0, 5);
    }

    private void flying(Player p, Particle particle, double damage, int range, boolean comeBack, boolean lightning) {
        Location at = p.getEyeLocation();
        Vector dir = at.getDirection();
        p.getWorld().playSound(at, Sound.ITEM_TRIDENT_THROW, 1f, 0.8f);
        new BukkitRunnable() {
            final Set<LivingEntity> done = new HashSet<>();
            boolean back;
            int step;

            @Override
            public void run() {
                if (!p.isOnline() || p.getWorld() != at.getWorld() || step > range * 3) {
                    cancel();
                    return;
                }
                if (back) {
                    Vector home = p.getEyeLocation().toVector().subtract(at.toVector());
                    if (home.length() < 1.5) {
                        cancel();
                        return;
                    }
                    at.add(home.normalize().multiply(1.2));
                } else {
                    at.add(dir);
                    if (++step >= range || !at.getBlock().isPassable()) {
                        if (!comeBack) {
                            cancel();
                            return;
                        }
                        back = true;
                        done.clear();
                    }
                }
                if (back) step++;
                at.getWorld().spawnParticle(particle, at, 6, 0.2, 0.2, 0.2, 0);
                for (LivingEntity le : near(p, at, 1.6)) {
                    if (done.add(le) && hit(p, le, damage) && lightning) {
                        le.getWorld().strikeLightningEffect(le.getLocation());
                        le.setFireTicks(40);
                    }
                }
            }
        }.runTaskTimer(this, 0, 1);
    }

    private void stopTime(Player p) {
        p.getWorld().playSound(p.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 1f, 0.5f);
        List<Mob> mine = new ArrayList<>();
        for (LivingEntity le : near(p, p.getLocation(), 8)) {
            if (!hit(p, le, damage(3, 1))) continue;
            le.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 9));
            le.setVelocity(new Vector());
            le.getWorld().spawnParticle(Particle.END_ROD, le.getLocation().add(0, 1, 0), 20, 0.4, 0.8, 0.4, 0);
            if (le instanceof Mob mob && mob.hasAI()) {
                mob.setAI(false);
                frozen.add(mob);
                mine.add(mob);
            }
        }
        getServer().getScheduler().runTaskLater(this, () -> mine.forEach(m -> {
            m.setAI(true);
            frozen.remove(m);
        }), 60);
    }

    private void sakura(Player p) {
        p.setVelocity(p.getLocation().getDirection().multiply(1.6).setY(0.25));
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1f, 1.4f);
        Set<LivingEntity> done = new HashSet<>();
        new BukkitRunnable() {
            int ticks;

            @Override
            public void run() {
                if (ticks++ >= 10 || !p.isOnline()) {
                    cancel();
                    return;
                }
                p.getWorld().spawnParticle(Particle.CHERRY_LEAVES, p.getLocation().add(0, 1, 0), 25, 0.6, 0.6, 0.6, 0);
                for (LivingEntity le : near(p, p.getLocation(), 2)) {
                    if (done.add(le)) hit(p, le, damage(4, 8));
                }
            }
        }.runTaskTimer(this, 0, 1);
    }

    @EventHandler(ignoreCancelled = true)
    public void onShoot(EntityShootBowEvent e) {
        if (!(e.getEntity() instanceof Player p) || idOf(e.getBow()) != 7) return;
        if (!(e.getProjectile() instanceof AbstractArrow arrow) || !ready(p, 7)) return;
        new BukkitRunnable() {
            int ticks;

            @Override
            public void run() {
                if (ticks++ > 100 || !arrow.isValid() || arrow.isInBlock()) {
                    cancel();
                    return;
                }
                arrow.getWorld().spawnParticle(Particle.END_ROD, arrow.getLocation(), 3, 0.1, 0.1, 0.1, 0);
                if (ticks < 4) return;
                near(p, arrow.getLocation(), 8).stream()
                        .filter(le -> arrow.getLocation().getWorld() == le.getWorld())
                        .min(Comparator.comparingDouble(le -> le.getLocation().distanceSquared(arrow.getLocation())))
                        .ifPresent(le -> {
                            Vector to = le.getLocation().add(0, 1, 0).toVector()
                                    .subtract(arrow.getLocation().toVector());
                            if (to.lengthSquared() > 0.01) arrow.setVelocity(to.normalize().multiply(1.4));
                        });
            }
        }.runTaskTimer(this, 0, 1);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMelee(EntityDamageByEntityEvent e) {
        if (skillDamage || !(e.getDamager() instanceof Player p)) return;
        if (e.getCause() != org.bukkit.event.entity.EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        ItemStack item = p.getInventory().getItemInMainHand();
        int id = idOf(item);
        if (id == 8) {
            var max = p.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH);
            if (max != null) {
                double missing = Math.max(0, 1 - p.getHealth() / max.getValue());
                e.setDamage(e.getDamage() * (1 + missing));
            }
        } else if (id == 9) {
            int kills = item.getItemMeta().getPersistentDataContainer()
                    .getOrDefault(killKey, PersistentDataType.INTEGER, 0);
            e.setDamage(e.getDamage() + Math.min(10, kills * 0.5));
        }
    }

    @EventHandler
    public void onKill(EntityDeathEvent e) {
        Player p = e.getEntity().getKiller();
        if (p == null) return;
        ItemStack item = p.getInventory().getItemInMainHand();
        if (idOf(item) != 9) return;
        ItemMeta meta = item.getItemMeta();
        int kills = meta.getPersistentDataContainer().getOrDefault(killKey, PersistentDataType.INTEGER, 0) + 1;
        meta.getPersistentDataContainer().set(killKey, PersistentDataType.INTEGER, kills);
        item.setItemMeta(meta);
        p.sendActionBar(Component.text("Jiwa terkumpul: " + kills, NamedTextColor.DARK_PURPLE));
    }
}
