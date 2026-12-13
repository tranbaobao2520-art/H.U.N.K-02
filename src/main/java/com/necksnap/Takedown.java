package com.necksnap;

import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import org.joml.Vector3f;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.ArrayList;
import java.util.List;

public class Takedown {
    private static final TagKey<EntityType<?>> IMMUNE =
            TagKey.create(Registries.ENTITY_TYPE, new ResourceLocation(NeckSnapMod.ID, "immune"));
    private static final List<Session> SESSIONS = new ArrayList<>();

    private static class Session {
        ServerPlayer attacker; LivingEntity victim; Vec3 aPos, vPos; float yaw; int tick; boolean hadNoAi; int move;
    }

    private static boolean busy(Entity e) {
        return SESSIONS.stream().anyMatch(s -> s.attacker == e || s.victim == e);
    }

    /** target >= 0: grab or execute. -1: snap the held victim. -2: let go. */
    static void request(ServerPlayer a, int target, int variant) {
        for (Session s : new ArrayList<>(SESSIONS)) {
            if (s.attacker != a) continue;
            if (s.move != NeckSnapMod.CHOKE) return;
            if (target == -2) end(s, false);
            else if (target == -1 && s.tick >= NeckSnapMod.GRAB_TICKS) {
                s.move = NeckSnapMod.SNAP;
                s.tick = 0;
                Net.sync(a, s.victim, s.yaw, s.move);
            }
            return;
        }
        if (target < 0) return;
        int move = NeckSnapMod.isDagger(a.getMainHandItem())
                ? NeckSnapMod.KNIFE + Math.floorMod(variant, NeckSnapMod.KNIFE_VARIANTS) : NeckSnapMod.CHOKE;
        start(a, a.level().getEntity(target), move);
    }

    private static void start(ServerPlayer a, Entity target, int move) {
        if (!(target instanceof LivingEntity v) || v == a || !v.isAlive() || !a.isAlive() || a.isSpectator()) return;
        if (!(v instanceof Mob || v instanceof ServerPlayer) || v.getType().is(IMMUNE) || v.isPassenger() || a.isPassenger() || v.isSleeping()) return;
        if (busy(a) || busy(v) || a.distanceTo(v) > 3F + v.getBbWidth() / 2 || !a.hasLineOfSight(v)) return;
        if (v instanceof ServerPlayer p && (p.isCreative() || p.isSpectator() || !a.canHarmPlayer(p))) return;

        float yaw = v.yBodyRot;
        Vec3 forward = Vec3.directionFromRotation(0, yaw);
        double side = forward.dot(a.position().subtract(v.position()).multiply(1, 0, 1).normalize());
        boolean front = NeckSnapMod.fromFront(move);
        if (front ? side < 0.3 : side > -0.3) {
            a.displayClientMessage(Component.translatable(front ? "necksnap.need_front" : "necksnap.need_back"), true);
            return;
        }
        // The attacker needs solid ground. Flying mobs are pulled down to it, and wide mobs get more space.
        Vec3 vPos = new Vec3(v.getX(), a.getY(), v.getZ());
        Vec3 aPos = vPos.add(forward.scale(front ? v.getBbWidth() / 2 + 0.55 : -(v.getBbWidth() / 2 + 0.25)));
        var box = a.getBoundingBox().move(aPos.subtract(a.position()));
        if (!a.onGround() || (v instanceof ServerPlayer && !v.onGround()) || Math.abs(a.getY() - v.getY()) > 1.3
                || !a.level().noCollision(a, box) || a.level().noCollision(a, box.move(0, -0.1, 0))) {
            a.displayClientMessage(Component.translatable("necksnap.no_room"), true);
            return;
        }
        Session s = new Session();
        s.attacker = a; s.victim = v; s.yaw = yaw; s.aPos = aPos; s.vPos = vPos; s.move = move;
        if (v instanceof Mob mob) { s.hadNoAi = mob.isNoAi(); mob.setNoAi(true); }
        SESSIONS.add(s);
        a.connection.teleport(aPos.x, aPos.y, aPos.z, front ? yaw + 180 : yaw, 8);
        Net.sync(a, v, yaw, move);
        if (move == NeckSnapMod.CHOKE) a.displayClientMessage(Component.translatable("necksnap.holding"), true);
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        for (Session s : new ArrayList<>(SESSIONS)) {
            if (!s.attacker.isAlive() || s.attacker.hasDisconnected() || !s.victim.isAlive() || s.victim.isRemoved()
                    || s.attacker.level() != s.victim.level()) {
                end(s, false);
                continue;
            }
            s.tick++;
            hold(s.attacker, s.aPos, NeckSnapMod.fromFront(s.move) ? s.yaw + 180 : s.yaw);
            hold(s.victim, s.vPos, s.yaw);
            if (s.move == NeckSnapMod.CHOKE) {
                if (s.victim instanceof ServerPlayer && s.tick >= NeckSnapMod.PLAYER_HOLD_LIMIT) end(s, false);
                continue;
            }
            if (NeckSnapMod.isStab(s.move, s.tick)) strike(s, false);
            if (NeckSnapMod.isCut(s.move, s.tick)) strike(s, true);
            if (s.tick >= NeckSnapMod.length(s.move)) end(s, true);
        }
    }

    private static void strike(Session s, boolean cut) {
        boolean knife = s.move >= NeckSnapMod.KNIFE;
        var level = (ServerLevel) s.victim.level();
        var sound = !knife ? NeckSnapMod.SNAP_SOUND : cut ? NeckSnapMod.SLIT_SOUND : NeckSnapMod.STAB_SOUND;
        level.playSound(null, s.victim.blockPosition(), sound.get(), SoundSource.PLAYERS, 1F,
                0.95F + level.random.nextFloat() * 0.1F);
        if (knife)
            level.sendParticles(new DustParticleOptions(new Vector3f(0.45F, 0F, 0F), 1.1F),
                    s.victim.getX(), s.victim.getY() + s.victim.getBbHeight() * (s.move == NeckSnapMod.KNIFE && s.tick < 19 ? 0.55 : 0.8), s.victim.getZ(),
                    16, 0.15, 0.15, 0.15, 0);
    }

    /** Players who come into view during a long hold still see the pose. */
    @SubscribeEvent
    public static void tracking(PlayerEvent.StartTracking e) {
        for (Session s : SESSIONS)
            if (e.getTarget() == s.attacker && e.getEntity() instanceof ServerPlayer p)
                Net.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p),
                        new Net.State(s.attacker.getId(), s.victim.getId(), s.yaw, s.move));
    }

    private static void hold(LivingEntity e, Vec3 pos, float yaw) {
        e.fallDistance = 0;
        if (e instanceof ServerPlayer p) {
            double dx = p.getX() - pos.x, dz = p.getZ() - pos.z;
            if (dx * dx + dz * dz > 0.5) p.connection.teleport(pos.x, pos.y, pos.z, p.getYRot(), p.getXRot());
        } else {
            e.setDeltaMovement(Vec3.ZERO);
            if (e.position().distanceToSqr(pos) > 0.01) e.teleportTo(pos.x, pos.y, pos.z);
            e.setYRot(yaw);
        }
        e.setYBodyRot(yaw); e.setYHeadRot(yaw);
    }

    private static void end(Session s, boolean kill) {
        SESSIONS.remove(s);
        if (s.victim instanceof Mob m) m.setNoAi(s.hadNoAi);
        if (kill) s.victim.hurt(s.attacker.damageSources().playerAttack(s.attacker), Float.MAX_VALUE);
        // On success the client keeps the slumped pose while the body falls.
        if (!kill || s.victim.isAlive()) Net.sync(s.attacker, s.victim, s.yaw, NeckSnapMod.RELEASE);
    }

    @SubscribeEvent
    public static void noFighting(LivingAttackEvent e) {
        Entity src = e.getSource().getEntity();
        if (src != null && SESSIONS.stream().anyMatch(s -> s.victim == src)) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent e) {
        for (Session s : new ArrayList<>(SESSIONS)) end(s, false);
    }
}
