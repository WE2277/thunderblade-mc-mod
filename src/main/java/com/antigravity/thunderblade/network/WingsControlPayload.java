package com.antigravity.thunderblade.network;

import com.antigravity.thunderblade.ThunderbladeMod;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/**
 * C2S payload sent by the client when piloting Wind-Thunder Wings (风雷翅):
 * - EVENT_TAKEOFF_LAUNCH: instant wind-thunder boost on takeoff
 * - EVENT_SONIC_BOOM: player broke Mach barrier -> broadcast crisp 3D Sonic Boom ring + sound behind player
 * - EVENT_CREATIVE_SWITCH: seamless switch from Creative hover into true horizontal Elytra flight
 * - EVENT_BOOST_START / EVENT_BOOST_STOP: toggles Mountain-Boring Excavator Drill mode while boosting!
 */
public record WingsControlPayload(
        byte eventType,
        double vx, double vy, double vz
) implements CustomPayload {

    public static final byte EVENT_TAKEOFF_LAUNCH = 1;
    public static final byte EVENT_SONIC_BOOM = 2;
    public static final byte EVENT_CREATIVE_SWITCH = 3;
    public static final byte EVENT_BOOST_START = 4;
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
