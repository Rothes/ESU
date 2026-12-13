package io.github.rothes.esu.bukkit.module.optimizations.vanillatweaks.v1_17

import com.google.common.collect.ImmutableMap
import io.github.rothes.esu.bukkit.module.optimizations.vanillatweaks.BiomeSpawnersFeature
import io.github.rothes.esu.bukkit.util.version.VersionedInstance.versioned
import net.minecraft.world.entity.MobCategory
import net.minecraft.world.level.biome.Biome
import net.minecraft.world.level.biome.MobSpawnSettings
import kotlin.collections.mapValues

object BiomeMobSpawnSettingsHandlerImpl : BiomeSpawnersFeature.BiomeMobSpawnSettingsHandler {

    private val converter = versioned<BiomeSpawnersFeature.WeightedSpawnerDataConverter>()
    private val spawnersField = MobSpawnSettings::class.java.getDeclaredField("spawners").also { it.isAccessible = true }

    override fun getMobSpawnsByCategory(biome: Biome): Map<MobCategory, List<BiomeSpawnersFeature.WeightedSpawnerData>> {
        @Suppress("UNCHECKED_CAST")
        // RandomWeightedList<MobSpawnSettings.SpawnerData> on 1.17-1.21.5,
        // WeightedList<MobSpawnSettings.SpawnerData> on 1.21.6-21.2
        val map = spawnersField[biome.mobSettings] as Map<MobCategory, Any>
        return map.mapValues { converter.fromWeightedList(it.value) }
    }

    override fun setMobSpawnsByCategory(biome: Biome, map: Map<MobCategory, List<BiomeSpawnersFeature.WeightedSpawnerData>>) {
        spawnersField[biome.mobSettings] = ImmutableMap.copyOf(map.mapValues { converter.toWeightedList(it.value) })
    }

}