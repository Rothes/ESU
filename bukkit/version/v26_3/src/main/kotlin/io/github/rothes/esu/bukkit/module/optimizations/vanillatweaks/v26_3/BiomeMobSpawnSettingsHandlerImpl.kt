package io.github.rothes.esu.bukkit.module.optimizations.vanillatweaks.v26_3

import com.google.common.collect.ImmutableMap
import io.github.rothes.esu.bukkit.module.optimizations.vanillatweaks.BiomeSpawnersFeature
import io.github.rothes.esu.bukkit.util.version.VersionedInstance.versioned
import net.minecraft.util.random.WeightedList
import net.minecraft.world.attribute.EnvironmentAttributeMap
import net.minecraft.world.attribute.EnvironmentAttributes
import net.minecraft.world.entity.MobCategory
import net.minecraft.world.level.biome.Biome
import net.minecraft.world.level.biome.MobSpawnSettings

object BiomeMobSpawnSettingsHandlerImpl : BiomeSpawnersFeature.BiomeMobSpawnSettingsHandler {

    private val converter = versioned<BiomeSpawnersFeature.WeightedSpawnerDataConverter>()
    private val spawnersField = MobSpawnSettings::class.java.getDeclaredField("spawnsByCategory").also { it.isAccessible = true }

    override fun getMobSpawnsByCategory(biome: Biome): Map<MobCategory, List<BiomeSpawnersFeature.WeightedSpawnerData>> {
        @Suppress("UNCHECKED_CAST")
        val map = spawnersField[getMobSpawnSettings(biome)] as Map<MobCategory, WeightedList<MobSpawnSettings.SpawnerData>>
        return map.mapValues { converter.fromWeightedList(it.value) }
    }

    override fun setMobSpawnsByCategory(biome: Biome, map: Map<MobCategory, List<BiomeSpawnersFeature.WeightedSpawnerData>>) {
        spawnersField[getMobSpawnSettings(biome)] = ImmutableMap.copyOf(map.mapValues { converter.toWeightedList(it.value) })
    }

    private fun getMobSpawnSettings(biome: Biome): MobSpawnSettings {
        val entry: EnvironmentAttributeMap.Entry<MobSpawnSettings, *> = biome.attributes[EnvironmentAttributes.NATURAL_MOB_SPAWNS]!!
        return entry.argument as MobSpawnSettings
    }

    // TODO: There's a new mobSpawnCosts in MobSpawnSettings since 26.3

}