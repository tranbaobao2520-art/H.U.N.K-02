package com.necksnap;

import com.necksnap.client.ClientHandler;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

public class Net {
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(NeckSnapMod.ID, "main"), () -> "1", "1"::equals, "1"::equals);

    public record Request(int target, int variant) {}
    public record State(int attacker, int victim, float yaw, int move) {}

    static void register() {
        CHANNEL.registerMessage(0, Request.class,
                (m, b) -> { b.writeInt(m.target()); b.writeInt(m.variant()); }, b -> new Request(b.readInt(), b.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> {
                        ServerPlayer p = ctx.get().getSender();
                        if (p != null) Takedown.request(p, m.target(), m.variant());
                    });
                    ctx.get().setPacketHandled(true);
                });
        CHANNEL.registerMessage(1, State.class,
                (m, b) -> { b.writeInt(m.attacker()); b.writeInt(m.victim()); b.writeFloat(m.yaw()); b.writeInt(m.move()); },
                b -> new State(b.readInt(), b.readInt(), b.readFloat(), b.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientHandler.receive(m)));
                    ctx.get().setPacketHandled(true);
                });
    }

    static void sync(Entity attacker, Entity victim, float yaw, int phase) {
        State s = new State(attacker.getId(), victim.getId(), yaw, phase);
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> attacker), s);
        if (victim instanceof ServerPlayer p) CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), s);
    }
}
