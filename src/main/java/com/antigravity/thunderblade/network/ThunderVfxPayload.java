package com.antigravity.thunderblade.network;

import com.antigravity.thunderblade.ThunderbladeMod;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;

public record ThunderVfxPayload(
        byte vfxType,
        double x1, double y1, double z1,
        double x2, double y2, double z2,
        float radius,
        int durationTicks,
        int colorRgb,
        long seed
) implements CustomPayload {

    public static final byte TYPE_LIGHTNING_ARC = 0;
    public static final byte TYPE_CRESCENT_SLASH = 1;
    public static final byte TYPE_SHOCKWAVE_RING = 2;
    public static final byte TYPE_ORBITAL_BEAM = 3;
    public static final byte TYPE_HEXAGRAM_AND_RIFT = 4;
    public static final byte TYPE_CAMERA_SHAKE = 5;
    public static final byte TYPE_CROSS_SLASH_STORM = 6;
    public static final byte TYPE_DOMAIN_DOME = 7;
    public static final byte TYPE_ORBITAL_METEOR_CHARGE = 8;
    public static final byte TYPE_NUKE_SPHERE_DETONATION = 9;
    public static final byte TYPE_SONIC_RING = 10;

    public static final Id<ThunderVfxPayload> ID = new Id<>(Identifier.of(ThunderbladeMod.MOD_ID, "thunder_vfx"));

    public static final PacketCodec<RegistryByteBuf, ThunderVfxPayload> CODEC = PacketCodec.ofStatic(
            (buf, p) -> {
                buf.writeByte(p.vfxType);
                buf.writeDouble(p.x1);
                buf.writeDouble(p.y1);
                buf.writeDouble(p.z1);
                buf.writeDouble(p.x2);
                buf.writeDouble(p.y2);
                buf.writeDouble(p.z2);
                buf.writeFloat(p.radius);
                buf.writeVarInt(p.durationTicks);
                buf.writeInt(p.colorRgb);
                buf.writeLong(p.seed);
            },
            buf -> new ThunderVfxPayload(
                    buf.readByte(),
                    buf.readDouble(), buf.readDouble(), buf.readDouble(),
                    buf.readDouble(), buf.readDouble(), buf.readDouble(),
                    buf.readFloat(),
                    buf.readVarInt(),
                    buf.readInt(),
                    buf.readLong()
            )
    );

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }

    public static void broadcast(ServerWorld world, Vec3d origin, ThunderVfxPayload payload) {
        for (ServerPlayerEntity player : PlayerLookup.around(world, origin, 160.0)) {
            ServerPlayNetworking.send(player, payload);
        }
    }

    public static void sendShake(ServerWorld world, Vec3d origin, float trauma, float fovPulse, double maxRange) {
        for (ServerPlayerEntity player : PlayerLookup.around(world, origin, maxRange)) {
            double dist = player.getPos().distanceTo(origin);
            float falloff = (float) Math.max(0.0, 1.0 - (dist / maxRange));
            if (falloff > 0.05f) {
                ServerPlayNetworking.send(player, new ThunderVfxPayload(
                        TYPE_CAMERA_SHAKE,
                        trauma * falloff, fovPulse * falloff, 0.0,
                        0.0, 0.0, 0.0,
                        1.0f, 12, 0, 0L
                ));
            }
        }
    }
}
