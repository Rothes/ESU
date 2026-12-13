package io.github.rothes.esu.bukkit.module.optimizations.vanillatweaks.v26_3

import io.github.rothes.esu.bukkit.module.optimizations.vanillatweaks.BiomeSpawnersFeature
import net.minecraft.util.random.Weighted
import net.minecraft.util.random.WeightedList
import net.minecraft.util.valueproviders.ConstantInt
import net.minecraft.util.valueproviders.UniformInt
import net.minecraft.world.level.biome.MobSpawnSettings
import kotlin.collections.map

object WeightedSpawnerDataConverterImpl: BiomeSpawnersFeature.WeightedSpawnerDataConverter {

    override fun fromWeightedList(weightedList: Any): List<BiomeSpawnersFeature.WeightedSpawnerData> {
        @Suppress("UNCHECKED_CAST")
        weightedList as WeightedList<MobSpawnSettings.SpawnerData>
        return weightedList.unwrap().map {
            BiomeSpawnersFeature.WeightedSpawnerData(
                it.value.type, it.value.count.minInclusive(), it.value.count.maxInclusive(), it.weight
            )
        }
    }

    override fun toWeightedList(list: List<BiomeSpawnersFeature.WeightedSpawnerData>): Any {
        return WeightedList.of(
            list.map {
                val count = if (it.minCount == it.maxCount) ConstantInt(it.maxCount) else UniformInt(it.minCount, it.maxCount)
                Weighted(MobSpawnSettings.SpawnerData(it.entityType, count), it.weight)
            }
        )
    }
}