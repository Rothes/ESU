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