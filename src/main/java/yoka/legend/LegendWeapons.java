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
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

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
    private final Set<ItemDisplay> effects = new HashSet<>();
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
        effects.forEach(Entity::remove);
        effects.clear();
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
            final ItemDisplay ghost = fx(particle == Particle.SWEEP_ATTACK ? "fx_moon"
                    : particle == Particle.END_ROD ? "fx_bird" : "fx_hammer", p.getEyeLocation(),
                    particle == Particle.ELECTRIC_SPARK ? 1.6f : 1.2f);

            @Override
            public synchronized void cancel() {
                removeFx(ghost);
                super.cancel();
            }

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
                if (face.lengthSquared() > 0.01) {
                    ghost.teleport(at.clone().setDirection(face));
                    if (particle == Particle.ELECTRIC_SPARK) pose(ghost, 1.6f, new Quaternionf().rotateX(step * 0.9f));
                    if (particle == Particle.END_ROD) flap(ghost, 1.3f, step);
                }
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
        ItemDisplay ring = fx("fx_galaxy", arrow.getLocation(), 0.6f);
        new BukkitRunnable() {
            int ticks;

            @Override
            public synchronized void cancel() {
                removeFx(ring);
                super.cancel();
            }

            @Override
            public void run() {
                if (ticks++ > 100 || !arrow.isValid() || arrow.isInBlock()) {
                    cancel();
                    return;
                }
                arrow.getWorld().spawnParticle(Particle.END_ROD, arrow.getLocation(), 3, 0.1, 0.1, 0.1, 0);
                Vector way = arrow.getVelocity();
                if (way.lengthSquared() > 0.01) ring.teleport(arrow.getLocation().setDirection(way));
                pose(ring, 0.6f, new Quaternionf().rotateZ(ticks * 0.6f));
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

    // ================= ROH SENJATA (model 3D) =================

    private ItemDisplay fx(String model, Location at, float scale) {
        ItemStack item = new ItemStack(Material.PAPER);
        ItemMeta meta = item.getItemMeta();
        meta.setItemModel(new NamespacedKey("yoka", model));
        item.setItemMeta(meta);
        ItemDisplay display = at.getWorld().spawn(at, ItemDisplay.class, d -> {
            d.setItemStack(item);
            d.setPersistent(false);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setTeleportDuration(2);
            d.setInterpolationDuration(2);
        });
        pose(display, scale, new Quaternionf());
        effects.add(display);
        return display;
    }

    private void pose(ItemDisplay d, float scale, Quaternionf rotation) {
        pose(d, new Vector3f(scale, scale, scale), rotation);
    }

    private void pose(ItemDisplay d, Vector3f scale, Quaternionf rotation) {
        d.setInterpolationDelay(0);
        d.setTransformation(new Transformation(new Vector3f(), rotation, scale, new Quaternionf()));
    }

    private void flap(ItemDisplay d, float scale, int t) {
        float wide = scale * (0.75f + 0.35f * (float) Math.abs(Math.sin(t * 0.7)));
        pose(d, new Vector3f(wide, scale, scale), new Quaternionf());
    }

    private void removeFx(ItemDisplay d) {
        d.remove();
        effects.remove(d);
    }

    private void anim(int ticks, IntConsumer frame, ItemDisplay... models) {
        new BukkitRunnable() {
            int t;

            @Override
            public void run() {
                if (t >= ticks) {
                    for (ItemDisplay d : models) removeFx(d);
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
        Vector r = f.clone().crossProduct(new Vector(0, 1, 0));
        if (r.lengthSquared() < 0.001) r = new Vector(1, 0, 0);
        r.normalize();
        Vector u = r.clone().crossProduct(f).normalize();
        return o.clone().add(f.clone().multiply(d))
                .add(r.multiply(Math.sin(d * 0.8) * 0.8))
                .add(u.multiply(Math.cos(d * 0.6) * 0.5));
    }

    private void dragonSpirit(Player p) {
        Location o = p.getEyeLocation().add(0, -0.4, 0);
        Vector f = o.getDirection();
        o.setDirection(f);
        ItemDisplay[] parts = new ItemDisplay[14];
        parts[0] = fx("fx_dragon_head", serpent(o, f, 3), 1.7f);
        for (int i = 1; i <= 11; i++) {
            parts[i] = fx("fx_dragon_body", serpent(o, f, 1), 1.4f - i * 0.085f);
        }
        parts[12] = fx("fx_wing_l", serpent(o, f, 1), 2f);
        parts[13] = fx("fx_wing_r", serpent(o, f, 1), 2f);
        anim(36, t -> {
            double head = 3 + t * 0.4;
            for (int i = 0; i <= 11; i++) {
                double d = Math.max(0.3, head - i * 0.65 - (i > 0 ? 0.3 : 0));
                Location at = serpent(o, f, d);
                at.setDirection(serpent(o, f, d + 0.3).toVector().subtract(at.toVector()));
                parts[i].teleport(at);
            }
            float angle = (float) Math.sin(t * 0.6) * 0.7f;
            Location shoulder = parts[2].getLocation();
            parts[12].teleport(shoulder);
            parts[13].teleport(shoulder);
            pose(parts[12], 2f, new Quaternionf().rotateZ(angle));
            pose(parts[13], 2f, new Quaternionf().rotateZ(-angle));
            Location mouth = serpent(o, f, head + 1.3);
            mouth.getWorld().spawnParticle(Particle.FLAME, mouth, 14, 0.25, 0.25, 0.25, 0.06);
        }, parts);
    }

    private void holeSpirit(Location c, int ticks) {
        if (ticks != 0) return;
        ItemDisplay core = fx("fx_hole_core", c, 1f);
        ItemDisplay inner = fx("fx_hole_disk", c, 1f);
        ItemDisplay outer = fx("fx_hole_disk", c, 2f);
        anim(60, t -> {
            float grow = Math.min(1f, (t + 1) / 10f) * Math.min(1f, (60 - t) / 8f);
            pose(core, 1.3f * grow, new Quaternionf().rotateXYZ(t * 0.2f, t * 0.3f, 0));
            pose(inner, 1.3f * grow, new Quaternionf().rotateY(t * 0.45f));
            pose(outer, 2.4f * grow, new Quaternionf().rotateZ(0.35f).rotateY(t * 0.22f));
            c.getWorld().spawnParticle(Particle.REVERSE_PORTAL, c, 20, 0.3, 0.3, 0.3, 0.3);
        }, core, inner, outer);
    }

    private void clockSpirit(Player p) {
        Location c = p.getLocation().add(0, 0.12, 0);
        c.setYaw(0);
        c.setPitch(0);
        ItemDisplay face = fx("fx_clock", c, 5f);
        ItemDisplay longHand = fx("fx_hand", c.clone().add(0, 0.05, 0), 3.5f);
        ItemDisplay shortHand = fx("fx_hand", c.clone().add(0, 0.1, 0), 2.3f);
        anim(60, t -> {
            pose(face, 5f * Math.min(1f, (t + 1) / 8f), new Quaternionf());
            pose(longHand, 3.5f, new Quaternionf().rotateY(-t * 0.1f));
            pose(shortHand, 2.3f, new Quaternionf().rotateY(-t * 0.02f));
        }, face, longHand, shortHand);
    }

    private void sakuraSpirit(Player p) {
        ItemDisplay[] flowers = new ItemDisplay[8];
        for (int i = 0; i < flowers.length; i++) {
            flowers[i] = fx("fx_flower", p.getLocation().add(0, 1, 0), 0.3f);
            flowers[i].setBillboard(Display.Billboard.CENTER);
        }
        anim(30, t -> {
            if (!p.isOnline()) return;
            for (int i = 0; i < flowers.length; i++) {
                double a = t * 0.35 + i * Math.PI / 4;
                Location at = p.getLocation().add(Math.cos(a) * 1.8, 0.4 + (i % 4) * 0.4, Math.sin(a) * 1.8);
                at.setYaw(0);
                at.setPitch(0);
                flowers[i].teleport(at);
            }
            p.getWorld().spawnParticle(Particle.CHERRY_LEAVES, p.getLocation().add(0, 2, 0), 8, 1, 0.3, 1, 0);
        }, flowers);
    }

    private void demonSpirit(Player p) {
        ItemDisplay demon = fx("fx_demon", p.getLocation().add(0, 2.5, 0), 1.5f);
        anim(16, t -> {
            if (!p.isOnline()) return;
            Location at = p.getLocation();
            Vector back = at.getDirection().setY(0);
            if (back.lengthSquared() < 0.001) return;
            back.normalize();
            at.add(back.clone().multiply(-0.9)).add(0, 2.4 + t * 0.03, 0);
            at.setDirection(back);
            demon.teleport(at);
            float size = 1.5f + t * 0.04f;
            pose(demon, size, new Quaternionf());
            at.getWorld().spawnParticle(Particle.SOUL_FIRE_FLAME, at, 3, 0.5, 0.3, 0.5, 0.01);
        }, demon);
    }

    private void soulSpirit(Location from, int count) {
        Location o = from.clone().add(0, 0.8, 0);
        o.setYaw(0);
        o.setPitch(0);
        ItemDisplay[] ghosts = new ItemDisplay[count];
        for (int i = 0; i < count; i++) {
            ghosts[i] = fx("fx_ghost", o, 0.5f);
            ghosts[i].setBillboard(Display.Billboard.CENTER);
        }
        anim(30, t -> {
            for (int n = 0; n < count; n++) {
                double a = t * 0.25 + n * Math.PI * 2 / count;
                ghosts[n].teleport(o.clone().add(Math.cos(a), t * 0.09, Math.sin(a)));
            }
            o.getWorld().spawnParticle(Particle.SOUL, o, 1, 0.3, 0.3, 0.3, 0.02);
        }, ghosts);
    }
}
