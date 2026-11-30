package dev.hugoservice;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleType;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix3x2fStack;

/** Zoom, crit effects, killstreak, walk trail, smooth hotbar, particle filter, HUD toggles, clear view. */
public final class MoreExtras {
    public static final String[] CRITS = {"Off", "Sparks", "Stars", "Hearts", "Dust", "Magic"};
    /** Crit sounds map onto KillEffects.killSound (index + 1, so "Ding" is kill sound 2). */
    public static final String[] CRIT_SOUNDS = {"Off", "Ding", "Pling", "Orb", "Level up", "Chime", "Thunder", "Custom .ogg"};
    public static final String[] TRAILS = {"Off", "Dust", "Soul", "End rod", "Hearts", "Flame", "Notes", "Sparkle"};
    /** id, label: particles you can hide. */
    public static final String[][] PARTICLES = {{"explosion", "Explosions"}, {"totem", "Totem pops"}, {"crit", "Vanilla crits"}, {"damage", "Damage hearts"}, {"smoke", "Smoke"}, {"rain", "Rain splashes"}};
    /** id, label: HUD parts you can hide. */
    public static final String[][] HUD = {{"scoreboard", "Scoreboard"}, {"bossbar", "Boss bars"}, {"effects", "Effect icons"}, {"itemname", "Held item name"}, {"titles", "Titles"}};
    private static final String[] STREAK = {"", "", "Double Kill", "Triple Kill", "Quad Kill", "Killing Spree", "Rampage", "Unstoppable", "Godlike"};

    private static int lastTarget = Integer.MIN_VALUE;
    private static long lastAttack;
    private static int streak;
    private static long streakAt;
    private static float zoom = 1.0f;
    private static float hotbarX = Float.NaN;
    private static long hotbarAt;
    private static Vec3d lastTrail;

    private MoreExtras() {
    }

    static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(MoreExtras::tick);
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, Identifier.of("hugoservice", "killstreak"), MoreExtras::streakHud);
        hide(VanillaHudElements.SCOREBOARD, "scoreboard");
        hide(VanillaHudElements.BOSS_BAR, "bossbar");
        hide(VanillaHudElements.STATUS_EFFECTS, "effects");
        hide(VanillaHudElements.HELD_ITEM_TOOLTIP, "itemname");
        hide(VanillaHudElements.TITLE_AND_SUBTITLE, "titles");
        HudElementRegistry.replaceElement(VanillaHudElements.MISC_OVERLAYS, old -> (ctx, tick) -> {
            if (!Config.INSTANCE.clearView) {
                old.render(ctx, tick);
            }
        });
    }

    private static void hide(Identifier element, String id) {
        HudElementRegistry.replaceElement(element, old -> (ctx, tick) -> {
            if (!Config.INSTANCE.hideHud.contains(id)) {
                old.render(ctx, tick);
            }
        });
    }

    // ---- zoom: GameRendererZoomMixin divides the FOV by this ----

    public static float fovScale(float tickDelta) {
        boolean held = HugoService.ZOOM != null && HugoService.ZOOM.isPressed() && MinecraftClient.getInstance().currentScreen == null;
        float target = held ? Math.max(1.5f, Config.INSTANCE.zoomLevel) : 1.0f;
        zoom = Config.INSTANCE.zoomSmooth ? zoom + (target - zoom) * 0.25f : target;
        if (Math.abs(zoom - target) < 0.01f) {
            zoom = target;
        }
        return zoom;
    }

    // ---- attacks, crits, kills (ClientPlayerInteractionManagerMixin / ClientPlayNetworkHandlerMixin) ----

    public static void attacked(Entity target) {
        lastTarget = target.getId();
        lastAttack = System.currentTimeMillis();
    }

    private static boolean mine(Entity e, long withinMs) {
        return e.getId() == lastTarget && System.currentTimeMillis() - lastAttack < withinMs;
    }

    /** The server's crit animation; only yours count (the entity you hit just now). */
    public static void crit(Entity e) {
        Config cfg = Config.INSTANCE;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null || (cfg.critEffect <= 0 && cfg.critSound <= 0) || !mine(e, 1000L)) {
            return;
        }
        ClientWorld w = mc.world;
        Vec3d p = Mc.pos(e).add(0.0, e.getHeight() * 0.6, 0.0);
        spawning = true;
        try {
        for (int i = 0; i < 14; ++i) {
            double vx = (w.random.nextDouble() - 0.5) * 0.7, vy = w.random.nextDouble() * 0.5, vz = (w.random.nextDouble() - 0.5) * 0.7;
            ParticleEffect fx = switch (cfg.critEffect) {
                case 1 -> ParticleTypes.ELECTRIC_SPARK;
                case 2 -> ParticleTypes.FIREWORK;
                case 3 -> ParticleTypes.HEART;
                case 4 -> new DustParticleEffect(cfg.critColor & 0xFFFFFF, 1.3f);
                case 5 -> ParticleTypes.ENCHANTED_HIT;
                default -> null;
            };
            if (fx != null) {
                w.addParticleClient(fx, p.x, p.y, p.z, vx, vy, vz);
            }
        }
        } finally {
            spawning = false;
        }
        if (cfg.critSound > 0) {
            KillEffects.killSound(mc, cfg.critSound + 1);
        }
    }

    /** A player died; it counts for your streak if you hit them in the last 5 seconds. */
    public static void died(LivingEntity e) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (!Config.INSTANCE.killstreak || !(e instanceof PlayerEntity) || e == mc.player || !mine(e, 5000L)) {
            return;
        }
        ++streak;
        streakAt = System.currentTimeMillis();
        if (streak >= 2 && Config.INSTANCE.killstreakSound && mc.world != null && mc.player != null) {
            Vec3d at = Mc.pos(mc.player);
            mc.world.playSoundClient(at.x, at.y, at.z, SoundEvents.ENTITY_PLAYER_LEVELUP, SoundCategory.PLAYERS, 0.7f, Math.min(2.0f, 0.8f + streak * 0.15f), false);
        }
    }

    /** "Try it" in the menu. */
    public static void demoStreak() {
        streak = 3;
        streakAt = System.currentTimeMillis();
    }

    private static void streakHud(DrawContext ctx, RenderTickCounter tick) {
        long t = System.currentTimeMillis() - streakAt;
        if (!Config.INSTANCE.killstreak || streak < 2 || t > 2200L) {
            return;
        }
        String label = STREAK[Math.min(streak, STREAK.length - 1)] + (streak >= 5 ? "  " + streak : "");
        float s = t < 150L ? 0.6f + t / 150.0f * 0.6f : (t < 280L ? 1.2f - (t - 150L) / 130.0f * 0.2f : 1.0f);
        int alpha = t > 1700L ? (int)(255 * (1.0f - (t - 1700L) / 500.0f)) : 255;
        if (alpha <= 8) {
            return;
        }
        int color = streak >= 5 ? 0xFF4F4F : (streak >= 3 ? 0xFFB347 : 0xFFE066);
        Matrix3x2fStack m = ctx.getMatrices();
        m.pushMatrix();
        m.translate(ctx.getScaledWindowWidth() / 2.0f, ctx.getScaledWindowHeight() * 0.22f);
        m.scale(2.0f * s, 2.0f * s);
        ctx.drawCenteredTextWithShadow(MinecraftClient.getInstance().textRenderer, label, 0, -4, alpha << 24 | color);
        m.popMatrix();
    }

    // ---- smooth hotbar: InGameHudMixin moves the selection frame through this ----

    public static int hotbarX(int target) {
        if (!Config.INSTANCE.smoothHotbar) {
            hotbarX = Float.NaN;
            return target;
        }
        long now = System.nanoTime();
        float dt = Float.isNaN(hotbarX) ? 1.0f : Math.min(1.0f, (now - hotbarAt) / 1.0e9f * 18.0f);
        hotbarAt = now;
        hotbarX = Float.isNaN(hotbarX) || Math.abs(target - hotbarX) > 400 ? target : hotbarX + (target - hotbarX) * dt;
        return Math.round(hotbarX);
    }

    // ---- particle filter: ParticleManagerMixin asks this ----

    public static boolean hidden(ParticleType<?> type) {
        java.util.Set<String> off = Config.INSTANCE.hideParticles;
        if (off.isEmpty()) {
            return false;
        }
        if (type == ParticleTypes.EXPLOSION || type == ParticleTypes.EXPLOSION_EMITTER) {
            return off.contains("explosion");
        }
        if (type == ParticleTypes.TOTEM_OF_UNDYING) {
            return off.contains("totem");
        }
        if (type == ParticleTypes.CRIT || type == ParticleTypes.ENCHANTED_HIT) {
            return off.contains("crit") && !spawning;
        }
        if (type == ParticleTypes.DAMAGE_INDICATOR) {
            return off.contains("damage");
        }
        if (type == ParticleTypes.SMOKE || type == ParticleTypes.LARGE_SMOKE) {
            return off.contains("smoke");
        }
        if (type == ParticleTypes.RAIN || type == ParticleTypes.SPLASH) {
            return off.contains("rain");
        }
        return false;
    }

    /** Our own crit particles are never filtered out. */
    private static boolean spawning;

    // ---- walk trail ----

    private static void tick(MinecraftClient mc) {
        ClientPlayerEntity p = mc.player;
        if (p == null || mc.world == null) {
            streak = 0;
            lastTrail = null;
            return;
        }
        if (p.isDead() || p.getHealth() <= 0.0f) {
            streak = 0;
        }
        int trail = Config.INSTANCE.trail;
        Vec3d at = Mc.pos(p);
        if (trail <= 0 || p.isSpectator()) {
            lastTrail = at;
            return;
        }
        if (lastTrail != null && at.squaredDistanceTo(lastTrail) > 0.0025 && (p.age & 1) == 0) {
            ClientWorld w = mc.world;
            double x = at.x + (w.random.nextDouble() - 0.5) * 0.3, y = at.y + 0.12, z = at.z + (w.random.nextDouble() - 0.5) * 0.3;
            ParticleEffect fx = switch (trail) {
                case 1 -> new DustParticleEffect(Config.INSTANCE.trailColor & 0xFFFFFF, 1.1f);
                case 2 -> ParticleTypes.SOUL;
                case 3 -> ParticleTypes.END_ROD;
                case 4 -> ParticleTypes.HEART;
                case 5 -> ParticleTypes.FLAME;
                case 6 -> ParticleTypes.NOTE;
                default -> ParticleTypes.FIREWORK;
            };
            double vx = trail == 6 ? w.random.nextDouble() : 0.0; // a note's x velocity picks its colour
            w.addParticleClient(fx, x, y, z, vx, trail == 2 || trail == 3 || trail == 7 ? 0.02 : 0.0, 0.0);
        }
        lastTrail = at;
    }
}
