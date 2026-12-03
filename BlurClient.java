package com.blur;

import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.SwordItem;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import org.joml.Matrix4f;

public class BlurClient implements ClientModInitializer {
    // ---- ayarlar (istersen degistir) ----
    static final double AIM_RANGE = 6.0;      // aim assist menzili
    static final float AIM_FOV = 75f;         // merkezden her yana derece; arkadaki kilitlenmez
    static final double TRIGGER_RANGE = 3.0;  // trigger max mesafe
    static final double PREHIT_RANGE = 3.5;

    static boolean openReq, closeReq;
    static final boolean[] was = new boolean[4];
    static long lastNs = 0;

    // prehit durum makinesi: 0 bosta, 1 kilic aldi/vuracak, 2 hasar bekliyor, 3 geri donecek
    static int state = 0, wait = 0, origSlot = -1, cooldown = 0;
    static PlayerEntity victim;

    @Override
    public void onInitializeClient() {
        Config.load();
        ClientCommandRegistrationCallback.EVENT.register((d, r) -> {
            d.register(ClientCommandManager.literal("blur").executes(c -> { openReq = true; return 1; }));
            d.register(ClientCommandManager.literal("motion").executes(c -> { closeReq = true; return 1; }));
        });
        ClientTickEvents.END_CLIENT_TICK.register(BlurClient::tick);
        WorldRenderEvents.START.register(ctx -> aim());
        WorldRenderEvents.LAST.register(BlurClient::esp);
    }

    static boolean valid(PlayerEntity me, PlayerEntity t) {
        return t != me && t.isAlive() && !t.isSpectator();
    }

    static void tick(MinecraftClient mc) {
        if (openReq) { openReq = false; mc.setScreen(new CheatScreen()); }
        if (closeReq) { closeReq = false; if (mc.currentScreen instanceof CheatScreen) mc.setScreen(null); }
        if (mc.player == null || mc.world == null) { state = 0; return; }

        if (mc.currentScreen == null) {
            long w = mc.getWindow().getHandle();
            for (int i = 0; i < Config.MODULES.length; i++) {
                Config.Module m = Config.MODULES[i];
                if (m.key >= 0) {
                    boolean down = InputUtil.isKeyPressed(w, m.key);
                    if (down && !was[i]) { m.enabled = !m.enabled; Config.save(); }
                    was[i] = down;
                } else was[i] = false;
            }
        }
        preHit(mc);
        trigger(mc);
    }

    static void trigger(MinecraftClient mc) {
        if (!Config.TRIGGER.enabled || state != 0 || mc.currentScreen != null) return;
        ClientPlayerEntity p = mc.player;
        if (Config.PREHIT.enabled && p.isFallFlying() && p.getMainHandStack().isOf(Items.FIREWORK_ROCKET)) return;
        if (!(mc.crosshairTarget instanceof EntityHitResult h)) return;
        if (!(h.getEntity() instanceof PlayerEntity t) || !valid(p, t)) return;
        if (h.getPos().distanceTo(p.getEyePos()) > TRIGGER_RANGE) return;
        if (p.getAttackCooldownProgress(0.5f) < 0.95f) return;
        mc.interactionManager.attackEntity(p, t);
        p.swingHand(Hand.MAIN_HAND);
    }

    static int delay() { return (int) Math.round((100 - Config.swapSpeed) / 100.0 * 5); }

    static int findSword(ClientPlayerEntity p) {
        int best = -1;
        float dmg = -1;
        for (int i = 0; i < 9; i++) {
            ItemStack s = p.getInventory().getStack(i);
            if (s.getItem() instanceof SwordItem sw && sw.getAttackDamage() > dmg) { dmg = sw.getAttackDamage(); best = i; }
        }
        return best;
    }

    static void preHit(MinecraftClient mc) {
        ClientPlayerEntity p = mc.player;
        if (cooldown > 0) cooldown--;

        if (state == 0) {
            if (!Config.PREHIT.enabled || cooldown > 0 || mc.currentScreen != null) return;
            if (!p.isFallFlying() || !p.getMainHandStack().isOf(Items.FIREWORK_ROCKET)) return;
            if (!(mc.crosshairTarget instanceof EntityHitResult h)) return;
            if (!(h.getEntity() instanceof PlayerEntity t) || !valid(p, t)) return;
            if (h.getPos().distanceTo(p.getEyePos()) > PREHIT_RANGE) return;
            int sw = findSword(p);
            if (sw < 0) return;
            origSlot = p.getInventory().selectedSlot;
            p.getInventory().selectedSlot = sw;
            victim = t;
            wait = delay();
            state = 1;
        }
        if (state == 1) {
            if (wait > 0) { wait--; return; }
            if (victim != null && victim.isAlive()) {
                mc.interactionManager.attackEntity(p, victim);
                p.swingHand(Hand.MAIN_HAND);
            }
            state = 2;
            wait = 12; // hasar onayi icin max bekleme (tick)
            return;
        }
        if (state == 2) {
            if (victim == null || !victim.isAlive() || victim.hurtTime > 0 || --wait <= 0) {
                state = 3;
                wait = delay();
            } else return;
        }
        if (state == 3) {
            if (wait > 0) { wait--; return; }
            if (origSlot >= 0) p.getInventory().selectedSlot = origSlot;
            state = 0;
            victim = null;
            cooldown = 5;
        }
    }

    static void aim() {
        long now = System.nanoTime();
        float dt = Math.min((now - lastNs) / 1e9f, 0.1f);
        lastNs = now;
        MinecraftClient mc = MinecraftClient.getInstance();
        ClientPlayerEntity p = mc.player;
        if (!Config.AIM.enabled || p == null || mc.world == null || mc.currentScreen != null) return;

        float bestDiff = 0;
        boolean found = false;
        for (PlayerEntity t : mc.world.getPlayers()) {
            if (!valid(p, t)) continue;
            double dx = t.getX() - p.getX(), dz = t.getZ() - p.getZ();
            if (Math.sqrt(dx * dx + dz * dz + Math.pow(t.getY() - p.getY(), 2)) > AIM_RANGE) continue;
            float want = (float) (MathHelper.atan2(dz, dx) * 57.29577951308232) - 90f;
            float diff = MathHelper.wrapDegrees(want - p.getYaw());
            if (Math.abs(diff) > AIM_FOV) continue; // arkamizdaysa kilitlenme
            if (!found || Math.abs(diff) < Math.abs(bestDiff)) { bestDiff = diff; found = true; }
        }
        if (!found || Math.abs(bestDiff) < 0.25f) return;
        float k = 2f + Config.aimSpeed * 0.18f; // 1..100 -> ~2..20
        float y = p.getYaw() + bestDiff * (1f - (float) Math.exp(-k * dt));
        p.setYaw(y);
        p.prevYaw = y;
    }

    static void esp(WorldRenderContext ctx) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (!Config.ESP.enabled || mc.world == null || mc.player == null) return;
        net.minecraft.util.math.Vec3d cam = ctx.camera().getPos();
        float td = ctx.tickDelta();
        Matrix4f m = ctx.matrixStack().peek().getPositionMatrix();

        RenderSystem.disableDepthTest();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorProgram);
        RenderSystem.lineWidth(2f);
        Tessellator ts = Tessellator.getInstance();
        BufferBuilder b = ts.getBuffer();
        b.begin(VertexFormat.DrawMode.DEBUG_LINES, VertexFormats.POSITION_COLOR);
        for (PlayerEntity pl : mc.world.getPlayers()) {
            if (!valid(mc.player, pl)) continue;
            double dx = MathHelper.lerp(td, pl.lastRenderX, pl.getX()) - pl.getX() - cam.x;
            double dy = MathHelper.lerp(td, pl.lastRenderY, pl.getY()) - pl.getY() - cam.y;
            double dz = MathHelper.lerp(td, pl.lastRenderZ, pl.getZ()) - pl.getZ() - cam.z;
            Box bx = pl.getBoundingBox().offset(dx, dy, dz);
            box(b, m, bx);
        }
        ts.draw();
        RenderSystem.lineWidth(1f);
        RenderSystem.disableBlend();
        RenderSystem.enableDepthTest();
    }

    static void box(BufferBuilder b, Matrix4f m, Box x) {
        float a = (float) x.minX, b1 = (float) x.minY, c = (float) x.minZ;
        float d = (float) x.maxX, e = (float) x.maxY, f = (float) x.maxZ;
        // alt
        l(b, m, a, b1, c, d, b1, c); l(b, m, d, b1, c, d, b1, f); l(b, m, d, b1, f, a, b1, f); l(b, m, a, b1, f, a, b1, c);
        // ust
        l(b, m, a, e, c, d, e, c); l(b, m, d, e, c, d, e, f); l(b, m, d, e, f, a, e, f); l(b, m, a, e, f, a, e, c);
        // dikey
        l(b, m, a, b1, c, a, e, c); l(b, m, d, b1, c, d, e, c); l(b, m, d, b1, f, d, e, f); l(b, m, a, b1, f, a, e, f);
    }

    static void l(BufferBuilder b, Matrix4f m, float x1, float y1, float z1, float x2, float y2, float z2) {
        b.vertex(m, x1, y1, z1).color(1f, 0.2f, 0.2f, 1f).next();
        b.vertex(m, x2, y2, z2).color(1f, 0.2f, 0.2f, 1f).next();
    }
}
