package com.necksnap.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.math.Axis;
import com.necksnap.NeckSnapMod;
import com.necksnap.Net;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

import java.util.HashMap;
import java.util.Map;

@Mod.EventBusSubscriber(modid = NeckSnapMod.ID, value = Dist.CLIENT)
public class ClientHandler {
    static final KeyMapping KEY = new KeyMapping("key.necksnap.takedown", InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_V, "key.categories.necksnap");
    static final KeyMapping SWITCH = new KeyMapping("key.necksnap.switch", InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_B, "key.categories.necksnap");
    private static int variant;
    private static Float facingAfter;
    private static final Map<Integer, Active> ACTIVE = new HashMap<>();
    private static CameraType previousCamera;
    private static boolean shiftWasDown;

    static class Active {
        final boolean victim; final float yaw; final int move; int age;
        float aim, size = 1; // fit the pose to short and tall mobs
        Active(boolean victim, float yaw, int move) { this.victim = victim; this.yaw = yaw; this.move = move; }
        float time(float partial) { return age + partial; } // ticks since this move began
        float facing() { return !victim && NeckSnapMod.fromFront(move) ? yaw + 180 : yaw; }
        boolean running() { return move == NeckSnapMod.CHOKE || age < NeckSnapMod.length(move); }
    }

    static Active get(Entity e) { return ACTIVE.get(e.getId()); }

    public static void receive(Net.State m) {
        if (m.move() != NeckSnapMod.RELEASE) {
            ACTIVE.put(m.attacker(), new Active(false, m.yaw(), m.move()));
            ACTIVE.put(m.victim(), new Active(true, m.yaw(), m.move()));
            var level = Minecraft.getInstance().level;
            Entity victim = level == null ? null : level.getEntity(m.victim());
            if (victim != null) {
                float height = victim.getBbHeight();
                ACTIVE.get(m.attacker()).aim = Mth.clamp((1.56F - height * 0.8F) * 0.9F, -0.65F, 1.0F);
                ACTIVE.get(m.victim()).size = Math.min(1F, height / 1.95F);
            }
        } else {
            ACTIVE.remove(m.attacker());
            ACTIVE.remove(m.victim());
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent e) {
        Minecraft mc = Minecraft.getInstance();
        if (e.phase != TickEvent.Phase.END) return;
        if (mc.level == null || mc.player == null) { ACTIVE.clear(); restoreCamera(mc); return; }
        if (mc.isPaused()) return;

        Active held = get(mc.player);
        boolean holding = held != null && !held.victim && held.move == NeckSnapMod.CHOKE;
        while (KEY.consumeClick()) {
            if (holding) Net.CHANNEL.sendToServer(new Net.Request(-1, variant));
            else if (held == null && mc.hitResult instanceof EntityHitResult hit)
                Net.CHANNEL.sendToServer(new Net.Request(hit.getEntity().getId(), variant));
        }
        while (SWITCH.consumeClick()) {
            variant = (variant + 1) % NeckSnapMod.KNIFE_VARIANTS;
            mc.player.displayClientMessage(Component.translatable("necksnap.knife." + variant), true);
        }
        boolean shift = mc.options.keyShift.isDown();
        if (holding && shift && !shiftWasDown) Net.CHANNEL.sendToServer(new Net.Request(-2, variant));
        shiftWasDown = shift;

        ACTIVE.entrySet().removeIf(en -> {
            Active s = en.getValue();
            s.age++;
            Entity found = mc.level.getEntity(en.getKey());
            if (found instanceof LivingEntity l && s.running()) {
                float f = s.facing();
                if (l != mc.player) { l.setYRot(f); l.yRotO = f; } // own yRot steers the camera
                l.yBodyRot = l.yBodyRotO = l.yHeadRot = l.yHeadRotO = f;
            }
            if (s.move == NeckSnapMod.CHOKE) return found == null;
            return s.age > NeckSnapMod.length(s.move) + (s.victim ? 20 : 0);
        });

        Active mine = get(mc.player);
        if (mine != null && mine.running()) {
            if (previousCamera == null) previousCamera = mc.options.getCameraType();
            facingAfter = mine.facing();
            mc.options.setCameraType(mine.move >= NeckSnapMod.KNIFE ? CameraType.THIRD_PERSON_BACK : CameraType.THIRD_PERSON_FRONT);
            var motion = mc.player.getDeltaMovement();
            mc.player.setDeltaMovement(0, Math.min(motion.y, 0), 0);
        } else restoreCamera(mc);
    }

    /** Pin the camera every frame (not every tick) so mouse movement and interpolation cannot make it bounce. */
    @SubscribeEvent
    public static void lockCamera(TickEvent.RenderTickEvent e) {
        Minecraft mc = Minecraft.getInstance();
        if (e.phase != TickEvent.Phase.START || mc.player == null) return;
        Active s = get(mc.player);
        if (s == null || !s.running()) return;
        boolean knife = s.move >= NeckSnapMod.KNIFE;
        float yaw = s.facing() - (knife ? 65 : 0), pitch = knife ? 18 : 8; // knife: side view
        mc.player.setYRot(yaw); mc.player.yRotO = yaw;
        mc.player.setXRot(pitch); mc.player.xRotO = pitch;
    }

    private static void restoreCamera(Minecraft mc) {
        if (previousCamera != null) {
            mc.options.setCameraType(previousCamera);
            if (mc.player != null && facingAfter != null) {
                mc.player.setYRot(facingAfter); mc.player.yRotO = facingAfter;
                mc.player.setXRot(0); mc.player.xRotO = 0;
            }
        }
        previousCamera = null;
    }

    private static boolean locked() {
        Minecraft mc = Minecraft.getInstance();
        Active s = mc.player == null ? null : get(mc.player);
        return s != null && s.running();
    }

    @SubscribeEvent
    public static void freeze(MovementInputUpdateEvent e) {
        if (!locked()) return;
        var in = e.getInput();
        in.forwardImpulse = in.leftImpulse = 0;
        in.up = in.down = in.left = in.right = in.jumping = in.shiftKeyDown = false;
    }

    @SubscribeEvent
    public static void noClicks(InputEvent.InteractionKeyMappingTriggered e) {
        if (locked()) { e.setSwingHand(false); e.setCanceled(true); }
    }

    @SubscribeEvent
    public static void before(RenderLivingEvent.Pre<?, ?> e) {
        Active s = get(e.getEntity());
        if (s == null) return;
        float[] v = Anim.sample(s.victim, s.move, s.time(e.getPartialTick()));
        var pose = e.getPoseStack();
        pose.pushPose();
        if (s.victim) {
            pose.translate(0, -v[8] * s.size, 0);
            pose.mulPose(Axis.YP.rotationDegrees(-s.yaw));
            pose.mulPose(Axis.XP.rotationDegrees(v[9]));
            pose.mulPose(Axis.YP.rotationDegrees(s.yaw));
        } else { // lunge into the strike
            float rad = s.facing() * Mth.DEG_TO_RAD;
            pose.translate(-Mth.sin(rad) * v[9], 0, Mth.cos(rad) * v[9]);
        }
    }

    @SubscribeEvent
    public static void after(RenderLivingEvent.Post<?, ?> e) {
        Active s = get(e.getEntity());
        if (s != null) e.getPoseStack().popPose();
    }

    @Mod.EventBusSubscriber(modid = NeckSnapMod.ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static class Keys {
        @SubscribeEvent
        public static void register(RegisterKeyMappingsEvent e) { e.register(KEY); e.register(SWITCH); }
    }
}
