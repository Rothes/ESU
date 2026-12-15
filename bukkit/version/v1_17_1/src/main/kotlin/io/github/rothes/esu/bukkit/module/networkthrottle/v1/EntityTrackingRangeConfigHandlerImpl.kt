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

package io.github.rothes.esu.bukkit.module.networkthrottle.v1

import io.github.rothes.esu.bukkit.module.networkthrottle.EntityTrackingRange
import io.github.rothes.esu.core.util.UnsafeUtils
import io.github.rothes.esu.core.util.UnsafeUtils.usIntAccessor
import net.minecraft.world.level.Level
import org.spigotmc.SpigotWorldConfig
import java.util.EnumMap

object EntityTrackingRangeConfigHandlerImpl : EntityTrackingRange.EntityTrackingRangeConfigHandler {

    private val cache = EnumMap<EntityTrackingRange.EntityTrackingType, UnsafeUtils.UnsafeIntAccessor>(EntityTrackingRange.EntityTrackingType::class.java)

    override fun getEntityTrackingRangeConfigValue(type: EntityTrackingRange.EntityTrackingType, level: Level): Int {
        return getAccessor(type)[level.spigotConfig]
    }

    override fun setEntityTrackingRangeConfigValue(type: EntityTrackingRange.EntityTrackingType, level: Level, value: Int) {
        getAccessor(type)[level.spigotConfig] = value
    }

    fun getAccessor(type: EntityTrackingRange.EntityTrackingType): UnsafeUtils.UnsafeIntAccessor {
        return cache.computeIfAbsent(type) {
            SpigotWorldConfig::class.java.getDeclaredField(type.spigotField).usIntAccessor
        }
    }

    val EntityTrackingRange.EntityTrackingType.spigotField: String
        get() = when (this) {
            EntityTrackingRange.EntityTrackingType.PLAYER   -> "playerTrackingRange"
            EntityTrackingRange.EntityTrackingType.ANIMAL   -> "animalTrackingRange"
            EntityTrackingRange.EntityTrackingType.MONSTER  -> "monsterTrackingRange"
            EntityTrackingRange.EntityTrackingType.MISC     -> "miscTrackingRange"
            EntityTrackingRange.EntityTrackingType.DISPLAY  -> "displayTrackingRange"
            EntityTrackingRange.EntityTrackingType.OTHER    -> "otherTrackingRange"
        }

}