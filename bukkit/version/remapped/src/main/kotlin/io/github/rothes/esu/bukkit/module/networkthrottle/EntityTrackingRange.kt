/*
 * This file is part of ESU - https://github.com/Rothes/ESU
 * Copyright (C) 2026 Rothes & contributors
 *
 * ESU is free software: you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License as
 * published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 *
 * ESU is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public
 * License along with ESU. If not, see <https://www.gnu.org/licenses/>.
 */

package io.github.rothes.esu.bukkit.module.networkthrottle

import io.github.rothes.esu.bukkit.util.ServerInfo
import io.github.rothes.esu.bukkit.util.version.VersionedInstance.versioned
import io.github.rothes.esu.bukkit.util.version.adapter.nms.level.LevelEntitiesHandler
import io.github.rothes.esu.core.command.annotation.ShortPerm
import io.github.rothes.esu.core.configuration.data.MessageData
import io.github.rothes.esu.core.configuration.data.MessageData.Companion.message
import io.github.rothes.esu.core.configuration.meta.Comment
import io.github.rothes.esu.core.module.CommonFeature
import io.github.rothes.esu.core.module.configuration.BaseFeatureConfiguration
import io.github.rothes.esu.core.user.User
import io.github.rothes.esu.core.util.ComponentUtils.unparsed
import io.github.rothes.esu.core.util.UnsafeUtils.usIntAccessor
import io.github.rothes.esu.core.util.UnsafeUtils.usNullableObjAccessor
import net.minecraft.server.level.ChunkMap
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.level.Level
import org.bukkit.Bukkit
import org.bukkit.craftbukkit.CraftWorld
import org.incendo.cloud.annotations.Argument
import org.incendo.cloud.annotations.Command
import org.incendo.cloud.annotations.suggestion.Suggestions
import kotlin.jvm.java
import org.spigotmc.TrackingRange as SpigotTrackingRange

object EntityTrackingRange : CommonFeature<EntityTrackingRange.FeatureConfig, EntityTrackingRange.FeatureLang>() {

    private val ENTITY_TRACKING_RANGE_HANDLER = versioned<EntityTrackingRangeConfigHandler>()
    private val teAccessor = Entity::class.java.getDeclaredField(if (ServerInfo.mcVersion >= 21) "trackedEntity" else "tracker").usNullableObjAccessor
    private val ctrAccessor = EntityType::class.java.getDeclaredField("clientTrackingRange").usIntAccessor
    private var lastOverride: Map<EntityType<*>, Int>? = null

    override fun onReload() {
        super.onReload()
        if (enabled) {
            applyConfig()
        }
    }

    override fun onEnable() {
        applyConfig()
        registerCommands(object {
            @Command("esu networkThrottle entityTrackingRange updateTrackedEntities")
            @ShortPerm
            fun updateTrackedEntities(sender: User) {
                updateTrackedEntities()
                sender.message(lang, { updatedTrackedEntities })
            }

            @Command("esu networkThrottle entityTrackingRange spigotTrackingRange <trackingType>")
            @ShortPerm
            fun spigotTrackingRangeGet(sender: User, trackingType: EntityTrackingType) {
                for (level in Bukkit.getWorlds().map { it as CraftWorld }.map { it.handle }) {
                    sender.message(lang, { spigotTrackingRange.get },
                        unparsed("type", trackingType.name.lowercase()),
                        unparsed("world", level.world.name),
                        unparsed("value", ENTITY_TRACKING_RANGE_HANDLER.getEntityTrackingRangeConfigValue(trackingType, level))
                    )
                }
            }

            @Command("esu networkThrottle entityTrackingRange spigotTrackingRange <trackingType> <range>")
            @ShortPerm
            fun spigotTrackingRangeSet(sender: User, trackingType: EntityTrackingType, range: Int) {
                for (level in Bukkit.getWorlds().map { it as CraftWorld }.map { it.handle }) {
                    ENTITY_TRACKING_RANGE_HANDLER.setEntityTrackingRangeConfigValue(trackingType, level, range)
                }
                sender.message(lang, { spigotTrackingRange.set },
                    unparsed("type", trackingType.name.lowercase()),
                    unparsed("value", range)
                )
            }

            @Command("esu networkThrottle entityTrackingRange clientTrackingRange <entityType>")
            @ShortPerm
            fun clientTrackingRangeGet(sender: User, @Argument(parserName = "mc-reg-entity-type") entityType: EntityType<*>) {
                sender.message(lang, { clientTrackingRange.get },
                    unparsed("type", entityType.descriptionId),
                    unparsed("value", ctrAccessor[entityType])
                )
            }

            @Suggestions("spigotTrackingType")
            fun spigotTrackingType() = listOf("players", "animals", "monsters", "misc", "display", "other")
        })
    }

    private fun applyConfig() {
        val current = config.clientTrackingRangeOverride
        if (lastOverride != current) {
            for ((entityType, range) in current) {
                ctrAccessor[entityType] = range
            }
            updateTrackedEntities()
        }
        lastOverride = current
    }

    private fun updateTrackedEntities() {
        val lookup = versioned<LevelEntitiesHandler>()
        val range = ChunkMap.TrackedEntity::class.java.getDeclaredField("range").usIntAccessor
        for (level in Bukkit.getWorlds().map { it as CraftWorld }.map { it.handle }) {
            val entities = lookup.getEntitiesAll(level)
            for (entity in entities) {
                val trackedEntity = teAccessor[entity] ?: continue
                range[trackedEntity] = SpigotTrackingRange.getEntityTrackingRange(
                    entity,
                    entity.type.clientTrackingRange() shl 4 // * 16
                )
            }
        }
    }

    enum class EntityTrackingType {
        PLAYERS, ANIMALS, MONSTERS, MISC, DISPLAY, OTHER
    }

    interface EntityTrackingRangeConfigHandler {

        fun getEntityTrackingRangeConfigValue(type: EntityTrackingType, level: Level): Int
        fun setEntityTrackingRangeConfigValue(type: EntityTrackingType, level: Level, value: Int)

    }

    data class FeatureConfig(
        @Comment("""
            Modify the client tracking range of an entity type.
            Unit in chunks.
        """)
        val clientTrackingRangeOverride: Map<EntityType<*>, Int> = mapOf(EntityTypes.PIG to EntityTypes.PIG.clientTrackingRange()),
    ): BaseFeatureConfiguration()

    data class FeatureLang(
        val updatedTrackedEntities: MessageData = "<pc>Updated all tracked entities.".message,
        val clientTrackingRange: ClientTrackingRange = ClientTrackingRange(),
        val spigotTrackingRange: SpigotTrackingRange = SpigotTrackingRange(),
    ) {
        data class ClientTrackingRange(
            val get: MessageData = "<pc>Client tracking range of <pdc><type> <pc>is <pdc><value> <pc>chunks.".message,
        )
        data class SpigotTrackingRange(
            val get: MessageData = "<pc>Spigot tracking range of <pdc><type> <pc>in world <pdc><world> <pc>is <pdc><value> <pc>blocks.".message,
            val set: MessageData = ("<pc>Set spigot tracking range of <pdc><type> <pc>to <pdc><value> <pc>blocks in this run." +
                    "<chat><sc>Remember to <click:run_command:'/esu networkThrottle entityTrackingRange updateTrackedEntities'><sdc>[Update]</sdc></click> to make it take affect.").message,
        )
    }

}