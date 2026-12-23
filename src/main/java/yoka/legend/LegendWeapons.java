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
import java.util.function.IntConsumer;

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

    private static final List<String> SKINS = List.of("naga", "blackhole", "bulan", "waktu", "sakura", "tombak", "thor", "galaxy", "berserker", "jiwa");

    private NamespacedKey idKey;
    private NamespacedKey killKey;
    private final Map<String, Long> cooldowns = new HashMap<>();
    private final Set<Mob> frozen = new HashSet<>();
    private boolean skillDamage;
    private final Map<UUID, Long> auraTime = new HashMap<>();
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
        meta.setItemModel(new NamespacedKey("yoka", SKINS.get(id)));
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
            case 0 -> { dragon(p); dragonSpirit(p); }
            case 1 -> blackHole(p);
            case 2 -> flying(p, Particle.SWEEP_ATTACK, damage(2, 10), 20, false, false);
            case 3 -> { stopTime(p); clockSpirit(p); }
            case 4 -> { sakura(p); sakuraSpirit(p); }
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
                holeSpirit(center, ticks);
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
                Vector face = back ? p.getEyeLocation().toVector().subtract(at.toVector()) : dir.clone();
                if (face.lengthSquared() > 0.01) projectileSpirit(particle, at, face.normalize(), step);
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
                galaxySpirit(arrow, ticks);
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
                if (auraReady(p)) demonSpirit(p);
            }
        } else if (id == 9) {
            int kills = item.getItemMeta().getPersistentDataContainer()
                    .getOrDefault(killKey, PersistentDataType.INTEGER, 0);
            e.setDamage(e.getDamage() + Math.min(10, kills * 0.5));
            if (auraReady(p)) soulSpirit(e.getEntity().getLocation(), 1);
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
        soulSpirit(e.getEntity().getLocation(), 3);
        p.sendActionBar(Component.text("Jiwa terkumpul: " + kills, NamedTextColor.DARK_PURPLE));
    }

    // ================= ROH SENJATA (partikel) =================

    private static Color rgb(int hex) {
        return Color.fromRGB(hex);
    }

    private void dot(Location at, int hex, float size) {
        at.getWorld().spawnParticle(Particle.DUST, at, 1, 0, 0, 0, 0, new Particle.DustOptions(rgb(hex), size));
    }

    private void stroke(Location a, Location b, int hex, float size) {
        Vector d = b.toVector().subtract(a.toVector());
        int n = Math.max(1, (int) (d.length() / 0.18));
        for (int i = 0; i <= n; i++) dot(a.clone().add(d.clone().multiply((double) i / n)), hex, size);
    }

    /** Titik relatif: depan, kanan, atas. */
    private Location rel(Location o, Vector f, double front, double right, double up) {
        Vector r = f.clone().crossProduct(new Vector(0, 1, 0));
        if (r.lengthSquared() < 0.001) r = new Vector(1, 0, 0);
        r.normalize();
        Vector u = r.clone().crossProduct(f).normalize();
        return o.clone().add(f.clone().multiply(front)).add(r.multiply(right)).add(u.multiply(up));
    }

    private void anim(int ticks, IntConsumer frame) {
        new BukkitRunnable() {
            int t;

            @Override
            public void run() {
                if (t >= ticks) {
                    cancel();
                    return;
                }
                frame.accept(t++);
            }
        }.runTaskTimer(this, 0, 1);
    }

    private boolean auraReady(Player p) {
        long now = System.currentTimeMillis();
        if (now - auraTime.getOrDefault(p.getUniqueId(), 0L) < 1000) return false;
        auraTime.put(p.getUniqueId(), now);
        return true;
    }

    private Location serpent(Location o, Vector f, double d) {
        return rel(o, f, d, Math.sin(d * 0.9) * 0.9, Math.cos(d * 0.7) * 0.5);
    }

    private void dragonSpirit(Player p) {
        Location o = p.getEyeLocation().add(0, -0.3, 0);
        Vector f = o.getDirection();
        anim(24, t -> {
            double head = 2 + t * 0.5;
            for (int i = 1; i <= 16; i++) {
                double d = head - i * 0.35;
                if (d < 0.5) break;
                Location body = serpent(o, f, d);
                dot(body, i % 2 == 0 ? 0xD81E05 : 0xFF7A00, 2.2f - i * 0.09f);
                dot(body.clone().add(0, 0.3, 0), 0xFFD030, 0.8f);
                if (i == 4) {
                    double flap = Math.sin(t * 0.8) * 0.9;
                    for (int side : new int[]{-1, 1}) {
                        Location tip = rel(body, f, -0.8, side * 2.4, 0.6 + flap);
                        Location mid = rel(body, f, 0.3, side * 1.2, 0.9 + flap / 2);
                        stroke(body, mid, 0xB01000, 1.2f);
                        stroke(mid, tip, 0xFF5000, 1.2f);
                        stroke(tip, rel(body, f, -1.2, side * 0.8, -0.1), 0xFF9000, 0.9f);
                    }
                }
            }
            Location h = serpent(o, f, head);
            Location nose = rel(h, f, 0.9, 0, -0.05);
            double jaw = 0.25 + Math.abs(Math.sin(t * 0.5)) * 0.3;
            for (int side : new int[]{-1, 1}) {
                Location cheek = rel(h, f, 0, side * 0.45, 0.1);
                stroke(cheek, nose, 0xFF3000, 1.4f);
                stroke(cheek, rel(h, f, 0.8, 0, -jaw), 0xC01800, 1.2f);
                stroke(rel(h, f, 0, side * 0.3, 0.35), rel(h, f, -0.8, side * 0.7, 0.95), 0xFFE070, 1.0f);
                dot(rel(h, f, 0.25, side * 0.25, 0.3), 0xFFFF40, 1.6f);
            }
            h.getWorld().spawnParticle(Particle.FLAME, nose, 6, 0.15, 0.15, 0.15, 0.04);
        });
    }

    private void holeSpirit(Location c, int ticks) {
        for (int arm = 0; arm < 4; arm++) {
            for (int i = 0; i < 18; i++) {
                double r = 0.4 + i * 0.17;
                double a = arm * Math.PI / 2 + i * 0.28 - ticks * 0.18;
                dot(c.clone().add(Math.cos(a) * r, Math.sin(a * 2) * 0.12, Math.sin(a) * r),
                        i < 6 ? 0x14001E : (i < 12 ? 0x6A1FB0 : 0xD58CFF), 1.4f);
            }
        }
        for (int i = 0; i < 24; i++) {
            double a = i * Math.PI / 12;
            dot(c.clone().add(Math.cos(a) * 0.6, Math.sin(a) * 0.6, 0), 0x2A0050, 1.5f);
        }
    }

    private void projectileSpirit(Particle kind, Location at, Vector f, int step) {
        if (step < 2) return;
        if (kind == Particle.SWEEP_ATTACK) { // roh bulan sabit
            for (int i = -12; i <= 12; i++) {
                double a = i * Math.PI / 18;
                double thick = Math.cos(i * Math.PI / 26);
                dot(rel(at, f, 0, Math.sin(a) * 1.8, Math.cos(a) * 1.8 - 0.9), 0xD8E6FF, 1.3f);
                dot(rel(at, f, -0.3, Math.sin(a) * 1.8, Math.cos(a) * 1.8 - 0.9 - thick * 0.6), 0x6F8CFF, 1.0f);
            }
        } else if (kind == Particle.END_ROD) { // roh burung emas
            double flap = Math.sin(step * 0.9) * 0.7;
            for (int side : new int[]{-1, 1}) {
                Location mid = rel(at, f, -0.3, side * 1.0, 0.4 + flap / 2);
                Location tip = rel(at, f, -1.1, side * 2.1, flap);
                stroke(at, mid, 0xFFF2A0, 1.2f);
                stroke(mid, tip, 0xFFC020, 1.2f);
                stroke(mid, rel(at, f, -1.3, side * 0.9, flap / 3), 0xFFD860, 0.8f);
            }
            stroke(at, rel(at, f, -1.8, 0, 0), 0xFFB000, 1.0f);
            dot(rel(at, f, 0.5, 0, 0.1), 0xFFFFFF, 1.6f);
        } else { // roh palu petir raksasa
            Location head = rel(at, f, 0, 0, 0.4);
            for (int side : new int[]{-1, 1}) {
                stroke(rel(head, f, 0, -1.0, side * 0.55), rel(head, f, 0, 1.0, side * 0.55), 0x9FD8FF, 1.3f);
                stroke(rel(head, f, 0, side * 1.0, -0.55), rel(head, f, 0, side * 1.0, 0.55), 0x9FD8FF, 1.3f);
            }
            stroke(rel(head, f, 0, 0, -0.55), rel(head, f, 0, 0, -1.8), 0x3D7DFF, 1.2f);
            head.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, head, 12, 0.8, 0.6, 0.8, 0.1);
        }
    }

    private void clockSpirit(Player p) {
        Location c = p.getLocation().add(0, 0.15, 0);
        anim(60, t -> {
            if (t % 3 != 0) return;
            for (int i = 0; i < 72; i++) {
                double a = i * Math.PI / 36;
                dot(c.clone().add(Math.cos(a) * 6, 0, Math.sin(a) * 6), 0x40F0F0, 1.2f);
            }
            for (int i = 0; i < 12; i++) {
                double a = i * Math.PI / 6;
                stroke(c.clone().add(Math.cos(a) * 5, 0, Math.sin(a) * 5),
                        c.clone().add(Math.cos(a) * 5.8, 0, Math.sin(a) * 5.8), 0xFFD040, 1.3f);
            }
            double big = t * 0.04;
            stroke(c, c.clone().add(Math.cos(big) * 4.5, 0, Math.sin(big) * 4.5), 0xFFFFFF, 1.2f);
            stroke(c, c.clone().add(Math.cos(big / 6) * 2.8, 0, Math.sin(big / 6) * 2.8), 0xFFD040, 1.5f);
        });
    }

    private void sakuraSpirit(Player p) {
        anim(30, t -> {
            if (!p.isOnline()) return;
            Location base = p.getLocation();
            for (int strand = 0; strand < 2; strand++) {
                for (int i = 0; i < 10; i++) {
                    double a = t * 0.45 + i * 0.45 + strand * Math.PI;
                    dot(base.clone().add(Math.cos(a) * 1.2, i * 0.25, Math.sin(a) * 1.2),
                            i % 3 == 0 ? 0xFFFFFF : 0xFF8EC0, 1.1f);
                }
            }
            base.getWorld().spawnParticle(Particle.CHERRY_LEAVES, base.clone().add(0, 2, 0), 5, 1, 0.3, 1, 0);
        });
    }

    private void galaxySpirit(AbstractArrow arrow, int ticks) {
        Vector f = arrow.getVelocity();
        if (f.lengthSquared() < 0.01) return;
        f.normalize();
        for (int i = 0; i < 3; i++) {
            double a = ticks * 0.6 + i * Math.PI * 2 / 3;
            dot(rel(arrow.getLocation(), f, 0, Math.cos(a) * 0.7, Math.sin(a) * 0.7),
                    i == 0 ? 0x8A4CFF : (i == 1 ? 0x40E0FF : 0xFF70D0), 1.3f);
        }
    }

    private void demonSpirit(Player p) {
        anim(12, t -> {
            if (!p.isOnline()) return;
            Vector f = p.getLocation().getDirection().setY(0);
            if (f.lengthSquared() < 0.001) return;
            f.normalize();
            Location h = rel(p.getLocation().add(0, 2.4, 0), f, -0.9, 0, t * 0.03);
            for (int side : new int[]{-1, 1}) {
                stroke(rel(h, f, 0, side * 0.5, 0.3), rel(h, f, 0, side * 1.2, 0.8), 0x8A0000, 1.3f);
                stroke(rel(h, f, 0, side * 1.2, 0.8), rel(h, f, 0, side * 1.0, 1.4), 0xFF2000, 1.0f);
                stroke(rel(h, f, 0, side * 0.6, 0.25), rel(h, f, 0, 0, -0.7), 0xB00000, 1.3f);
                stroke(rel(h, f, 0, side * 0.15, 0.0), rel(h, f, 0, side * 0.4, 0.15), 0xFFE000, 1.2f);
            }
        });
    }

    private void soulSpirit(Location from, int count) {
        Location o = from.clone().add(0, 0.8, 0);
        anim(24, t -> {
            for (int n = 0; n < count; n++) {
                double a = t * 0.3 + n * Math.PI * 2 / count;
                Location head = o.clone().add(Math.cos(a) * 0.8, t * 0.1, Math.sin(a) * 0.8);
                dot(head, 0xD8FFF0, 2.0f);
                for (int i = 1; i <= 5; i++) {
                    double back = a - i * 0.25;
                    dot(o.clone().add(Math.cos(back) * 0.8, t * 0.1 - i * 0.18, Math.sin(back) * 0.8),
                            0x30E0A0, 1.5f - i * 0.2f);
                }
            }
            if (t % 6 == 0) o.getWorld().spawnParticle(Particle.SOUL, o, 2, 0.3, 0.3, 0.3, 0.02);
        });
    }
}
