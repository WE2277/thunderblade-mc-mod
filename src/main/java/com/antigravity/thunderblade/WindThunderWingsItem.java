package com.antigravity.thunderblade;

import com.antigravity.thunderblade.network.ThunderVfxPayload;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Equipment;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;

import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Han Li's iconic Wind-Thunder Wings (《凡人修仙传》风雷翅):
 * - Equips directly into the Chestplate slot (zero ugly vanilla chestplate texture; renders sculpted 3D GPU glowing wings!)
 * - Right-Click in hand: auto-equips onto your back with a wind-thunder shockwave!
 * - If already wearing Wind-Thunder Wings on your back, Right-Click triggers Wind-Thunder Blink (缩地成寸 36-block instant lightning teleport!).
 */
public class WindThunderWingsItem extends Item implements Equipment {
    private static final Random RNG = new Random();
    private static final int COL_JADE = 0x00F5B8;
    private static final int COL_GOLD = 0xFFD93D;

    public WindThunderWingsItem(Settings settings) {
        super(settings);
    }

    @Override
    public EquipmentSlot getSlotType() {
        return EquipmentSlot.CHEST;
    }

    @Override
    public RegistryEntry<SoundEvent> getEquipSound() {
        return SoundEvents.ITEM_ARMOR_EQUIP_ELYTRA;
    }

    @Override
    public boolean hasGlint(ItemStack stack) {
        return true;
    }

    @Override
    public void appendTooltip(ItemStack stack, TooltipContext context, List<Text> tooltip, TooltipType type) {
        tooltip.add(Text.translatable("tooltip.thunderblade.wind_thunder_wings.lore").formatted(Formatting.AQUA));
        tooltip.add(Text.translatable("tooltip.thunderblade.wind_thunder_wings.flight").formatted(Formatting.GREEN));
        tooltip.add(Text.translatable("tooltip.thunderblade.wind_thunder_wings.overdrive").formatted(Formatting.GOLD));
        tooltip.add(Text.translatable("tooltip.thunderblade.wind_thunder_wings.blink").formatted(Formatting.LIGHT_PURPLE));
    }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        ItemStack held = user.getStackInHand(hand);

        // If already wearing Wind-Thunder Wings, right-clicking triggers 36-block Wind-Thunder Blink (缩地成寸)!
        if (WingsManager.isWearingWings(user)) {
            if (!world.isClient() && world instanceof ServerWorld serverWorld) {
                castWindThunderBlink(serverWorld, user);
                user.getItemCooldownManager().set(this, 18); // 0.9s snappy teleport cooldown!
            }
            return TypedActionResult.success(held, world.isClient());
        }

        // Otherwise auto-equip directly onto the chest slot with a dramatic wing-unfurl burst!
        TypedActionResult<ItemStack> result = this.equipAndSwap(this, world, user, hand);
        if (!world.isClient() && world instanceof ServerWorld serverWorld && result.getResult().isAccepted()) {
            Vec3d pos = user.getPos().add(0, 1.1, 0);
            ThunderVfxPayload.broadcast(serverWorld, pos, new ThunderVfxPayload(
                    ThunderVfxPayload.TYPE_SHOCKWAVE_RING,
                    pos.x, pos.y - 0.8, pos.z, 0, 0, 0,
                    6.5f, 14, COL_JADE, RNG.nextLong()
            ));
            ThunderVfxPayload.sendShake(serverWorld, pos, 0.35f, 8.0f, 24.0);
            serverWorld.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ENTITY_ENDER_DRAGON_FLAP, SoundCategory.PLAYERS, 1.4f, 1.35f);
            serverWorld.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ENTITY_LIGHTNING_BOLT_IMPACT, SoundCategory.PLAYERS, 0.9f, 1.6f);
            if (user instanceof ServerPlayerEntity sp) {
                sp.sendMessage(Text.translatable("message.thunderblade.wings_equip").formatted(Formatting.AQUA, Formatting.BOLD), true);
            }
        }
        return result;
    }

    /**
     * 雷遁 · 缩地成寸: 36-block instant Wind-Thunder Blink leaving a blazing jade-gold lightning corridor & twin 3D Mach rings!
     */
    private void castWindThunderBlink(ServerWorld world, PlayerEntity user) {
        user.fallDistance = 0.0f;
        user.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 30, 3, true, false, false));

        Vec3d start = user.getPos().add(0, 1.0, 0);
        Vec3d look = user.getRotationVec(1.0f).normalize();
        double maxDist = 36.0;
        Vec3d far = user.getEyePos().add(look.multiply(maxDist));

        HitResult hit = world.raycast(new RaycastContext(
                user.getEyePos(), far,
                RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.NONE,
                user
        ));

        Vec3d dest = (hit.getType() != HitResult.Type.MISS)
                ? hit.getPos().subtract(look.multiply(1.0))
                : user.getPos().add(look.multiply(maxDist));
        Vec3d endCenter = dest.add(0, 1.0, 0);

        // Departure Mach Ring + Arrival Mach Ring + Giant Jade-Gold Lightning Bridge!
        ThunderVfxPayload.broadcast(world, start, new ThunderVfxPayload(
                ThunderVfxPayload.TYPE_SONIC_RING,
                start.x, start.y, start.z, look.x, look.y, look.z,
                5.5f, 14, COL_JADE, RNG.nextLong()
        ));
        ThunderVfxPayload.broadcast(world, start, new ThunderVfxPayload(
                ThunderVfxPayload.TYPE_LIGHTNING_ARC,
                start.x, start.y, start.z, endCenter.x, endCenter.y, endCenter.z,
                0.32f, 14, COL_JADE, RNG.nextLong()
        ));
        ThunderVfxPayload.broadcast(world, start, new ThunderVfxPayload(
                ThunderVfxPayload.TYPE_LIGHTNING_ARC,
                start.x, start.y + 0.3, start.z, endCenter.x, endCenter.y + 0.3, endCenter.z,
                0.20f, 14, COL_GOLD, RNG.nextLong()
        ));

        user.teleport(world, dest.x, dest.y + 0.2, dest.z, Set.of(), user.getYaw(), user.getPitch());
        user.setVelocity(look.multiply(1.1));
        user.velocityModified = true;

        ThunderVfxPayload.broadcast(world, endCenter, new ThunderVfxPayload(
                ThunderVfxPayload.TYPE_SONIC_RING,
                endCenter.x, endCenter.y, endCenter.z, look.x, look.y, look.z,
                6.2f, 14, COL_GOLD, RNG.nextLong()
        ));
        ThunderVfxPayload.sendShake(world, endCenter, 0.45f, 14.0f, 36.0);
        world.spawnParticles(ParticleTypes.FLASH, endCenter.x, endCenter.y, endCenter.z, 2, 0.3, 0.3, 0.3, 0.0);
        world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, endCenter.x, endCenter.y, endCenter.z, 35, 1.2, 1.2, 1.2, 0.25);

        world.playSound(null, start.x, start.y, start.z, SoundEvents.ENTITY_WARDEN_SONIC_BOOM, SoundCategory.PLAYERS, 1.2f, 1.75f);
        world.playSound(null, endCenter.x, endCenter.y, endCenter.z, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.PLAYERS, 1.3f, 1.55f);

        if (user instanceof ServerPlayerEntity sp) {
            sp.sendMessage(Text.translatable("message.thunderblade.wings_blink").formatted(Formatting.GOLD, Formatting.BOLD), true);
        }
    }
}
