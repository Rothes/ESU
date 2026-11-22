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

package io.github.rothes.esu.bukkit.util.entity

import io.github.rothes.esu.bukkit.core
import io.github.rothes.esu.bukkit.util.extension.register
import io.github.rothes.esu.bukkit.util.extension.unregister
import io.github.rothes.esu.bukkit.util.scheduler.PlatformTask
import io.github.rothes.esu.bukkit.util.scheduler.Scheduler.delayedTick
import io.github.rothes.esu.bukkit.util.scheduler.Scheduler.onTick
import io.github.rothes.esu.bukkit.util.scheduler.Scheduler.syncTick
import io.github.rothes.esu.bukkit.util.version.VersionedInstance.versioned
import io.github.rothes.esu.bukkit.util.version.adapter.TickThreadAdapter.Companion.checkTickThread
import io.github.rothes.esu.bukkit.util.version.adapter.nms.entity.EntityHandleGetter
import io.github.rothes.esu.bukkit.util.version.adapter.nms.entity.EntityLevelGetter
import io.github.rothes.esu.bukkit.util.version.adapter.nms.entity.EntityValidTester
import io.github.rothes.esu.bukkit.util.version.adapter.nms.entity.player.PlayerEntityVisibilityHandler
import io.github.rothes.esu.core.util.extension.math.square
import io.papermc.paper.event.player.PlayerTrackEntityEvent
import it.unimi.dsi.fastutil.ints.Int2ReferenceOpenHashMap
import it.unimi.dsi.fastutil.ints.IntArrayList
import net.minecraft.server.MinecraftServer
import org.bukkit.entity.Entity
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.plugin.Plugin
import java.util.logging.Level

abstract class PlayerEntityVisibilityProcessor(
    val player: Player,
    val plugin: Plugin,
) {

    protected var task: PlatformTask? = null
    private val listener = TrackListener()

    protected val trackedEntities = Int2ReferenceOpenHashMap<TrackedEntity>(16, 0.9f)

    open fun shouldHideDefault(entity: Entity): Boolean = true
    open fun shouldHide(entity: net.minecraft.world.entity.Entity, distSqr: Double): HideState = shouldHide(entity.bukkitEntity, distSqr)
    abstract fun shouldHide(entity: Entity, distSqr: Double): HideState

    @Suppress("NOTHING_TO_INLINE") // Performance important
    protected inline fun isOwnerHook(entity: Entity): Boolean = player.fishHook === entity
    @Suppress("NOTHING_TO_INLINE") // Performance important
    protected inline fun isOwnerHook(entity: net.minecraft.world.entity.Entity): Boolean = player.fishHook?.eid() == entity.id

    fun start() {
        task = player.syncTick {
            for (chunk in player.sentChunks) {
                val entities = chunk.entities
                for (entity in entities) {
                    if (entity is Player) continue
                    // We don't need to add this entity to queue.
                    // PlayerTrackEntityEvent triggers when it starts to track.
                    if (!entity.trackedBy.contains(player)) continue

                    // We don't process visibility here; Let #update() do it.
                    trackedEntities.put(entity.entityId, TrackedEntity(entity))
                }
            }
            listener.register(plugin)
            scheduleTick()
        }
    }

    open fun tick() {
        setupUpdate()
        try {
            update()
        } catch (e: Throwable) {
            plugin.logger.log(Level.SEVERE, "Failed to update ${player.name}", e)
        }
        postUpdate()
    }

    protected open fun setupUpdate() { }

    protected open fun update() {
        val viewDist = player.sendViewDistance + 1 // Add 1 to debounce
        val maxSqrDist = square(viewDist shl 4) shl 1 // Diagonal

        val playerHandle = HANDLE_GETTER.getHandle(player)
        val level = LEVEL_GETTER.level(playerHandle)
        val pos = playerHandle.position()

        val iterator = trackedEntities.int2ReferenceEntrySet().fastIterator()
        for (entry in iterator) {
            val te = entry.value
            val bukkit = te.bukkitEntity
            val handle = HANDLE_GETTER.getHandle(bukkit)
            if (!VALID_TESTER.isValid(handle)) {
                // The entity has been removed from the world
                if (processInvalid(entry.intKey, te)) iterator.remove()
                continue
            }
            if (LEVEL_GETTER.level(handle) !== level) {
                // Entity is not on same world anymore
                if (processFarEntity(entry.intKey, te, false)) iterator.remove()
                continue
            }
            val other = handle.position()
            val xzDist = square(pos.x - other.x) + square(pos.z - other.z)
            if (xzDist > maxSqrDist) {
                // Entity is out of player visible distance
                if (processFarEntity(entry.intKey, te, true)) iterator.remove()
                continue
            }

            when (shouldHide(handle, xzDist + square(pos.y - other.y))) {
                HideState.HIDE -> if (!te.hidden) processReverse(te)
                HideState.SHOW -> if (te.hidden) processReverse(te)
                HideState.SKIP -> {}
            }
        }
    }

    protected open fun postUpdate() { }

    protected open fun processReverse(trackedEntity: TrackedEntity) {
        if (!trackedEntity.hidden) {
            player.hideEntity(plugin, trackedEntity.bukkitEntity)
            trackedEntity.hidden = true
        } else {
            player.showEntity(plugin, trackedEntity.bukkitEntity)
            trackedEntity.hidden = false
        }
    }

    protected abstract fun processFarEntity(key: Int, trackedEntity: TrackedEntity, attemptTrack: Boolean): Boolean
    protected abstract fun processInvalid(key: Int, trackedEntity: TrackedEntity): Boolean

    open fun shutdown() {
        listener.unregister()
        try {
            player.syncTick {
                task?.cancel()
                task = null
                if (!MinecraftServer.getServer().isRunning) {
                    // Do not call showEntity once the server is stopping,
                    // Throws NPE on Folia
                    return@syncTick trackedEntities.clear()
                }
                for (te in trackedEntities.values) {
                    if (te.hidden && VALID_TESTER.isValid(te.bukkitEntity)) {
                        VISIBILITY_HANDLER.showEntity(player, te.bukkitEntity, plugin)
                    }
                }
                trackedEntities.clear()
            }
        } catch (e: IllegalStateException) {
            core.err("Failed to restore state for player ${player.name}, offline?", e)
        }
    }

    protected abstract fun scheduleTick()

    data class TrackedEntity(
        @JvmField val bukkitEntity: Entity,
        @JvmField var hidden: Boolean = false,
    )

    inner class TrackListener: Listener {
        @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
        fun onTrackEntity(e: PlayerTrackEntityEvent) {
            if (e.player !== player) return
            if (e.entity is Player) return // Do not hide players, while this removes them from tab list

            val entityId = e.entity.entityId
            if (trackedEntities.containsKey(entityId)) return
            val hidden = shouldHideDefault(e.entity)
            if (hidden) {
                player.hideEntity(plugin, e.entity)
                e.isCancelled = true
            }
            trackedEntities.put(entityId, TrackedEntity(e.entity, hidden))
        }
    }

    enum class HideState {
        HIDE,
        SHOW,
        SKIP,
    }

    abstract class SyncTick(player: Player, plugin: Plugin) : PlayerEntityVisibilityProcessor(player, plugin) {

        abstract val updateIntervalTicks: Long

        override fun processFarEntity(key: Int, trackedEntity: TrackedEntity, attemptTrack: Boolean): Boolean {
            if (trackedEntity.hidden) {
                if (attemptTrack) {
                    VISIBILITY_HANDLER.showEntity(player, trackedEntity.bukkitEntity, plugin)
                } else {
                    VISIBILITY_HANDLER.forceShowEntity(player, trackedEntity.bukkitEntity, plugin)
                }
            }
            return true
        }

        override fun processInvalid(key: Int, trackedEntity: TrackedEntity): Boolean {
            return true
        }

        override fun scheduleTick() {
            task = player.delayedTick(updateIntervalTicks) {
                tick()
                scheduleTick()
            } ?: error("Failed to schedule update task for player ${player.name}")
        }

    }

    abstract class OffTick(player: Player, plugin: Plugin) : PlayerEntityVisibilityProcessor(player, plugin) {

        protected val invalid = IntArrayList()
        protected val tickFar = ArrayList<TrackedEntity>()
        protected val tickReverse = ArrayList<TrackedEntity>()
        private var errUpdates = 0

        override fun processReverse(trackedEntity: TrackedEntity) {
            tickReverse.add(trackedEntity)
        }

        override fun processFarEntity(key: Int, trackedEntity: TrackedEntity, attemptTrack: Boolean): Boolean {
            if (trackedEntity.hidden) tickFar.add(trackedEntity)
            invalid.add(key)
            return false
        }

        override fun processInvalid(key: Int, trackedEntity: TrackedEntity): Boolean {
            invalid.add(key)
            return false
        }

        override fun update() {
            try {
                super.update()
                errUpdates = 0
            } catch (e: RuntimeException) {
                if (e is ArrayIndexOutOfBoundsException || e is NullPointerException) {
                    // Possibly CME. While we are iterating the map off-tick, player tracked another entity on tick thread.
                    // This would break anything based on the current impl, so I guess we can ignore it.
                    if (++errUpdates >= 4) {
                        plugin.logger.log(Level.SEVERE, "Failed to update player ${player.name} several times in a row: ", e)
                        errUpdates = 0
                    }
                    return
                }
                throw e
            }
        }

        override fun postUpdate() {
            if (invalid.isEmpty && tickFar.isEmpty() && tickReverse.isEmpty()) {
                // Nothing to update
                return
            }
            val invalid = invalid.toIntArray()
            val tickFar = tickFar.toArray()
            val tickReverse = tickReverse.toArray()
            this.invalid.clear()
            this.tickFar.clear()
            this.tickReverse.clear()
            task = player.onTick {
                if (task == null) return@onTick // This processor has been shutdown

                for (entityId in invalid) trackedEntities.remove(entityId)
                for (trackedEntity in tickFar) {
                    trackedEntity as TrackedEntity
                    VISIBILITY_HANDLER.showEntity(player, trackedEntity.bukkitEntity, plugin)
                }
                for (trackedEntity in tickReverse) {
                    trackedEntity as TrackedEntity
                    // Check tick thread again, some movement may happen during this 0-50ms delay.
                    // If not on same tick thread, this trackedEntity would likely be removed on next update.
                    if (trackedEntity.bukkitEntity.checkTickThread()) {
                        super.processReverse(trackedEntity)
                    }
                }
            }
        }

    }

    companion object {
        private val VISIBILITY_HANDLER = versioned<PlayerEntityVisibilityHandler>()
        private val VALID_TESTER = versioned<EntityValidTester>()
        @JvmField val HANDLE_GETTER = versioned<EntityHandleGetter>()
        private val LEVEL_GETTER = versioned<EntityLevelGetter>()

        @Suppress("NOTHING_TO_INLINE") // Performance important
        inline fun Entity.eid(): Int {
            return HANDLE_GETTER.getHandle(this).id // Bypass folia thread check
        }
    }

}