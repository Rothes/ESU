package io.github.rothes.esu.bukkit.module.networkthrottle.v26_4__paper

import io.github.rothes.esu.bukkit.module.networkthrottle.EntityTrackingRange
import io.github.rothes.esu.core.util.UnsafeUtils
import io.github.rothes.esu.core.util.UnsafeUtils.usIntAccessor
import io.papermc.paper.configuration.WorldConfiguration
import net.minecraft.world.level.Level
import java.util.*

object EntityTrackingRangeConfigHandlerImpl : EntityTrackingRange.EntityTrackingRangeConfigHandler {

    private val cache = EnumMap<EntityTrackingRange.EntityTrackingType, UnsafeUtils.UnsafeIntAccessor>(EntityTrackingRange.EntityTrackingType::class.java)

    override fun getEntityTrackingRangeConfigValue(type: EntityTrackingRange.EntityTrackingType, level: Level): Int {
        return getAccessor(type)[level.paperConfig().entities.trackingRange]
    }

    override fun setEntityTrackingRangeConfigValue(type: EntityTrackingRange.EntityTrackingType, level: Level, value: Int) {
        getAccessor(type)[level.paperConfig().entities.trackingRange] = value
    }

    fun getAccessor(type: EntityTrackingRange.EntityTrackingType): UnsafeUtils.UnsafeIntAccessor {
        return cache.computeIfAbsent(type) {
            WorldConfiguration.Entities.TrackingRange::class.java.getDeclaredField(type.paperField).usIntAccessor
        }
    }

    val EntityTrackingRange.EntityTrackingType.paperField: String
        get() = when (this) {
            EntityTrackingRange.EntityTrackingType.PLAYERS  -> "player"
            EntityTrackingRange.EntityTrackingType.ANIMALS  -> "animal"
            EntityTrackingRange.EntityTrackingType.MONSTERS -> "monster"
            EntityTrackingRange.EntityTrackingType.MISC     -> "misc"
            EntityTrackingRange.EntityTrackingType.DISPLAY  -> "display"
            EntityTrackingRange.EntityTrackingType.OTHER    -> "other"
        }

}