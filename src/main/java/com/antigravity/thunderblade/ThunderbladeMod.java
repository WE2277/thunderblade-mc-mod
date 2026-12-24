package com.antigravity.thunderblade;

import com.antigravity.thunderblade.network.ThunderVfxPayload;
import com.antigravity.thunderblade.network.WingsControlPayload;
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

    public static final Item WIND_THUNDER_WINGS = Registry.register(
            Registries.ITEM,
            Identifier.of(MOD_ID, "wind_thunder_wings"),
            new WindThunderWingsItem(
                    new Item.Settings()
                            .maxCount(1)
                            .rarity(Rarity.EPIC)
                            .fireproof()
            )
    );

    @Override
    public void onInitialize() {
        ThunderSounds.init();
        PayloadTypeRegistry.playS2C().register(ThunderVfxPayload.ID, ThunderVfxPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(WingsControlPayload.ID, WingsControlPayload.CODEC);
        WingsManager.init();
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.COMBAT).register(entries -> {
            entries.add(THUNDER_SWORD);
            entries.add(WIND_THUNDER_WINGS);
        });
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.TOOLS).register(entries -> entries.add(WIND_THUNDER_WINGS));
        ServerTickEvents.END_SERVER_TICK.register(ThunderScheduler::tick);
        ServerTickEvents.END_SERVER_TICK.register(DomainManager::tick);
        ServerTickEvents.END_SERVER_TICK.register(WingsManager::tick);
        LOGGER.info("Thunderblade v10.0 (Custom OGG Anime SFX + Dual-Glow Left-Wind Right-Thunder Wings + Sword Domain Array) initialized!");
    }
}
