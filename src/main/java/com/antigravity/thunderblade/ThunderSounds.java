package com.antigravity.thunderblade;

import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;

/**
 * Custom synthesized anime cinema sound effects for Thunderblade v10.0 (zero recycled vanilla sound spam!).
 */
public final class ThunderSounds {
    public static final SoundEvent SWORD_SLASH = register("sword_slash");
    public static final SoundEvent FLASHSTEP_DASH = register("flashstep_dash");
    public static final SoundEvent DOMAIN_EXPAND = register("domain_expand");
    public static final SoundEvent ORBITAL_CHARGE = register("orbital_charge");
    public static final SoundEvent ORBITAL_NUKE = register("orbital_nuke");
    public static final SoundEvent WINGS_FLAP = register("wings_flap");
    public static final SoundEvent SONIC_BOOM = register("sonic_boom");
    public static final SoundEvent DRILL_SHATTER = register("drill_shatter");

    private ThunderSounds() {}

    private static SoundEvent register(String name) {
        Identifier id = Identifier.of(ThunderbladeMod.MOD_ID, name);
        return Registry.register(Registries.SOUND_EVENT, id, SoundEvent.of(id));
    }

    public static void init() {
        // Forces static class initialization & registration of all custom SoundEvents
    }
}
