package com.antigravity.thunderblade.network;

import com.antigravity.thunderblade.ThunderbladeMod;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/**
 * v9.0 C2S payload for Wind-Thunder Wings (风雷翅):
 * - EVENT_TAKEOFF_LAUNCH: instant launch boost on takeoff
 * - EVENT_SONIC_BOOM: player crossed Mach 1/3/5 -> broadcast vibrant cyan-gold Sonic Boom ring behind player
 * - EVENT_CREATIVE_SWITCH: seamless switch from Creative hover into true horizontal Elytra flight
 * - EVENT_BOOST_HEARTBEAT: continuous lease heartbeat carrying real velocity vector so mountain-boring NEVER drops out!
 * - EVENT_BOOST_STOP: cleanly ends tunnel-boring immediately when the player releases boost
 */
public record WingsControlPayload(
        byte eventType,
        double vx, double vy, double vz
) implements CustomPayload {

    public static final byte EVENT_TAKEOFF_LAUNCH = 1;
    public static final byte EVENT_SONIC_BOOM = 2;
    public static final byte EVENT_CREATIVE_SWITCH = 3;
    public static final byte EVENT_BOOST_HEARTBEAT = 4;
    public static final byte EVENT_BOOST_STOP = 5;

    public static final Id<WingsControlPayload> ID = new Id<>(Identifier.of(ThunderbladeMod.MOD_ID, "wings_control"));

    public static final PacketCodec<RegistryByteBuf, WingsControlPayload> CODEC = PacketCodec.ofStatic(
            (buf, p) -> {
                buf.writeByte(p.eventType);
                buf.writeDouble(p.vx);
                buf.writeDouble(p.vy);
                buf.writeDouble(p.vz);
            },
            buf -> new WingsControlPayload(
                    buf.readByte(),
                    buf.readDouble(), buf.readDouble(), buf.readDouble()
            )
    );

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
