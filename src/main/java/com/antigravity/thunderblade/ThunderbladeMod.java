package com.antigravity.thunderblade;

import com.antigravity.thunderblade.network.ThunderVfxPayload;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.item.SwordItem;
import net.minecraft.item.ToolMaterials;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;
import net.minecraft.util.Rarity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ThunderbladeMod implements ModInitializer {
    public static final String MOD_ID = "thunderblade";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public static final Item THUNDER_SWORD = Registry.register(
            Registries.ITEM,
            Identifier.of(MOD_ID, "thunder_sword"),
            new ThunderSwordItem(
                    ToolMaterials.NETHERITE,
                    new Item.Settings()
                            .attributeModifiers(SwordItem.createAttributeModifiers(ToolMaterials.NETHERITE, 8, -1.9f))
                            .rarity(Rarity.EPIC)
                            .fireproof()
                            .maxDamage(4096)
            )
    );

    @Override
    public void onInitialize() {
        PayloadTypeRegistry.playS2C().register(ThunderVfxPayload.ID, ThunderVfxPayload.CODEC);
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.COMBAT).register(entries -> entries.add(THUNDER_SWORD));
        ServerTickEvents.END_SERVER_TICK.register(ThunderScheduler::tick);
        ServerTickEvents.END_SERVER_TICK.register(DomainManager::tick);
        LOGGER.info("Thunderblade v4.0 (Domain Expansion & Orbital Extinction) initialized!");
    }
}
