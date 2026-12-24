package com.antigravity.thunderblade;

import com.antigravity.thunderblade.network.ThunderVfxPayload;
import net.minecraft.entity.EquipmentSlot;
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
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.List;
import java.util.Random;

/**
 * Han Li's Wind-Thunder Wings (《凡人修仙传》风雷翅) — v6.0 True Elytra Flight Edition!
 * - Equips directly into the Chestplate slot via Right-Click (zero ugly vanilla chestplate texture).
 * - Uses native horizontal Elytra flight posture (dive, climb, soar, bank!) with infinite self-powered Mach 3 jet thrust!
 * - If already wearing Wind-Thunder Wings, Right-Clicking a spare one instantly catapults you skyward into Mach flight!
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
        tooltip.add(Text.translatable("tooltip.thunderblade.wind_thunder_wings.brake").formatted(Formatting.LIGHT_PURPLE));
    }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        ItemStack held = user.getStackInHand(hand);

        // If already wearing Wind-Thunder Wings, right-clicking catapults you straight into true horizontal Mach flight!
        if (WingsManager.isWearingWings(user)) {
            if (!world.isClient() && world instanceof ServerWorld serverWorld) {
                Vec3d look = user.getRotationVec(1.0f).normalize();
                Vec3d launchDir = new Vec3d(look.x, Math.max(0.45, look.y), look.z).normalize();
                if (user.getAbilities().flying) {
                    user.getAbilities().flying = false;
                    user.sendAbilitiesUpdate();
                }
                user.setVelocity(launchDir.multiply(2.15).add(0, 0.85, 0));
                user.velocityModified = true;
                user.startFallFlying();

                Vec3d pos = user.getPos().add(0, 1.0, 0);
                ThunderVfxPayload.broadcast(serverWorld, pos, new ThunderVfxPayload(
                        ThunderVfxPayload.TYPE_SONIC_RING,
                        pos.x, pos.y, pos.z, launchDir.x, launchDir.y, launchDir.z,
                        11.5f, 18, COL_GOLD, RNG.nextLong()
                ));
                ThunderVfxPayload.sendShake(serverWorld, pos, 0.55f, 14.0f, 40.0);
                serverWorld.spawnParticles(ParticleTypes.FLASH, pos.x, pos.y, pos.z, 2, 0.4, 0.4, 0.4, 0.0);
                serverWorld.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ENTITY_WARDEN_SONIC_BOOM, SoundCategory.PLAYERS, 2.0f, 1.4f);
                serverWorld.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.PLAYERS, 1.8f, 1.3f);
                user.getItemCooldownManager().set(this, 20);
            }
            return TypedActionResult.success(held, world.isClient());
        }

        // Auto-equip onto Chest slot with a dramatic wing-unfurl burst!
        TypedActionResult<ItemStack> result = this.equipAndSwap(this, world, user, hand);
        if (!world.isClient() && world instanceof ServerWorld serverWorld && result.getResult().isAccepted()) {
            Vec3d pos = user.getPos().add(0, 1.1, 0);
            ThunderVfxPayload.broadcast(serverWorld, pos, new ThunderVfxPayload(
                    ThunderVfxPayload.TYPE_SHOCKWAVE_RING,
                    pos.x, pos.y - 0.8, pos.z, 0, 0, 0,
                    8.5f, 16, COL_JADE, RNG.nextLong()
            ));
            ThunderVfxPayload.sendShake(serverWorld, pos, 0.42f, 10.0f, 28.0);
            serverWorld.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ENTITY_ENDER_DRAGON_FLAP, SoundCategory.PLAYERS, 1.5f, 1.3f);
            serverWorld.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ENTITY_LIGHTNING_BOLT_IMPACT, SoundCategory.PLAYERS, 1.0f, 1.55f);
            if (user instanceof ServerPlayerEntity sp) {
                sp.sendMessage(Text.translatable("message.thunderblade.wings_equip").formatted(Formatting.AQUA, Formatting.BOLD), true);
            }
        }
        return result;
    }
}
