package yoka.legend;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.*;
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
import java.util.function.Consumer;
import java.util.function.IntConsumer;

public class LegendWeapons extends JavaPlugin implements Listener {

    private record Weapon(String name, Material material, int cooldown, String skin, String[] skills) {}

    // Urutan jurus: 0 klik kanan, 1 klik kiri, 2 shift+kanan, 3 shift+kiri
    private static final List<Weapon> WEAPONS = List.of(
        new Weapon("Pedang Naga", Material.NETHERITE_SWORD, 8, "naga", new String[]{"Naga Api", "Cakar Naga", "Hujan Meteor", "Cincin Api"}),
        new Weapon("Pedang Black Hole", Material.NETHERITE_SWORD, 20, "blackhole", new String[]{"Lubang Hitam", "Bola Void", "Supernova", "Orbit Gravitasi"}),
        new Weapon("Sabit Bulan", Material.NETHERITE_HOE, 6, "bulan", new String[]{"Tebasan Bulan", "Sabit Kembar", "Gerhana", "Hujan Bulan"}),
        new Weapon("Pedang Waktu", Material.DIAMOND_SWORD, 30, "waktu", new String[]{"Henti Waktu", "Jarum Jam", "Putar Balik", "Menara Jam"}),
        new Weapon("Katana Sakura", Material.IRON_SWORD, 8, "sakura", new String[]{"Dash Sakura", "Tebasan Kelopak", "Badai Sakura", "Bunga Mekar"}),
        new Weapon("Tombak Dewa", Material.TRIDENT, 10, "tombak", new String[]{"Lempar Tombak", "Tusukan Cahaya", "Hujan Tombak", "Pilar Surga"}),
        new Weapon("Palu Thor", Material.MACE, 12, "thor", new String[]{"Lempar Palu", "Percikan Petir", "Murka Langit", "Gempa Guntur"}),
        new Weapon("Busur Galaxy", Material.BOW, 5, "galaxy", new String[]{"Panah Pengejar", "Meteor Kecil", "Panah Kipas", "Rasi Bintang"}),
        new Weapon("Kapak Berserker", Material.NETHERITE_AXE, 6, "berserker", new String[]{"Raungan Iblis", "Belah Bumi", "Putaran Gila", "Lompat Hantam"}),
        new Weapon("Pedang Jiwa", Material.NETHERITE_SWORD, 8, "jiwa", new String[]{"Panggil Arwah", "Sayatan Jiwa", "Sedot Jiwa", "Gerbang Arwah"}));

    private static final String[] KEYS = {"Klik kanan", "Klik kiri", "Shift+kanan", "Shift+kiri"};

    private NamespacedKey idKey, killKey;
    private final Map<String, Long> cooldowns = new HashMap<>();
    private final Set<Mob> frozen = new HashSet<>();
    private final Set<ItemDisplay> effects = new HashSet<>();
    private final Map<UUID, Integer> bowMode = new HashMap<>();
    private boolean skillDamage, lastAllowed;
    private Entity lastTarget;

    @Override public void onEnable() {
        idKey = new NamespacedKey(this, "id");
        killKey = new NamespacedKey(this, "kills");
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getScheduler().runTaskTimer(this, this::aura, 0L, 4L);
    }

    @Override public void onDisable() {
        for (ItemDisplay d : effects) d.remove();
        effects.clear();
        for (Mob m : frozen) m.setAI(true);
        frozen.clear();
    }

    // ================= PERINTAH =================
    @Override public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        if (a.length == 0) {
            for (int i = 0; i < WEAPONS.size(); i++) s.sendMessage((i + 1) + ". " + WEAPONS.get(i).name());
            return true;
        }
        try {
            if (a[0].equalsIgnoreCase("damage") || a[0].equalsIgnoreCase("cd")) {
                int n = Integer.parseInt(a[1]), v = Integer.parseInt(a[2]);
                if (n < 1 || n > WEAPONS.size() || v < 0 || v > 1000) throw new NumberFormatException();
                getConfig().set(a[0].toLowerCase(Locale.ROOT) + "." + n, v);
                saveConfig();
                s.sendMessage(WEAPONS.get(n - 1).name() + ": " + a[0] + " = " + v);
                return true;
            }
            Player t = a.length > 1 ? Bukkit.getPlayerExact(a[1]) : (s instanceof Player p ? p : null);
            if (t == null) { s.sendMessage("Player tidak ditemukan."); return true; }
            if (a[0].equalsIgnoreCase("all")) {
                for (int i = 0; i < WEAPONS.size(); i++) give(t, i);
            } else {
                int n = Integer.parseInt(a[0]);
                if (n < 1 || n > WEAPONS.size()) throw new NumberFormatException();
                give(t, n - 1);
            }
        } catch (NumberFormatException | ArrayIndexOutOfBoundsException e) {
            s.sendMessage("Pakai: /legend <1-10|all> [player] atau /legend damage|cd <1-10> <0-1000>");
        }
        return true;
    }

    private void give(Player p, int i) {
        Weapon w = WEAPONS.get(i);
        ItemStack it = new ItemStack(w.material());
        ItemMeta m = it.getItemMeta();
        m.displayName(Component.text(w.name(), NamedTextColor.GOLD, TextDecoration.BOLD).decoration(TextDecoration.ITALIC, false));
        List<Component> lore = new ArrayList<>();
        for (int k = 0; k < 4; k++) lore.add(Component.text(KEYS[k] + ": " + w.skills()[k], NamedTextColor.GRAY));
        lore.add(Component.text("Legend by yoka_sl", NamedTextColor.DARK_PURPLE));
        m.lore(lore);
        m.setUnbreakable(true);
        m.setItemModel(new NamespacedKey("yoka", w.skin()));
        m.getPersistentDataContainer().set(idKey, PersistentDataType.INTEGER, i);
        it.setItemMeta(m);
        p.getInventory().addItem(it).values().forEach(x -> p.getWorld().dropItemNaturally(p.getLocation(), x));
    }

    private int idOf(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return -1;
        Integer v = it.getItemMeta().getPersistentDataContainer().get(idKey, PersistentDataType.INTEGER);
        return v == null ? -1 : v;
    }

    private int dmg(int id, int def) { return getConfig().getInt("damage." + (id + 1), def); }

    private boolean ready(Player p, int id, int slot, boolean notify) {
        int base = WEAPONS.get(id).cooldown();
        int sec = switch (slot) {
            case 0 -> getConfig().getInt("cd." + (id + 1), base);
            case 1 -> 2;
            case 2 -> 18;
            default -> 12;
        };
        String key = p.getUniqueId() + ":" + id + ":" + slot;
        long now = System.currentTimeMillis(), until = cooldowns.getOrDefault(key, 0L);
        if (now < until) {
            if (notify) p.sendActionBar(Component.text(WEAPONS.get(id).skills()[slot] + " " + ((until - now) / 1000 + 1) + " detik", NamedTextColor.RED));
            return false;
        }
        cooldowns.put(key, now + sec * 1000L);
        return true;
    }

    // ================= INPUT =================
    @EventHandler public void onUse(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || e.getAction() == Action.PHYSICAL) return;
        int id = idOf(e.getItem());
        if (id < 0) return;
        Player p = e.getPlayer();
        boolean right = e.getAction() == Action.RIGHT_CLICK_AIR || e.getAction() == Action.RIGHT_CLICK_BLOCK;
        if (right && id == 7) return; // busur: klik kanan = tarik panah
        if (right) e.setCancelled(true);
        cast(p, id, (right ? 0 : 1) + (p.isSneaking() ? 2 : 0), right || p.isSneaking());
    }

    private void cast(Player p, int id, int slot, boolean notify) {
        if (!ready(p, id, slot, notify)) return;
        p.sendActionBar(Component.text("✦ " + WEAPONS.get(id).skills()[slot] + " ✦", NamedTextColor.GOLD));
        sound(p.getLocation(), id, slot);
        stance(p, id);
        flourish(p, id, slot >= 2);
        switch (id) {
            case 0 -> naga(p, slot);
            case 1 -> hole(p, slot);
            case 2 -> bulan(p, slot);
            case 3 -> waktu(p, slot);
            case 4 -> sakura(p, slot);
            case 5 -> tombak(p, slot);
            case 6 -> thor(p, slot);
            case 7 -> galaxy(p, slot);
            case 8 -> berserk(p, slot);
            default -> jiwa(p, slot);
        }
    }

    // ================= ANIMASI PEGANG & AURA =================
    private static final Color[] COLORS = {
        Color.fromRGB(255, 110, 20), Color.fromRGB(160, 60, 255), Color.fromRGB(170, 200, 255), Color.fromRGB(80, 225, 255),
        Color.fromRGB(255, 130, 180), Color.fromRGB(255, 220, 90), Color.fromRGB(70, 210, 255), Color.fromRGB(150, 100, 255),
        Color.fromRGB(220, 30, 30), Color.fromRGB(60, 225, 180)};

    // pose jurus selama 12 tick, lalu balik ke pose biasa
    private void stance(Player p, int id) {
        if (id == 7) return; // busur sudah punya animasi tarik
        setModel(p.getInventory().getItemInMainHand(), WEAPONS.get(id).skin() + "_skill");
        later(12, () -> {
            for (ItemStack it : p.getInventory().getContents()) {
                int i = idOf(it);
                if (i >= 0 && i != 7) setModel(it, WEAPONS.get(i).skin());
            }
        });
    }

    private void setModel(ItemStack it, String model) {
        ItemMeta m = it.getItemMeta();
        if (m == null) return;
        m.setItemModel(new NamespacedKey("yoka", model));
        it.setItemMeta(m);
    }

    private int auraTick;
    private void aura() {
        auraTick++;
        for (Player p : getServer().getOnlinePlayers()) {
            int id = idOf(p.getInventory().getItemInMainHand());
            if (id < 0 || p.getGameMode() == GameMode.SPECTATOR) continue;
            double a = auraTick * 0.6;
            for (int k = 0; k < 2; k++) {
                Location l = p.getLocation().add(Math.cos(a + k * Math.PI) * 0.7, 0.3 + (auraTick % 8) * 0.2, Math.sin(a + k * Math.PI) * 0.7);
                p.getWorld().spawnParticle(Particle.DUST, l, 1, 0, 0, 0, 0, new Particle.DustOptions(COLORS[id], 0.9f));
            }
        }
    }

    // efek gambar beranimasi sesuai warna senjata tiap jurus keluar
    private void flourish(Player p, int id, boolean big) {
        if (id == 6) return; // Palu Thor punya efek sendiri
        String skin = WEAPONS.get(id).skin();
        Location feet = p.getLocation().add(0, 0.2, 0);
        flash("fx_t_ring_" + skin, feet, new Quaternionf(), 1f, big ? 9f : 4.5f, big ? 24 : 12);
        flash("fx_t_slash_" + skin, front(p, 2.2), face(p.getEyeLocation().getDirection()).rotateZ(big ? -0.8f : 0.6f), 1f, big ? 5f : 3.5f, 9);
        if (big) for (int i = 0; i < 4; i++) {
            double a = i * Math.PI / 2 + Math.PI / 4;
            flash("fx_t_pillar_" + skin, p.getLocation().add(Math.cos(a) * 3.5, 2, Math.sin(a) * 3.5), new Quaternionf(), 0.5f, 2f, 16);
        }
    }

    private void sound(Location l, int id, int slot) {
        l.getWorld().playSound(l, "yoka:" + WEAPONS.get(id).skin() + "." + slot, SoundCategory.PLAYERS, 1.4f, 1f);
    }

    // ================= 10 SENJATA x 4 JURUS =================
    private void naga(Player p, int s) {
        int d = dmg(0, 8);
        Consumer<LivingEntity> burn = e -> e.setFireTicks(80);
        switch (s) {
            case 0 -> { dragon(p); beam(p, 9, Particle.FLAME, d, burn); }
            case 1 -> { for (int i = -1; i <= 1; i++) slash(p, "fx_slash_fire", i * 0.6, 0.7f, 2.2f); strike(p, front(p, 2.5), 2.5, d * 0.5, burn); }
            case 2 -> rain(p, target(p, 16), "fx_meteor", 10, 1.4f, Particle.FLAME, d, burn);
            default -> nova(p, p.getLocation(), "fx_flame", 16, 6, 1.6f, Particle.LAVA, d, burn);
        }
    }

    private void hole(Player p, int s) {
        int d = dmg(1, 3);
        switch (s) {
            case 0 -> vortex(p, target(p, 15).add(0, 1.5, 0), 110, d);
            case 1 -> wave(p, "fx_orb_void", p.getEyeLocation().getDirection(), 14, 0.8, 1.0f, Particle.REVERSE_PORTAL, d * 2, false, null);
            case 2 -> { Location c = target(p, 14).add(0, 1, 0);
                anim(30, t -> spawnDust(c, Color.fromRGB(150, 60, 255), 30, 5.0 * (1 - t / 30.0)), () -> {
                    c.getWorld().spawnParticle(Particle.EXPLOSION_EMITTER, c, 1);
                    nova(p, c, "fx_crystal_void", 20, 7, 1.5f, Particle.END_ROD, d * 4, null); }); }
            default -> orbit(p, "fx_orb_void", 6, 2.8, 120, 0.8f, Particle.PORTAL, d, null);
        }
    }

    private void bulan(Player p, int s) {
        int d = dmg(2, 10);
        Vector dir = p.getEyeLocation().getDirection();
        switch (s) {
            case 0 -> wave(p, "fx_crescent", dir, 22, 1.1, 2.6f, Particle.END_ROD, d, false, null);
            case 1 -> { for (int k : new int[]{-1, 1}) wave(p, "fx_crescent", dir.clone().rotateAroundY(k * 0.25), 12, 1.0, 1.4f, Particle.SWEEP_ATTACK, d * 0.6, true, null); }
            case 2 -> { Location c = target(p, 14).add(0, 4, 0);
                ItemDisplay moon = fx("fx_orb_moon", c, 0.1f);
                anim(70, t -> { pose(moon, Math.min(5f, t * 0.25f), new Quaternionf().rotateY(t * 0.08f));
                    spawnDust(c.clone().subtract(0, 3.5, 0), Color.fromRGB(180, 210, 255), 25, 4);
                    if (t % 15 == 0) strike(p, c.clone().subtract(0, 4, 0), 5, d * 0.5, e -> e.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 40, 0))); }, () -> removeFx(moon)); }
            default -> rain(p, target(p, 16), "fx_crescent", 12, 1.2f, Particle.END_ROD, d, null);
        }
    }

    private void waktu(Player p, int s) {
        int d = dmg(3, 2);
        switch (s) {
            case 0 -> { clock(p.getLocation(), 200); freeze(p, p.getLocation(), 9, 160, d); }
            case 1 -> { for (int i = 0; i < 12; i++) { double a = i * Math.PI / 6;
                    wave(p, "fx_needle", new Vector(Math.cos(a), 0, Math.sin(a)), 9, 0.45, 1.4f, Particle.ENCHANT, d * 3, true, null); } }
            case 2 -> { Location start = p.getLocation().clone(); clock(start, 100);
                p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 100, 2));
                anim(100, t -> spawnDust(p.getLocation().add(0, 1, 0), Color.fromRGB(255, 210, 80), 6, 0.6), () -> {
                    if (p.isOnline() && p.getWorld().equals(start.getWorld())) { p.teleport(start); sound(start, 3, 2);
                        nova(p, start, "fx_needle", 16, 5, 1.4f, Particle.END_ROD, d * 4, null); } }); }
            default -> { Location c = target(p, 14); clock(c, 140);
                pillars(p, c, "fx_crystal_gold", 12, 4, 100, 2.2f, Particle.END_ROD, d * 3, null);
                freeze(p, c, 5, 100, d); }
        }
    }

    private void sakura(Player p, int s) {
        int d = dmg(4, 7);
        switch (s) {
            case 0 -> { p.setVelocity(p.getLocation().getDirection().multiply(1.7).setY(0.25));
                Set<LivingEntity> done = new HashSet<>();
                anim(14, t -> { Location l = p.getLocation().add(0, 1, 0);
                    l.getWorld().spawnParticle(Particle.CHERRY_LEAVES, l, 25, 0.6, 0.6, 0.6, 0);
                    if (t % 3 == 0) slash(p, "fx_slash_pink", 0, (t % 2 == 0 ? 0.6f : -0.6f), 2f);
                    for (LivingEntity e : near(p, l, 2.2)) if (done.add(e)) hit(p, e, d); }, null); }
            case 1 -> { slash(p, "fx_slash_pink", 0, 0f, 2.4f); wave(p, "fx_petal", p.getEyeLocation().getDirection(), 10, 0.9, 1.6f, Particle.CHERRY_LEAVES, d * 0.7, false, null); }
            case 2 -> orbit(p, "fx_petal", 14, 3.5, 140, 1.0f, Particle.CHERRY_LEAVES, d * 0.6, null);
            default -> { Location c = target(p, 12);
                nova(p, c, "fx_petal", 24, 6, 1.8f, Particle.CHERRY_LEAVES, d * 1.5, null);
                pillars(p, c, "fx_flower3d", 6, 2.5, 60, 1.6f, Particle.CHERRY_LEAVES, d, null);
                anim(100, t -> { if (t % 20 == 0 && p.getLocation().distanceSquared(c) < 36) p.setHealth(Math.min(maxHp(p), p.getHealth() + 1)); }, null); }
        }
    }

    private void tombak(Player p, int s) {
        int d = dmg(5, 12);
        switch (s) {
            case 0 -> wave(p, "fx_spear", p.getEyeLocation().getDirection(), 18, 1.2, 2.4f, Particle.END_ROD, d, true, null);
            case 1 -> { for (int i = 0; i < 3; i++) later(i * 4, () -> { slash(p, "fx_slash_gold", 0, 1.5f, 1.8f); beam(p, 7, Particle.END_ROD, d * 0.35, null); }); }
            case 2 -> rain(p, target(p, 18), "fx_spear", 16, 1.8f, Particle.FIREWORK, d, null);
            default -> { Location c = target(p, 16);
                pillars(p, c, "fx_spear", 8, 3.5, 70, 3f, Particle.END_ROD, d, e -> e.setVelocity(new Vector(0, 1.1, 0)));
                anim(60, t -> column(c, Particle.END_ROD, 10), null); }
        }
    }

    private void thor(Player p, int s) {
        int d = dmg(6, 10);
        Consumer<LivingEntity> zap = e -> { e.getWorld().strikeLightningEffect(e.getLocation()); thunder(e.getLocation(), 1.6f); };
        Vector look = p.getEyeLocation().getDirection();
        switch (s) {
            case 0 -> { flash("fx_t_slash", front(p, 2), face(look).rotateZ(0.5f), 1.5f, 4f, 8);
                wave(p, "thor", look, 16, 1.0, 1.4f, Particle.ELECTRIC_SPARK, d, true, zap); }
            case 1 -> { for (int k = 0; k < 3; k++) { float roll = k % 2 == 0 ? 0.8f : -0.8f;
                    later(k * 4, () -> { Location l = front(p, 2.5); flash("fx_t_slash", l, face(flat(p)).rotateZ(roll), 1f, 4.5f, 7);
                        strike(p, l, 3, d * 0.4, null); }); } }
            case 2 -> { Location c = target(p, 18);
                flash("fx_t_ring", c, new Quaternionf(), 2f, 11f, 80);
                anim(80, t -> { spawnDust(c.clone().add(0, 7, 0), Color.fromRGB(70, 80, 110), 40, 4);
                    if (t % 8 == 0) { Location l = scatter(c, 5); l.getWorld().strikeLightningEffect(l); thunder(l, 2.2f); strike(p, l, 2.5, d * 0.7, null); } }, null); }
            default -> { p.setVelocity(new Vector(0, 0.6, 0));
                later(14, () -> { Location c = p.getLocation(); sound(c, 6, 3);
                    flash("fx_t_ring", c.clone().add(0, 0.2, 0), new Quaternionf(), 1f, 14f, 14);
                    thunder(c, 4f);
                    for (int i = 0; i < 6; i++) { double a = i * Math.PI / 3; thunder(c.clone().add(Math.cos(a) * 4.5, 0, Math.sin(a) * 4.5), 2f); }
                    nova(p, c, "fx_rock", 12, 7, 1.2f, Particle.ELECTRIC_SPARK, d * 1.3, e -> e.setVelocity(new Vector(0, 0.8, 0))); }); }
        }
    }

    // efek gambar beranimasi: muncul, membesar, lalu mengecil
    private void flash(String model, Location at, Quaternionf rot, float from, float to, int life) {
        Location l = at.clone(); l.setYaw(0); l.setPitch(0);
        ItemDisplay d = fx(model, l, from);
        anim(life, t -> {
            float grow = Math.min(1f, (t + 1) / 6f);
            float fade = Math.min(1f, (life - t) / 4f);
            pose(d, (from + (to - from) * grow) * fade, new Quaternionf(rot));
        }, () -> removeFx(d));
    }

    // pilar petir
    private void thunder(Location at, float size) {
        flash("fx_t_pillar", at.clone().add(0, size, 0), new Quaternionf(), size * 0.4f, size, 9);
        at.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, at, 30, 0.5, 0.5, 0.5, 0.4);
    }

    private void galaxy(Player p, int s) {
        int d = dmg(7, 8);
        switch (s) {
            case 1 -> wave(p, "fx_meteor", p.getEyeLocation().getDirection(), 16, 1.2, 1.0f, Particle.END_ROD, d, false, null);
            case 3 -> { Location c = target(p, 20);
                orbit(p, "fx_star", 5, 2, 40, 0.8f, Particle.END_ROD, d * 0.3, null);
                later(20, () -> rain(p, c, "fx_star", 18, 1.3f, Particle.END_ROD, d, null)); }
            default -> {}
        }
    }

    private void berserk(Player p, int s) {
        int d = dmg(8, 9);
        switch (s) {
            case 0 -> { demon(p); p.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 120, 0));
                nova(p, p.getLocation(), "fx_skull", 8, 5, 1.6f, Particle.SOUL_FIRE_FLAME, d, e -> e.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, 100, 0))); }
            case 1 -> { Vector f = flat(p); Location o = p.getLocation(); Set<LivingEntity> done = new HashSet<>();
                anim(24, t -> { if (t % 2 != 0) return; Location l = o.clone().add(f.clone().multiply(1 + t * 0.5));
                    spike(l, "fx_rock", 1.8f, 24);
                    l.getWorld().spawnParticle(Particle.LAVA, l, 5, 0.4, 0.2, 0.4, 0);
                    for (LivingEntity e : near(p, l, 1.8)) if (done.add(e) && hit(p, e, d)) e.setVelocity(new Vector(0, 0.8, 0)); }, null); }
            case 2 -> { orbit(p, "fx_axe", 3, 2.5, 80, 2f, Particle.CRIT, d * 0.6, null);
                anim(80, t -> { if (t % 10 == 0) slash(p, "fx_slash_red", 0, 0f, 3f); }, null); }
            default -> { p.setVelocity(p.getLocation().getDirection().multiply(0.9).setY(0.9));
                later(20, () -> { Location c = p.getLocation(); p.setFallDistance(0); sound(c, 8, 3);
                    c.getWorld().spawnParticle(Particle.EXPLOSION_EMITTER, c, 1);
                    nova(p, c, "fx_rock", 20, 6, 1.8f, Particle.LARGE_SMOKE, d * 1.8, e -> e.setVelocity(new Vector(0, 0.7, 0))); }); }
        }
    }

    private void jiwa(Player p, int s) {
        int d = dmg(9, 8);
        switch (s) {
            case 0 -> orbit(p, "fx_skull", 5, 3, 130, 1.1f, Particle.SOUL, d * 0.7, null);
            case 1 -> { slash(p, "fx_slash_soul", 0, -0.8f, 2.2f); wave(p, "fx_skull", p.getEyeLocation().getDirection(), 12, 0.7, 1.4f, Particle.SOUL_FIRE_FLAME, d, false, null); }
            case 2 -> { Set<LivingEntity> targets = new HashSet<>(near(p, p.getLocation(), 8));
                for (LivingEntity e : targets) if (hit(p, e, d)) {
                    ItemDisplay g = fx("fx_orb_soul", e.getLocation().add(0, 1, 0), 0.7f); Location from = g.getLocation();
                    anim(25, t -> { Vector v = p.getLocation().add(0, 1, 0).toVector().subtract(from.toVector()).multiply(t / 25.0);
                        move(g, from.clone().add(v).add(0, Math.sin(t * Math.PI / 25) * 2, 0), 0.7f, new Quaternionf().rotateY(t * 0.4f));
                        g.getWorld().spawnParticle(Particle.SOUL, g.getLocation(), 2, 0.1, 0.1, 0.1, 0.01); },
                        () -> { removeFx(g); p.setHealth(Math.min(maxHp(p), p.getHealth() + 2)); }); } }
            default -> { Location c = target(p, 14);
                pillars(p, c, "fx_crystal_soul", 10, 4, 100, 2.4f, Particle.SOUL, d, null);
                anim(100, t -> { column(c, Particle.SOUL_FIRE_FLAME, 6);
                    if (t % 20 == 0) strike(p, c, 4, d * 0.5, e -> e.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 40, 1))); }, null); }
        }
    }

    // ================= BUSUR =================
    @EventHandler(ignoreCancelled = true) public void onShoot(EntityShootBowEvent e) {
        if (!(e.getEntity() instanceof Player p) || idOf(e.getBow()) != 7 || !(e.getProjectile() instanceof AbstractArrow arrow)) return;
        int slot = p.isSneaking() ? 2 : 0;
        if (!ready(p, 7, slot, true)) return;
        sound(p.getLocation(), 7, slot);
        List<AbstractArrow> arrows = new ArrayList<>(List.of(arrow));
        if (slot == 2) for (int k : new int[]{-2, -1, 1, 2}) {
            AbstractArrow x = p.launchProjectile(Arrow.class, arrow.getVelocity().rotateAroundY(k * 0.14));
            x.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
            arrows.add(x);
        }
        for (AbstractArrow a : arrows) track(p, a, slot == 0);
    }

    private void track(Player p, AbstractArrow a, boolean homing) {
        ItemDisplay star = fx("fx_star", a.getLocation(), 0.9f);
        new BukkitRunnable() {
            int t;
            public void run() {
                if (++t > 100 || !a.isValid() || a.isInBlock()) {
                    if (a.isValid()) a.getWorld().spawnParticle(Particle.FIREWORK, a.getLocation(), 25, 0.2, 0.2, 0.2, 0.15);
                    removeFx(star); cancel(); return;
                }
                move(star, a.getLocation(), 0.9f, new Quaternionf().rotateXYZ(t * 0.3f, t * 0.45f, t * 0.2f));
                a.getWorld().spawnParticle(Particle.END_ROD, a.getLocation(), 3, 0.1, 0.1, 0.1, 0);
                if (!homing || t < 4) return;
                near(p, a.getLocation(), 8).stream().min(Comparator.comparingDouble(x -> x.getLocation().distanceSquared(a.getLocation()))).ifPresent(x -> {
                    Vector v = x.getLocation().add(0, 1, 0).toVector().subtract(a.getLocation().toVector());
                    if (v.lengthSquared() > 0.01) a.setVelocity(v.normalize().multiply(1.4));
                });
            }
        }.runTaskTimer(this, 0L, 1L);
    }

    // ================= PUKULAN, PASIF, KILL =================
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true) public void onMelee(EntityDamageByEntityEvent e) {
        if (skillDamage || !(e.getDamager() instanceof Player p) || e.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        ItemStack it = p.getInventory().getItemInMainHand();
        int id = idOf(it);
        if (id < 0) return;
        if (id == 8) e.setDamage(e.getDamage() * (1 + Math.max(0, 1 - p.getHealth() / maxHp(p))));
        if (id == 9) e.setDamage(e.getDamage() + Math.min(10.0, 0.5 * it.getItemMeta().getPersistentDataContainer().getOrDefault(killKey, PersistentDataType.INTEGER, 0)));
        int slot = p.isSneaking() ? 3 : 1;
        later(1, () -> cast(p, id, slot, false));
    }

    @EventHandler(priority = EventPriority.MONITOR) public void onResult(EntityDamageByEntityEvent e) {
        if (skillDamage && e.getEntity() == lastTarget) lastAllowed = !e.isCancelled();
    }

    @EventHandler public void onKill(EntityDeathEvent e) {
        Player p = e.getEntity().getKiller();
        if (p == null) return;
        ItemStack it = p.getInventory().getItemInMainHand();
        if (idOf(it) != 9) return;
        ItemMeta m = it.getItemMeta();
        int k = m.getPersistentDataContainer().getOrDefault(killKey, PersistentDataType.INTEGER, 0) + 1;
        m.getPersistentDataContainer().set(killKey, PersistentDataType.INTEGER, k);
        it.setItemMeta(m);
        spike(e.getEntity().getLocation(), "fx_skull", 1.2f, 30);
        p.sendActionBar(Component.text("Jiwa terkumpul: " + k, NamedTextColor.DARK_PURPLE));
    }

    // ================= MESIN EFEK =================
    private List<LivingEntity> near(Player p, Location l, double r) {
        List<LivingEntity> out = new ArrayList<>();
        for (Entity en : l.getWorld().getNearbyEntities(l, r, r, r)) {
            if (!(en instanceof LivingEntity le) || en == p || en instanceof ArmorStand) continue;
            if (en instanceof Player o && (o.getGameMode() == GameMode.CREATIVE || o.getGameMode() == GameMode.SPECTATOR)) continue;
            out.add(le);
        }
        return out;
    }

    private boolean hit(Player p, LivingEntity e, double amount) {
        if (!p.isOnline() || e.isDead()) return false;
        lastTarget = e; lastAllowed = false; skillDamage = true;
        try { e.damage(amount, p); } finally { skillDamage = false; }
        return lastAllowed;
    }

    private void strike(Player p, Location l, double r, double amount, Consumer<LivingEntity> extra) {
        for (LivingEntity e : near(p, l, r)) if (hit(p, e, amount) && extra != null) extra.accept(e);
    }

    private double maxHp(Player p) { return p.getAttribute(Attribute.MAX_HEALTH).getValue(); }
    private Vector flat(Player p) {
        double y = Math.toRadians(p.getLocation().getYaw());
        return new Vector(-Math.sin(y), 0, Math.cos(y));
    }
    private Location front(Player p, double dist) { return p.getLocation().add(0, 1, 0).add(flat(p).multiply(dist)); }
    private Location target(Player p, int range) {
        var b = p.getTargetBlockExact(range);
        Location l = b != null ? b.getLocation().add(0.5, 1, 0.5) : p.getEyeLocation().add(p.getEyeLocation().getDirection().multiply(10));
        l.setYaw(0); l.setPitch(0);
        return l;
    }
    private Location scatter(Location c, double r) {
        double a = Math.random() * Math.PI * 2, d = Math.sqrt(Math.random()) * r;
        return c.clone().add(Math.cos(a) * d, 0, Math.sin(a) * d);
    }
    private void spawnDust(Location l, Color c, int n, double spread) {
        l.getWorld().spawnParticle(Particle.DUST, l, n, spread / 2, 0.3, spread / 2, 0, new Particle.DustOptions(c, 1.6f));
    }
    private void column(Location c, Particle par, int h) {
        for (int y = 0; y < h; y++) c.getWorld().spawnParticle(par, c.clone().add(0, y * 0.6, 0), 2, 0.3, 0.2, 0.3, 0.01);
    }
    private void later(int ticks, Runnable r) { getServer().getScheduler().runTaskLater(this, r, ticks); }

    private void anim(int ticks, IntConsumer frame, Runnable end) {
        new BukkitRunnable() {
            int t;
            public void run() {
                if (t >= ticks) { if (end != null) end.run(); cancel(); return; }
                frame.accept(t++);
            }
        }.runTaskTimer(this, 0L, 1L);
    }

    private ItemDisplay fx(String model, Location l, float scale) {
        ItemStack it = new ItemStack(Material.PAPER);
        ItemMeta m = it.getItemMeta();
        m.setItemModel(new NamespacedKey("yoka", model));
        it.setItemMeta(m);
        ItemDisplay d = l.getWorld().spawn(l, ItemDisplay.class, x -> {
            x.setItemStack(it);
            x.setPersistent(false);
            x.setBrightness(new Display.Brightness(15, 15));
            x.setTeleportDuration(2);
            x.setInterpolationDuration(2);
        });
        pose(d, scale, new Quaternionf());
        effects.add(d);
        return d;
    }

    private void pose(ItemDisplay d, float s, Quaternionf rot) {
        d.setInterpolationDelay(0);
        d.setTransformation(new Transformation(new Vector3f(), rot, new Vector3f(s, s, s), new Quaternionf()));
    }
    private void move(ItemDisplay d, Location l, float s, Quaternionf rot) {
        Location to = l.clone(); to.setYaw(0); to.setPitch(0);
        d.teleport(to);
        pose(d, s, rot);
    }
    private void removeFx(ItemDisplay d) { d.remove(); effects.remove(d); }

    // model menghadap sumbu +Z, diputar ke arah gerak
    private Quaternionf face(Vector dir) {
        Vector v = dir.clone().normalize();
        return new Quaternionf().rotationTo(0, 0, 1, (float) v.getX(), (float) v.getY(), (float) v.getZ());
    }

    private void spike(Location l, String model, float scale, int life) {
        ItemDisplay d = fx(model, l.clone().subtract(0, 1, 0), 0.1f);
        anim(life, t -> {
            float k = Math.min(1f, t / 6f) * Math.min(1f, (life - t) / 6f);
            move(d, l.clone().add(0, -0.6 + k * 1.2, 0), Math.max(0.05f, scale * k), new Quaternionf().rotateY(t * 0.08f));
        }, () -> removeFx(d));
    }

    private void slash(Player p, String model, double side, float roll, float scale) {
        Vector f = flat(p);
        Location l = front(p, 1.8).add(new Vector(-f.getZ(), 0, f.getX()).multiply(side));
        ItemDisplay d = fx(model, l, 0.3f);
        anim(9, t -> {
            float sweep = -1.4f + t * 0.35f;
            pose(d, scale * Math.min(1f, 0.4f + t * 0.2f), face(f).rotateZ(roll).rotateY(sweep));
        }, () -> removeFx(d));
    }

    private void wave(Player p, String model, Vector direction, int range, double speed, float scale, Particle par, double amount, boolean comeBack, Consumer<LivingEntity> extra) {
        Vector dir = direction.clone().normalize();
        Location at = p.getEyeLocation().add(dir).subtract(0, 0.3, 0);
        at.setYaw(0); at.setPitch(0);
        ItemDisplay d = fx(model, at, scale);
        Set<LivingEntity> done = new HashSet<>();
        new BukkitRunnable() {
            int step; boolean back;
            public void run() {
                if (!p.isOnline() || !p.getWorld().equals(at.getWorld()) || step > range * 3) { end(); return; }
                Vector v = dir.clone().multiply(speed);
                if (back) {
                    Vector home = p.getEyeLocation().toVector().subtract(at.toVector());
                    if (home.length() < 1.5) { end(); return; }
                    v = home.normalize().multiply(speed);
                }
                at.add(v);
                step++;
                if (!back && (step * speed >= range || !at.getBlock().isPassable())) {
                    if (!comeBack) { at.getWorld().spawnParticle(Particle.EXPLOSION, at, 1); end(); return; }
                    back = true; done.clear();
                }
                move(d, at, scale, face(v).rotateZ(step * 0.45f));
                at.getWorld().spawnParticle(par, at, 4, 0.15, 0.15, 0.15, 0);
                for (LivingEntity e : near(p, at, 1.6))
                    if (done.add(e) && hit(p, e, amount) && extra != null) extra.accept(e);
            }
            void end() { removeFx(d); cancel(); }
        }.runTaskTimer(this, 0L, 1L);
    }

    private void nova(Player p, Location center, String model, int count, double radius, float scale, Particle par, double amount, Consumer<LivingEntity> extra) {
        Location c = center.clone(); c.setYaw(0); c.setPitch(0);
        ItemDisplay[] ds = new ItemDisplay[count];
        for (int i = 0; i < count; i++) ds[i] = fx(model, c, 0.2f);
        Set<LivingEntity> done = new HashSet<>();
        anim(24, t -> {
            double k = 1 - Math.pow(1 - t / 23.0, 3), r = radius * k;
            for (int i = 0; i < count; i++) {
                double a = i * Math.PI * 2 / count;
                Location l = c.clone().add(Math.cos(a) * r, 0.5 + Math.sin(k * Math.PI), Math.sin(a) * r);
                move(ds[i], l, scale * (float) Math.max(0.15, 1 - Math.pow(k, 6)), face(new Vector(Math.cos(a), 0, Math.sin(a))).rotateZ(t * 0.3f));
                if (t % 3 == 0) l.getWorld().spawnParticle(par, l, 2, 0.1, 0.1, 0.1, 0);
            }
            for (LivingEntity e : near(p, c, r + 0.5))
                if (done.add(e) && hit(p, e, amount) && extra != null) extra.accept(e);
        }, () -> { for (ItemDisplay d : ds) removeFx(d); });
    }

    private void orbit(Player p, String model, int count, double radius, int ticks, float scale, Particle par, double amount, Consumer<LivingEntity> extra) {
        ItemDisplay[] ds = new ItemDisplay[count];
        for (int i = 0; i < count; i++) ds[i] = fx(model, p.getLocation(), 0.1f);
        anim(ticks, t -> {
            if (!p.isOnline()) return;
            double grow = Math.min(1, t / 10.0) * Math.min(1, (ticks - t) / 10.0);
            for (int i = 0; i < count; i++) {
                if (!ds[i].getWorld().equals(p.getWorld())) continue;
                double a = t * 0.18 + i * Math.PI * 2 / count;
                Location l = p.getLocation().add(Math.cos(a) * radius * grow, 1.1 + Math.sin(t * 0.15 + i) * 0.6, Math.sin(a) * radius * grow);
                move(ds[i], l, (float) Math.max(0.05, scale * grow), face(new Vector(-Math.sin(a), 0, Math.cos(a))).rotateZ(t * 0.2f));
                if (t % 2 == 0) l.getWorld().spawnParticle(par, l, 1, 0.05, 0.05, 0.05, 0);
            }
            if (t % 12 == 0) strike(p, p.getLocation(), radius + 0.8, amount, extra);
        }, () -> { for (ItemDisplay d : ds) removeFx(d); });
    }

    private void rain(Player p, Location c, String model, int count, float scale, Particle par, double amount, Consumer<LivingEntity> extra) {
        for (int i = 0; i < count; i++) {
            later(i * 3, () -> {
                Location end = scatter(c, 4.5), start = end.clone().add(-3, 10, -3);
                Vector path = end.toVector().subtract(start.toVector());
                ItemDisplay d = fx(model, start, scale);
                anim(14, t -> {
                    Location l = start.clone().add(path.clone().multiply((t + 1) / 14.0));
                    move(d, l, scale, face(path).rotateZ(t * 0.5f));
                    l.getWorld().spawnParticle(par, l, 3, 0.1, 0.1, 0.1, 0.01);
                }, () -> {
                    removeFx(d);
                    end.getWorld().spawnParticle(Particle.EXPLOSION, end, 1);
                    strike(p, end, 2.2, amount, extra);
                });
            });
        }
    }

    private void pillars(Player p, Location c, String model, int count, double radius, int life, float scale, Particle par, double amount, Consumer<LivingEntity> extra) {
        for (int i = 0; i < count; i++) {
            double a = i * Math.PI * 2 / count;
            Location l = c.clone().add(Math.cos(a) * radius, 0.3, Math.sin(a) * radius);
            later(i * 2, () -> {
                spike(l, model, scale, life);
                l.getWorld().spawnParticle(par, l, 20, 0.3, 0.8, 0.3, 0.02);
            });
        }
        later(count * 2, () -> strike(p, c, radius + 1, amount, extra));
    }

    private void beam(Player p, int range, Particle par, double amount, Consumer<LivingEntity> extra) {
        Vector dir = p.getEyeLocation().getDirection();
        Set<LivingEntity> done = new HashSet<>();
        for (double i = 1; i <= range; i++) {
            Location l = p.getEyeLocation().add(dir.clone().multiply(i));
            l.getWorld().spawnParticle(par, l, 20, 0.1 * i / 2, 0.1 * i / 2, 0.1 * i / 2, 0.02);
            for (LivingEntity e : near(p, l, 1.5))
                if (done.add(e) && hit(p, e, amount) && extra != null) extra.accept(e);
        }
    }

    // ---------- efek khusus ----------
    private Location serpent(Location base, Vector dir, double t) {
        Vector f = dir.clone().normalize();
        Vector side = f.clone().crossProduct(new Vector(0, 1, 0));
        if (side.lengthSquared() < 0.001) side = new Vector(1, 0, 0);
        side.normalize();
        return base.clone().add(f.multiply(t)).add(side.multiply(Math.sin(t * 0.8) * 0.8)).add(0, Math.cos(t * 0.6) * 0.5, 0);
    }

    private void dragon(Player p) {
        Location base = p.getEyeLocation().add(0, -0.4, 0);
        Vector dir = base.getDirection();
        base.setYaw(0); base.setPitch(0);
        ItemDisplay[] ds = new ItemDisplay[14];
        ds[0] = fx("fx_dragon_head", serpent(base, dir, 1), 1.9f);
        for (int i = 1; i <= 11; i++) ds[i] = fx("fx_dragon_body", base, 1.5f - i * 0.085f);
        ds[12] = fx("fx_wing_l", base, 2.4f);
        ds[13] = fx("fx_wing_r", base, 2.4f);
        anim(56, t -> {
            double head = 1 + t * 0.3;
            for (int i = 0; i <= 11; i++) {
                double at = Math.max(0, head - i * 0.55);
                Location l = serpent(base, dir, at);
                Vector d = serpent(base, dir, at + 0.3).toVector().subtract(l.toVector());
                move(ds[i], l, i == 0 ? 1.9f : 1.5f - i * 0.085f, face(d));
            }
            float flap = (float) Math.sin(t * 0.4) * 0.7f;
            Location w = serpent(base, dir, Math.max(0, head - 1.3));
            move(ds[12], w, 2.4f, face(dir).rotateZ(flap));
            move(ds[13], w, 2.4f, face(dir).rotateZ(-flap));
            ds[0].getWorld().spawnParticle(Particle.FLAME, serpent(base, dir, head + 1.3), 14, 0.25, 0.25, 0.25, 0.06);
        }, () -> { for (ItemDisplay d : ds) removeFx(d); });
    }

    private void vortex(Player p, Location c, int ticks, double amount) {
        c.setYaw(0); c.setPitch(0);
        ItemDisplay core = fx("fx_orb_void", c, 0.1f), r1 = fx("fx_ring_void", c, 0.1f), r2 = fx("fx_ring_void", c, 0.1f);
        anim(ticks, t -> {
            float k = Math.min(1f, t / 15f) * Math.min(1f, (ticks - t) / 10f);
            pose(core, 2.2f * k, new Quaternionf().rotateXYZ(t * 0.2f, t * 0.3f, 0));
            pose(r1, 5f * k, new Quaternionf().rotateZ(0.35f).rotateY(t * 0.25f));
            pose(r2, 3.5f * k, new Quaternionf().rotateX(1.1f).rotateY(-t * 0.35f));
            c.getWorld().spawnParticle(Particle.REVERSE_PORTAL, c, 20, 0.3, 0.3, 0.3, 0.3);
            c.getWorld().spawnParticle(Particle.PORTAL, c, 25, 0.5, 0.5, 0.5, 1);
            for (LivingEntity e : near(p, c, 7)) {
                if (t % 20 == 0 && !hit(p, e, amount)) continue;
                if (t % 5 != 0) continue;
                Vector v = c.toVector().subtract(e.getLocation().toVector());
                if (v.lengthSquared() > 1) e.setVelocity(v.normalize().multiply(0.45));
            }
        }, () -> { removeFx(core); removeFx(r1); removeFx(r2); c.getWorld().spawnParticle(Particle.EXPLOSION_EMITTER, c, 1); });
    }

    private void clock(Location at, int ticks) {
        Location c = at.clone().add(0, 0.15, 0); c.setYaw(0); c.setPitch(0);
        ItemDisplay face = fx("fx_clockface", c, 0.1f), big = fx("fx_needle", c.clone().add(0, 0.2, 0), 0.1f),
                small = fx("fx_needle", c.clone().add(0, 0.3, 0), 0.1f);
        ItemDisplay[] gears = new ItemDisplay[4];
        for (int i = 0; i < 4; i++) gears[i] = fx("fx_gear", c, 0.1f);
        anim(ticks, t -> {
            float k = Math.min(1f, t / 20f) * Math.min(1f, (ticks - t) / 20f);
            pose(face, 7f * k, new Quaternionf().rotateY(t * 0.01f));
            pose(big, 3.6f * k, new Quaternionf().rotateY(-t * 0.16f));
            pose(small, 2.4f * k, new Quaternionf().rotateY(-t * 0.03f));
            for (int i = 0; i < 4; i++) {
                double a = t * 0.04 + i * Math.PI / 2;
                move(gears[i], c.clone().add(Math.cos(a) * 4, 1.5 + Math.sin(t * 0.08 + i), Math.sin(a) * 4), 1.5f * k + 0.05f,
                        new Quaternionf().rotateY((float) -a).rotateZ(t * 0.12f));
            }
            if (t % 20 == 0) c.getWorld().playSound(c, "yoka:tick", SoundCategory.PLAYERS, 1f, 1f);
            if (t % 3 == 0) spawnDust(c.clone().add(0, 1, 0), Color.fromRGB(255, 215, 90), 10, 8);
        }, () -> { removeFx(face); removeFx(big); removeFx(small); for (ItemDisplay g : gears) removeFx(g); });
    }

    private void freeze(Player p, Location c, double radius, int ticks, double amount) {
        List<Mob> mine = new ArrayList<>();
        for (LivingEntity e : near(p, c, radius)) {
            if (!hit(p, e, amount)) continue;
            e.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, 9));
            e.setVelocity(new Vector());
            e.getWorld().spawnParticle(Particle.END_ROD, e.getLocation().add(0, 1, 0), 20, 0.4, 0.8, 0.4, 0);
            if (e instanceof Mob m && m.hasAI()) { m.setAI(false); frozen.add(m); mine.add(m); }
        }
        later(ticks, () -> { for (Mob m : mine) { m.setAI(true); frozen.remove(m); } });
    }

    private void demon(Player p) {
        ItemDisplay d = fx("fx_demon", p.getLocation().add(0, 2.5, 0), 0.5f);
        anim(60, t -> {
            if (!p.isOnline()) return;
            Vector f = flat(p);
            move(d, p.getLocation().add(f.clone().multiply(-0.9)).add(0, 2.4 + Math.sin(t * 0.15) * 0.2, 0),
                    1.8f * Math.min(1f, t / 10f) + 0.1f, face(f));
            p.getWorld().spawnParticle(Particle.SOUL_FIRE_FLAME, p.getLocation(), 6, 0.5, 0.3, 0.5, 0.01);
        }, () -> removeFx(d));
    }

    private void bolt(Location l) {
        ItemDisplay d = fx("fx_bolt", l.clone().add(0, 2.5, 0), 4f);
        anim(8, t -> pose(d, 4f - t * 0.35f, face(new Vector(0.001, -1, 0)).rotateZ(t * 0.8f)), () -> removeFx(d));
    }
}
