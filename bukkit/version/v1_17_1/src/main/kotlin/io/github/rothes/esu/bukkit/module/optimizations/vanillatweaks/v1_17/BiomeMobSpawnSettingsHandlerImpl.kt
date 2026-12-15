/*
 * This file is part of ESU - https://github.com/Rothes/ESU
 * Copyright (C) 2026 Rothes & contributors
 *
 * ESU is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as
 * published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 *
 * ESU is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public
 * License along with ESU. If not, see <https://www.gnu.org/licenses/>.
 */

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