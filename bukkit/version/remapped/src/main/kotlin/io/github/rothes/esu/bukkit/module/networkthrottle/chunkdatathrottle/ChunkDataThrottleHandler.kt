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

package io.github.rothes.esu.bukkit.module.networkthrottle.chunkdatathrottle

import com.github.retrooper.packetevents.PacketEvents
import com.github.retrooper.packetevents.event.PacketListenerAbstract
import com.github.retrooper.packetevents.event.PacketListenerPriority
import com.github.retrooper.packetevents.event.PacketReceiveEvent
import com.github.retrooper.packetevents.event.PacketSendEvent
import com.github.retrooper.packetevents.protocol.packettype.PacketType
import com.github.retrooper.packetevents.protocol.player.DiggingAction
import com.github.retrooper.packetevents.protocol.world.chunk.impl.v_1_18.Chunk_v1_18
import com.github.retrooper.packetevents.protocol.world.chunk.palette.GlobalPalette
import com.github.retrooper.packetevents.protocol.world.chunk.palette.ListPalette
import com.github.retrooper.packetevents.protocol.world.chunk.palette.MapPalette
import com.github.retrooper.packetevents.protocol.world.chunk.palette.SingletonPalette
import com.github.retrooper.packetevents.util.Vector3i
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerDigging
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerBlockChange
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerChunkData
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDamageEvent
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerMultiBlockChange
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerUnloadChunk
import com.google.common.primitives.Ints
import io.github.rothes.esu.bukkit.core
import io.github.rothes.esu.bukkit.event.BlockStateRegistryChangedEvent
import io.github.rothes.esu.bukkit.module.networkthrottle.chunkdatathrottle.ChunkDataThrottleHandler.SectionGetter.Companion.container
import io.github.rothes.esu.bukkit.user.ConsoleUser
import io.github.rothes.esu.bukkit.util.CoordinateUtils
import io.github.rothes.esu.bukkit.util.CoordinateUtils.chunkPos
import io.github.rothes.esu.bukkit.util.CoordinateUtils.getChunkKey
import io.github.rothes.esu.bukkit.util.ServerInfo
import io.github.rothes.esu.bukkit.util.extension.register
import io.github.rothes.esu.bukkit.util.extension.unregister
import io.github.rothes.esu.bukkit.util.version.VersionedInstance.versioned
import io.github.rothes.esu.bukkit.util.version.adapter.PlayerAdapter.Companion.chunkSent
import io.github.rothes.esu.bukkit.util.version.adapter.PlayerAdapter.Companion.connected
import io.github.rothes.esu.bukkit.util.version.adapter.nms.BlockOccludeTester
import io.github.rothes.esu.bukkit.util.version.adapter.nms.PalettedContainerReader
import io.github.rothes.esu.bukkit.util.version.adapter.nms.entity.EntityLevelGetter
import io.github.rothes.esu.bukkit.util.version.adapter.nms.level.ChunkSender
import io.github.rothes.esu.core.command.annotation.ShortPerm
import io.github.rothes.esu.core.configuration.LoadedConfiguration
import io.github.rothes.esu.core.configuration.meta.Comment
import io.github.rothes.esu.core.configuration.serializer.MapSerializer.DefaultedLinkedHashMap
import io.github.rothes.esu.core.module.CommonFeature
import io.github.rothes.esu.core.user.User
import io.github.rothes.esu.core.util.UnsafeUtils.usObjAccessor
import io.github.rothes.esu.core.util.extension.forEachInt
import io.github.rothes.esu.core.util.extension.readUuid
import io.github.rothes.esu.core.util.extension.writeUuid
import io.github.rothes.esu.lib.configurate.ConfigurationNode
import io.github.rothes.esu.lib.configurate.objectmapping.meta.PostProcess
import it.unimi.dsi.fastutil.ints.IntArrayList
import it.unimi.dsi.fastutil.longs.Long2ObjectMap
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap
import it.unimi.dsi.fastutil.objects.Reference2ByteOpenHashMap
import kotlinx.io.Buffer
import kotlinx.io.asSource
import kotlinx.io.buffered
import kotlinx.io.readByteArray
import net.jpountz.lz4.LZ4Factory
import net.minecraft.core.BlockPos
import net.minecraft.core.SectionPos
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.chunk.LevelChunkSection
import net.minecraft.world.level.chunk.PalettedContainer
import net.minecraft.world.level.chunk.SingleValuePalette
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.World.Environment
import org.bukkit.craftbukkit.entity.CraftPlayer
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerMoveEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.incendo.cloud.annotations.Command
import java.io.ByteArrayInputStream
import java.nio.file.StandardOpenOption
import java.util.*
import java.util.concurrent.ConcurrentHashMap
import kotlin.experimental.and
import kotlin.experimental.or
import kotlin.io.path.copyTo
import kotlin.io.path.fileSize
import kotlin.io.path.nameWithoutExtension
import kotlin.io.path.outputStream
import kotlin.math.abs
import kotlin.math.pow
import kotlin.time.Duration.Companion.nanoseconds
import com.github.retrooper.packetevents.protocol.world.chunk.storage.BitStorage as PEBitStorage

object ChunkDataThrottleHandler: CommonFeature<ChunkDataThrottleHandler.HandlerConfig, Unit>() {

    override val name: String = "ChunkHandler"

    val counter: Counter = Counter()

    data class Counter(
        var minimalChunks: Long = 0,
        var resentChunks: Long = 0,
        var resentBlocks: Long = 0,
    )

    private const val HOT_DATA_VERSION: Byte = 1

    // The block B is at center. if Y_MINUS, block at B's bottom is occluding .
    const val X_PLUS: Byte    = 0b00_00001
    const val X_MINUS: Byte   = 0b00_00010
    const val Z_PLUS: Byte    = 0b00_00100
    const val Z_MINUS: Byte   = 0b00_01000
    const val Y_MINUS: Byte   = 0b00_10000
    const val INVISIBLE: Byte = 0b00_11111

    const val X_LAVA: Byte    = 0b01_00000
    const val Z_LAVA: Byte    = 0b10_00000

    const val SECTION_BLOCKS = 16 * 16 * 16

    const val BV_VISIBLE: Byte = 0b0
    const val BV_INVISIBLE: Byte = 0b1
    const val BV_LAVA_COVERED: Byte = 0b1011 // Why this value? flowing-lava id is 11, also the bit on BV_UPPER_OCCLUDING is 1

    const val BV_UPPER_OCCLUDING: Byte = 0b10 // Visible, but the block on its top is occluding

    private var BLOCKS_VIEW_BS = Reference2ByteOpenHashMap<BlockState>(1)
    private var BLOCKS_VIEW = ByteArray(Block.BLOCK_STATE_REGISTRY.size())
    private var ITSELF = IntArray(BLOCKS_VIEW.size) { it }
    private val FULL_CHUNK = PlayerData.PlayerChunk(BitSet(0))

    private fun Boolean.toByte(): Byte = if (this) 1 else 0

    private val containerReader = versioned<PalettedContainerReader>()
    private val levelGetter = versioned<EntityLevelGetter>()
    private val chunkSender = versioned<ChunkSender>()
    private val playerData = ConcurrentHashMap<Player, PlayerData>()

    private var previousNonInvisible: Set<Block>? = null
    private var wasEnabled = false

    override fun onReload() {
        super.onReload()
        if (enabled) handleConfig()
    }

    override fun onEnable() {
        val firstEnable = !wasEnabled
        wasEnabled = true
        handleConfig()
        for (player in Bukkit.getOnlinePlayers()) {
            playerData.putIfAbsent(player, PlayerData())
        }
        HotDataHandler.onEnable()

        if (firstEnable) {
            PacketEvents.getAPI().eventManager.registerListener(PacketListener)
            BukkitListener.register()
        }
        registerCommands(object {
            @Command("esu networkThrottle chunkDataThrottle stats")
            @ShortPerm("chunkDataThrottle")
            fun chunkDataThrottleView(sender: User) {
                val (minimalChunks, resentChunks, resentBlocks) = counter
                sender.message("minimalChunks: $minimalChunks ; resentChunks: $resentChunks ; resentBlocks: $resentBlocks")
            }
        })
    }

    override fun onDisable() {
        super.onDisable()
        previousNonInvisible = null
    }

    override fun onTerminate() {
        super.onTerminate()
        if (!wasEnabled) return
        PacketEvents.getAPI().eventManager.unregisterListener(PacketListener)
        BukkitListener.unregister()

        HotDataHandler.onTerminate()
        // Clear these so we can save our memory
        playerData.values.forEach { it.throttledChunks.clear() }
        playerData.clear()
    }

    override fun configNode(base: LoadedConfiguration): LoadedConfiguration = base

    override fun preprocessConfig(configuration: LoadedConfiguration) {
        val node = configuration.node
        if (node.hasChild("threshold-to-resent-whole-chunk")
            && !node.hasChild("block-update") && !node.hasChild("chunk-handler") // Avoid modifying new schema
            ) {
            /* ESU 0.12.4 schema */
            ConsoleUser.info("Updating config schema from 0.12.4", prefix = "ChunkDataThrottleHandler")
            val to = node.node("chunk-handler")
            for ((key, value) in node.childrenMap()) {
                if (key != "enabled") {
                    to.node(value.key()).from(value)
                    node.removeChild(key)
                }
            }
        }
        if (node.hasChild("chunk-handler")) {
            /* ESU 0.15.0 schema */
            val handler = node.node("chunk-handler")
            ConsoleUser.info("Updating config schema from 0.15.0, creating old backup", prefix = "ChunkDataThrottleHandler")
            // Create backup
            val pth = configuration.path
            pth.copyTo(pth.parent.resolve("${pth.nameWithoutExtension}-old.yml"), true)
            // Migrate schema
            val bu = node.node("block-update")
            val ck = node.node("checks")
            with(handler) {
                fun ConfigurationNode.moveTo(node: ConfigurationNode) {
                    node.mergeFrom(this)
                    parent()!!.removeChild(key())
                }
                fun ConfigurationNode.moveTo(node: ConfigurationNode, key: String) {
                    node.node(key).set(raw())
                    parent()!!.removeChild(key())
                }
                node("threshold-to-resent-whole-chunk").moveTo(bu, "updates-to-resent-whole-chunk")
                node("update-distance").moveTo(bu)
                node("update-on-legal-interact-only").moveTo(bu)
                node("update-on-damage").moveTo(bu, "update-pos-on-non-entity-damage") // 0.15.1-dev
                node("update-on-teleport").moveTo(bu) // 0.15.1-dev

                node("minimal-height-invisible-check").moveTo(ck, "minimal-height")
                node("nether-roof-invisible-check").moveTo(ck, "nether-roof")
                node("detect-invisible-single-block").moveTo(ck, "invisible-single-block")
                node("detect-lava-pool").moveTo(ck, "lava-pool")
                moveTo(node)
            }
        }
    }

    private fun handleConfig() {
        // Verify configuration
        if (config.blockUpdate.updateDistance < 2)
            ConsoleUser.warn("Config update-distance is under 2, this will lead to problems!", prefix = "ChunkDataThrottle")
        // Build Cache
        val nonInvisibleNew = config.nonInvisibleBlocksOverrides
        if (previousNonInvisible != nonInvisibleNew) {
            buildBlocksViewCache()
        }
        previousNonInvisible = nonInvisibleNew
    }

    private fun buildBlocksViewCache() {
        val nonInvisible = config.nonInvisibleBlocksOverrides
        val occludeTester = versioned<BlockOccludeTester>()

        val size = Block.BLOCK_STATE_REGISTRY.size()
        val bs = Reference2ByteOpenHashMap<BlockState>(size)
        val id = ByteArray(size) { id ->
            val blockState = Block.BLOCK_STATE_REGISTRY.byId(id)!!
            val block = blockState.block
            val value =
                if (block == Blocks.LAVA) BV_LAVA_COVERED
                else if (nonInvisible.contains(block)) false.toByte()
                else occludeTester.isFullOcclude(blockState).toByte()
            bs.put(blockState, value)
            value
        }
        BLOCKS_VIEW_BS = bs
        BLOCKS_VIEW = id
        if (ITSELF.size != size) ITSELF = IntArray(size) { it }
    }

    private val Player.featureDataNullable
        get() = playerData[this]

    private val Player.featureData
        get() = playerData[this] ?: throw if (connected) PlayerDataNotFoundException(this) else SilentException()

    private val Player.throttledChunks
        get() = featureData.throttledChunks

    private fun handleChunkPacket(event: PacketSendEvent) {
        val wrapper = WrapperPlayServerChunkData(event)
        val player = event.getPlayer<Player>()
        val pd = playerData[player] ?: let {
            if (player.connected) core.warn("[ChunkDataThrottle] Failed to get player data ${player.name}.")
            return
        }
        val column = wrapper.column
        val chunkKey = getChunkKey(column.x, column.z)

        if (pd.throttledChunks.get(chunkKey) === FULL_CHUNK) {
            // This should be a full chunk to send
            pd.throttledChunks.remove(chunkKey)
            return
        }

        val config = config
        val nms = player.nms
        val level = levelGetter.level(nms)
        val minimalHeightInvisibleCheck = config.checks.minimalHeight
        val world = level.bukkit
        val randomBlockIds = config.antiXrayRandomBlockIds.getOrDefault(world.name)!!

        val sections = column.chunks
        pd.prepareArray(event.user.totalWorldHeight)
        val bvArr = pd.bvArr
        val invisible = pd.invisibleArr

        if (!minimalHeightInvisibleCheck) for (i in 0 until 16 * 16) bvArr[i] = Y_MINUS
        // Handle neighbor chunks starts
        handleNeighborChunk(bvArr, level, column.x + 1, column.z, 0x00, 0x10, +0x0f, X_PLUS,  X_LAVA)
        handleNeighborChunk(bvArr, level, column.x - 1, column.z, 0x0f, 0x10, -0x0f, X_MINUS, X_LAVA)
        handleNeighborChunk(bvArr, level, column.x, column.z + 1, 0x00, 0x01, +0xf0, Z_PLUS,  Z_LAVA)
        handleNeighborChunk(bvArr, level, column.x, column.z - 1, 0xf0, 0x01, -0xf0, Z_MINUS, Z_LAVA)
        // Handle neighbor chunks ends

        class SectionData(
            @JvmField
            val bits: Int,
            @JvmField
            val data: IntArray,
            @JvmField
            val states: IntArray,
        )
        // Don't cache SectionData to player DedicateMemory, there might be SinglePalettes,
        // which doesn't need to allocate anything. Cached arrays actually kills CPU cache.
        val sectionDataArr = Array<SectionData?>(sections.size) { null }
        var id = 0
        out@ for ((index, section) in sections.withIndex()) {
            section as Chunk_v1_18
            val palette = section.chunkData.palette
            if (palette is SingletonPalette) {
                // This section contains only one block type, and it's already the smallest way.
                if (palette.idToState(0).blocksView != BV_VISIBLE) {
                    if (index > 0) {
                        // Check if the surface on previous section is invisible
                        checkSurfaceInvisible(bvArr, invisible, id, palette.idToState(0).blocksView)
                    }
                    id += SECTION_BLOCKS
                    for (i in id until id + 16 * 16) bvArr[i] = bvArr[i] or Y_MINUS
                } else {
                    id += SECTION_BLOCKS
                }
            } else {
                // Read section data
                val storage = section.chunkData.storage
                val data = readBitsData(storage.data, storage.bitsPerEntry)
                val bits = storage.bitsPerEntry
                val states: IntArray
                val blockingArr: ByteArray
                when (palette) {
                    is ListPalette, is MapPalette -> {
                        states = IntArray(section.chunkData.palette.size()) { i ->
                            section.chunkData.palette.idToState(i)
                        }
                        blockingArr = ByteArray(states.size) { i -> states[i].blocksView }
                    }
                    is GlobalPalette              -> {
                        states = ITSELF
                        blockingArr = BLOCKS_VIEW
                    }
                    else         -> {
                        error("Unsupported packetevents palette type: ${palette::class.simpleName}")
                    }
                }
                // Handle section blocks
                for (i in 0 until SECTION_BLOCKS) {
                    when (blockingArr[data[i]]) {
                        BV_INVISIBLE    -> {
                            addNearby(bvArr, id)
                            // Make sure it's not out of bounds, while we are processing bedrock layer
                            if (id >= 0x100) {
                                // Check if previous block is complete invisible
                                val previous = id - 0x100
                                invisible[previous] = if (bvArr[previous] and INVISIBLE == INVISIBLE) BV_INVISIBLE else BV_UPPER_OCCLUDING
                            }
                        }
                        BV_LAVA_COVERED -> {
                            if (id >= 0x100) {
                                invisible[id - 0x100] = BV_LAVA_COVERED
                            }
                        }
                    }
                    id++
                }
                sectionDataArr[index] = SectionData(bits, data, states)
            }
        }
        var pending: IntArrayList? = null
        if (config.checks.invisibleSingleBlock) {
            pending = IntArrayList()
            id = invisible.size - (16 * 16 - 1)
            while (--id >= 16 * 16) {
                if (invisible[id] != BV_INVISIBLE) continue // Center block is invisible
                // Surrounded blocks are visible and upper block occluding
                if (invisible[id - 0x100] == BV_INVISIBLE) continue // Could be BV_LAVA_COVERED and BV_VISIBLE, due to center block
                if (invisible[id + 0x100] and BV_UPPER_OCCLUDING != BV_UPPER_OCCLUDING) continue
                val x = id and 0xf
                val z = id shr 4 and 0xf
                if (x != 0  && invisible[id - 0x001] and BV_UPPER_OCCLUDING != BV_UPPER_OCCLUDING) continue
                if (x != 15 && invisible[id + 0x001] and BV_UPPER_OCCLUDING != BV_UPPER_OCCLUDING) continue
                if (z != 0  && invisible[id - 0x010] and BV_UPPER_OCCLUDING != BV_UPPER_OCCLUDING) continue
                if (z != 15 && invisible[id + 0x010] and BV_UPPER_OCCLUDING != BV_UPPER_OCCLUDING) continue
                // It's the case.
                addNearby(bvArr, id)
                invisible[id - 0x100] = BV_UPPER_OCCLUDING
                // Use pending, there might be piled single-block
                pending.add(id - 0x100)
                pending.add(id + 0x100)
                if (x != 0 ) pending.add(id - 0x001)
                if (x != 15) pending.add(id + 0x001)
                if (z != 0 ) pending.add(id - 0x010)
                if (z != 15) pending.add(id + 0x010)
            }
            pending.forEachInt { i ->
                if (bvArr[i] and INVISIBLE == INVISIBLE) {
                    invisible[i] = BV_INVISIBLE
                }
            }
        }
        if (config.checks.lavaPool) {
            if (pending == null) {
                pending = IntArrayList()
            } else {
                pending.clear()
            }
            id = -1
            while (++id < invisible.size) {
                if (invisible[id] != BV_LAVA_COVERED) continue
                val int = id
                val x = int and 0xf
                val z = int shr 4 and 0xf
                fun checkBlock(id: Int, b: Byte) {
                    if (invisible[id] == BV_LAVA_COVERED) {
                        bvArr[id] = bvArr[id] or b
                    }
                }
                fun checkEdge(id: Int, check: Byte, set: Byte) {
                    // it and upper block should both be lava-covered
                    if (bvArr[id] and check == check && bvArr[id + 0x100] and check == check) {
                        bvArr[id] = bvArr[id] or set
                    }
                }
                if (x != 0 ) checkBlock(id - 0x001, X_PLUS ) else checkEdge(id, X_LAVA, X_MINUS)
                if (x != 15) checkBlock(id + 0x001, X_MINUS) else checkEdge(id, X_LAVA, X_PLUS )
                if (z != 0 ) checkBlock(id - 0x010, Z_PLUS ) else checkEdge(id, Z_LAVA, Z_MINUS)
                if (z != 15) checkBlock(id + 0x010, Z_MINUS) else checkEdge(id, Z_LAVA, Z_PLUS )
                checkBlock(id + 0x100, Y_MINUS)
                pending.add(int)
            }
            pending.forEachInt { i ->
                if (bvArr[i] and INVISIBLE == INVISIBLE) {
                    invisible[i] = BV_INVISIBLE
                }
            }
        }
        if (!config.checks.netherRoof && world.environment == Environment.NETHER) {
            // We could do the same thing to the top section,
            // but it never happens in vanilla generated chunks,
            // so, no.
            checkSurfaceInvisible(bvArr, invisible, 0x1000 * 8, BV_INVISIBLE)
        }

        id = 0
        section@ for ((index, section) in sections.withIndex()) {
            section as Chunk_v1_18
            val sectionData = sectionDataArr[index]
            // Check if this section is SingleValuePalette
            if (sectionData == null) {
                // Check bottom
                for (i in id until id + 16 * 16) {
                    if (invisible[i] != BV_INVISIBLE) {
                        id += SECTION_BLOCKS
                        continue@section
                    }
                }
                // Check roof
                for (i in id + 16 * 16 * 15 until id + 16 * 16 * 16) {
                    if (invisible[i] != BV_INVISIBLE) {
                        id += SECTION_BLOCKS
                        continue@section
                    }
                }
                val newState = randomBlockIds.random()
                // detectSameStateUpdate
                if (section.chunkData.palette.idToState(0) == newState)
                    invisible.fill(BV_VISIBLE, id, id + SECTION_BLOCKS)
                section.chunkData.palette = SingletonPalette(newState)
                id += SECTION_BLOCKS
                continue
            }
            // Check if all blocks are invisible, if so, convert section to SingleValuePalette
            var allInvisible = true
            for (i in id until id + SECTION_BLOCKS) {
                if (invisible[i] != BV_INVISIBLE) {
                    allInvisible = false
                    break
                }
            }
            if (allInvisible) {
                val newState = randomBlockIds.random()
                // detectSameStateUpdate
                for (i in 0 until SECTION_BLOCKS) {
                    if (sectionData.states[sectionData.data[i]] == newState) {
                        invisible[id] = BV_VISIBLE
                    }
                    id++
                }
                section.chunkData.palette = SingletonPalette(newState)
                continue
            }
            // It's not a fully invisible section. Do what we can do to help with compression.
            val bits: Int // The new palette bits.
            val unchangedMapId: Int // The palette id which mapped BlockState is not changed.
            val remappedStateIndex: IntArray // Value is the new index of original palette id.
            if (sectionData.bits <= 8) { // If bits higher than 8, Minecraft uses Configuration.Global
                // Rebuild palette mapping
                val frequency = ShortArray(sectionData.states.size)
                for (i in 0 until SECTION_BLOCKS) {
                    if (invisible[id++] != BV_INVISIBLE)
                        frequency[sectionData.data[i]]++
                }

                val empty = frequency.count { it == 0.toShort() } // The amount we don't need to put into the new mapping
                if (frequency.size - empty == 1) {
                    // Only contains 1 block type, we can convert it into SingletonPalette
                    section.chunkData.palette =
                        SingletonPalette(sectionData.states[frequency.indexOfFirst { it != 0.toShort() }])
                    continue
                }

                id -= SECTION_BLOCKS // Rollback for the loop below

                val freqId = IntArray(frequency.size) { it }.sortedByDescending { frequency[it] }.toIntArray()
                remappedStateIndex = IntArray(frequency.size)
                for (i in 0 until remappedStateIndex.size) {
                    val oldStateIndex = freqId[i]
                    remappedStateIndex[oldStateIndex] = i
                }

                bits = (32 - (frequency.size - empty - 1).countLeadingZeroBits())
                    .coerceAtLeast(4) // Vanilla forces at least 4
                val remapped =
                    if (config.enhancedAntiXray && (
                                // Check if we can add a block type without adding bits used.
                                frequency.size - empty - 1 and (1 shl bits - 1) ==
                                        frequency.size - empty     and (1 shl bits - 1) ||
                                        frequency.size - empty + 1 <= (1 shl 4))
                    ) {
                        unchangedMapId = randomBlockIds.random() // The first index stores the random block.
                        // Move all to next index. 0 index is our random block.
                        for ((i, v) in remappedStateIndex.withIndex()) {
                            remappedStateIndex[i] = v + 1
                        }
                        IntArray(frequency.size - empty + 1) { i ->
                            if (i == 0) unchangedMapId
                            else sectionData.states[remappedStateIndex.indexOf(i)]
                        }
                    } else {
                        unchangedMapId = remappedStateIndex.indexOf(0)
                        IntArray(frequency.size - empty) { i -> sectionData.states[remappedStateIndex.indexOf(i)] }
                    }

                section.chunkData.palette = ListPalette(bits, remapped)
            } else {
                // It's a GlobalPalette.
                // TODO: After removing the invisible blocks, it may fit in a list/map palette. We cannot lower bits of Global palette due to client uses a fixed globalPaletteBitsInMemory
                bits = sectionData.bits
                remappedStateIndex = ITSELF
                unchangedMapId = 0
            }
            val valuesPerLong = 64 / bits
            val longs = (SECTION_BLOCKS + valuesPerLong - 1) / valuesPerLong
            val new = LongArray(longs)

            val maxShift = bits * valuesPerLong
            var cellIndex = 0
            var shift = 0
            var l = 0L
            for (i in 0 until SECTION_BLOCKS) {
                val mapId = sectionData.data[i]
                when (invisible[id]) {
                    BV_INVISIBLE -> {
                        // detectSameStateUpdate
                        if (unchangedMapId == mapId) {
                            invisible[id] = BV_VISIBLE
                        }
                    }
                    else -> l = l or (remappedStateIndex[mapId].toLong() shl shift)
                }
                id++

                shift += bits
                if (shift == maxShift) {
                    shift = 0
                    new[cellIndex++] = l
                    l = 0
                }
            }
            if (l != 0L) {
                new[cellIndex] = l
            }

            section.chunkData.storage = PEBitStorage(bits, SECTION_BLOCKS, new)
        }

        counter.minimalChunks++
        pd.throttledChunks.put(chunkKey, PlayerData.PlayerChunk(BitSet.valueOf(invisible.toLongArray())))
    }

    private fun handleNeighborChunk(blocking: ByteArray, level: ServerLevel, chunkX: Int, chunkZ: Int,
                                    bid: Int, bidStep: Int, arrOffset: Int, arrValue: Byte, lavaValue: Byte) {
        val chunk = level.getChunkIfLoaded(chunkX, chunkZ) ?: return

        val indexLoop = 0x100 - bidStep * 16
        var blockId = bid
        for (section in chunk.sections) {
            val states = section.container
            val palette = containerReader.getPalette(states)
            if (palette is SingleValuePalette<BlockState>) {
                if (palette.valueFor(0).blocksView != BV_VISIBLE) {
                    val or = when (palette.valueFor(0).blocksView) {
                        BV_INVISIBLE    -> arrValue
                        BV_LAVA_COVERED -> lavaValue
                        else            -> throw AssertionError()
                    }
                    for (y in 0 until 16) {
                        for (j in 0 until 16) {
                            val index = blockId + arrOffset
                            blocking[index] = blocking[index] or or
                            blockId += bidStep
                        }
                        blockId += indexLoop
                    }
                } else {
                    blockId += SECTION_BLOCKS
                }
            } else {
                val storage = containerReader.getStorage(states)
                val blockingArr = if (palette !is net.minecraft.world.level.chunk.GlobalPalette<BlockState>) {
                    ByteArray(palette.size + 1).apply {
                        // We add one size for safe, cuz this is not thread-safe,
                        // Players might place extra blocks to the chunk during the process below (storage.get())
                        for (i in 0 until palette.size)
                            this[i] = palette.valueFor(i).blocksView
                    }
                } else {
                    BLOCKS_VIEW
                }

                for (y in 0 until 16) {
                    for (j in 0 until 16) {
                        val get = blockingArr[storage.get(blockId and 0xfff)]
                        if (get == BV_INVISIBLE || get == BV_LAVA_COVERED) {
                            val index = blockId + arrOffset
                            blocking[index] = blocking[index] or arrValue
                        }
                        blockId += bidStep
                    }
                    blockId += indexLoop
                }
            }
        }
    }

    private fun checkSurfaceInvisible(bvArr: ByteArray, invisible: ByteArray, id: Int, setTo: Byte) {
        for (i in id - 1 downTo id - 0x101) {
            if (bvArr[i] and INVISIBLE == INVISIBLE) {
                invisible[i] = setTo
            }
        }
    }

    private fun addNearby(blocking: ByteArray, id: Int) {
        val x = id and 0xf
        val z = id shr 4 and 0xf
        var index = id + 0x100
        blocking[index] = blocking[index] or Y_MINUS
        if (x != 0 ) { index = id - 0x001; blocking[index] = blocking[index] or X_PLUS }
        if (x != 15) { index = id + 0x001; blocking[index] = blocking[index] or X_MINUS }
        if (z != 0 ) { index = id - 0x010; blocking[index] = blocking[index] or Z_PLUS }
        if (z != 15) { index = id + 0x010; blocking[index] = blocking[index] or Z_MINUS }
    }

    private fun ByteArray.toLongArray(): LongArray {
        val count = size shr 6
        val arr = LongArray(count)

        var i = 0
        for (j in 0 until count) {
            var l = 0L
            for (k in 0 until Long.SIZE_BITS) {
                if (this[i++] == BV_INVISIBLE)
                    l = l or (0b1L shl k)
            }
            arr[j] = l
        }
        return arr
    }

    private fun updatePlayerPos(player: Player) {
        // PLAYER_POSITION_AND_LOOK may send by other plugin before PlayerJoinEvent,
        // In this case, a null PlayerData is returned
        val data = player.featureDataNullable ?: return
        val loc = player.location
        checkBlockUpdate(player, loc.blockX, loc.blockY, loc.blockZ, data, loc.world.minHeight)
        checkBlockUpdate(player, loc.blockX, loc.blockY + 1, loc.blockZ, data, loc.world.minHeight)
    }

    private fun checkBlockUpdate(player: Player, blockPos: BlockPos, data: PlayerData = player.featureData, minHeight: Int = player.world.minHeight) {
        return checkBlockUpdate(player, blockPos.x, blockPos.y, blockPos.z, data, minHeight)
    }

    private fun checkBlockUpdate(player: Player, blockLocation: Vector3i, data: PlayerData = player.featureData, minHeight: Int = player.world.minHeight) {
        return checkBlockUpdate(player, blockLocation.x, blockLocation.y, blockLocation.z, data, minHeight)
    }

    private fun checkBlockUpdate(player: Player, x: Int, y: Int, z: Int, data: PlayerData = player.featureData, minHeight: Int = player.world.minHeight) {
        val throttledChunks = data.throttledChunks

        val fullUpdateThreshold = config.blockUpdate.updatesToResentWholeChunk
        val updateDistance = config.blockUpdate.updateDistance

        val groups = buildList {
            for (i in -updateDistance..updateDistance)
                for (j in -updateDistance + abs(i) .. updateDistance - abs(i))
                    for (k in -updateDistance + abs(i) + abs(j) .. updateDistance - abs(i) - abs(j))
                        add(BlockPos(x + i, y + j, z + k))
        }.groupBy {
            getChunkKey(it.x shr 4, it.z shr 4)
        }

        val nms = player.nms
        val level = levelGetter.level(nms)

        for ((chunkKey, blocks) in groups) {
            checkChunkBlockUpdate(player, nms, level, fullUpdateThreshold, throttledChunks, chunkKey, blocks, minHeight)
        }
    }

    private fun checkChunkBlockUpdate(player: Player, nms: ServerPlayer, level: ServerLevel, fullUpdateThreshold: Int,
                                      throttledChunks: Long2ObjectMap<PlayerData.PlayerChunk>, chunkKey: Long, blocks: List<BlockPos>, minHeight: Int) {
        val playerChunk = throttledChunks.get(chunkKey)
        if (playerChunk == null || playerChunk === FULL_CHUNK) return

        val invisible = playerChunk.invisible
        val updates = blocks.filter { blockPos ->
            val bid = CoordinateUtils.getBlockChunkKey(blockPos.x, blockPos.y - minHeight, blockPos.z)
            invisible.safeGet(bid).also { if (it) invisible[bid] = false }
        }
        if (updates.isEmpty()) return

        val (chunkX, chunkZ) = chunkKey.chunkPos
        val chunk = level.getChunkIfLoaded(chunkX, chunkZ) ?: return // I don't think it ever returns null

        val groupBy = updates.groupBy {
            SectionPos.of(it)
        }
        if (groupBy.isEmpty()) return

        val pdData = playerData[player]!!
        val user = PacketEvents.getAPI().playerManager.getUser(player)!!
        pdData.updating = true
        try {
            for ((section, blocks) in groupBy) {
                val wrapper = if (blocks.size > 1)
                    WrapperPlayServerMultiBlockChange(
                        Vector3i(section.x, section.y, section.z), true, blocks.map {
                            WrapperPlayServerMultiBlockChange.EncodedBlock(
                                chunk.getBlockState(it).id, it.x and 0xf, it.y and 0xf, it.z and 0xf
                            )
                        }.toTypedArray()
                    )
                else
                    blocks.first().let {
                        WrapperPlayServerBlockChange(
                            Vector3i(it.x, it.y, it.z), chunk.getBlockState(it).id
                        )
                    }
                user.sendPacket(wrapper)
            }

            playerChunk.updatedBlocks += updates.size
            counter.resentBlocks += updates.size
        } finally {
            pdData.updating = false
        }

        // Check if it's necessary to send a full chunk after updating nearby blocks.
        // Sending a full chunk may make player falling down stuck for a short moment,
        // cuz it's slow to build a packet.
        // But if it's following by a block update packet it's unnoticeable.
        if (fullUpdateThreshold >= 0 && playerChunk.updatedBlocks >= fullUpdateThreshold) {
            try {
                throttledChunks.put(chunkKey, FULL_CHUNK)
                chunkSender.sendChunkSafely(nms, level, chunk)
                counter.resentChunks++
            } catch (e: Exception) {
                throttledChunks.put(chunkKey, playerChunk)
                throw e
            }
            return
        }
    }

    private fun BitSet.safeGet(index: Int) = if (index in 0 until size()) get(index) else false

    private val Level.bukkit
        get() = this.world

    private val Player.nms: ServerPlayer
        get() = (this as CraftPlayer).handle

    private inline val BlockState.id
        get() = Block.BLOCK_STATE_REGISTRY.getId(this)

    private inline val Int.blocksView: Byte
        get() = BLOCKS_VIEW[this]

    private inline val BlockState.blocksView: Byte
        get() = BLOCKS_VIEW_BS.getByte(this)

    fun readBitsData(data: LongArray, bits: Int): IntArray {
        val mask = (1L shl bits) - 1L
        val valuesPerLong = 64 / bits

        var cellIndex = 0
        var l = 0L
        var read = valuesPerLong - 1

        val array = IntArray(SECTION_BLOCKS)

        for (i in 0 until SECTION_BLOCKS) {
            if (++read == valuesPerLong) {
                l = data[cellIndex++]
                read = 0
            }
            array[i] = (l and mask).toInt()
            l = l shr bits
        }
        return array
    }

    private object BukkitListener : Listener {

        @EventHandler(priority = EventPriority.LOWEST)
        fun onJoin(e: PlayerJoinEvent) {
            playerData.putIfAbsent(e.player, PlayerData())
        }

        @EventHandler
        fun onQuit(e: PlayerQuitEvent) {
            playerData.remove(e.player)?.throttledChunks?.clear()
        }

        @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
        fun onMove(e: PlayerMoveEvent) {
            if (!config.checks.lavaPool)
                return
            val player = e.player.nms
            val level = levelGetter.level(player)
            // Need to use chunk.getBlockState on Folia
            val chunk = level.getChunkIfLoaded(player.blockPosition()) ?: return
            val pos = listOf(player.blockPosition(), player.blockPosition().offset(0, 1, 0), player.blockPosition().offset(0, -1, 0))
            if (pos.any { chunk.getBlockState(it).bukkitMaterial == Material.LAVA }) {
                checkBlockUpdate(player.bukkitEntity, player.blockPosition())
            }
        }

        @EventHandler
        fun onRegistryChange(e: BlockStateRegistryChangedEvent) {
            buildBlocksViewCache()
        }

    }

    private object PacketListener: PacketListenerAbstract(PacketListenerPriority.HIGHEST) {

        override fun onPacketReceive(event: PacketReceiveEvent) {
            if (event.isCancelled) return
            when (event.packetType) {
                PacketType.Play.Client.PLAYER_DIGGING -> {
                    val wrapper = WrapperPlayClientPlayerDigging(event)
                    if (wrapper.action == DiggingAction.START_DIGGING) {
                        val player = event.getPlayer<Player>()
                        val pos = wrapper.blockPosition
                        if (config.blockUpdate.updateOnLegalInteractOnly) {
                            val eye = player.eyeLocation
                            val dist = (eye.x - pos.x).pow(2) + (eye.y - pos.y).pow(2) + (eye.z - pos.z).pow(2)
                            if (dist > 6.0 * 6.0) {
                                return
                            }
                        }
                        checkBlockUpdate(player, wrapper.blockPosition)
                    }
                }
            }
        }

        override fun onPacketSend(event: PacketSendEvent) {
            if (event.isCancelled) return
            try {
                fun shouldSkip(): Boolean {
                    return playerData[event.getPlayer()]?.updating ?: true // If no data means we haven't proceeded any chunk
                }
                fun checkPosUpdate(entityId: Int) {
                    val player = event.getPlayer<Player>()
                    if (entityId == player.entityId)
                        updatePlayerPos(player)
                }

                when (event.packetType) {
                    PacketType.Play.Server.UNLOAD_CHUNK       -> {
                        val wrapper = WrapperPlayServerUnloadChunk(event)
                        event.getPlayer<Player>().throttledChunks.remove(getChunkKey(wrapper.chunkX, wrapper.chunkZ))
                    }

                    PacketType.Play.Server.DAMAGE_EVENT -> {
                        if (!config.blockUpdate.updatePosOnNonEntityDamage) return
                        val wrapper = WrapperPlayServerDamageEvent(event)
                        if (wrapper.sourceCauseId != 0) return // Skip packets due to entities
                        checkPosUpdate(wrapper.entityId)
                    }

                    PacketType.Play.Server.PLAYER_POSITION_AND_LOOK -> {
                        if (!config.blockUpdate.updatePosOnTeleport) return
                        updatePlayerPos(event.getPlayer())
                    }

                    PacketType.Play.Server.MULTI_BLOCK_CHANGE -> {
                        if (shouldSkip()) return
                        val wrapper = WrapperPlayServerMultiBlockChange(event)
                        val player = event.getPlayer<Player>()
                        val world = player.world
                        val minHeight = world.minHeight
                        for (block in wrapper.blocks) {
                            if (block.blockId.blocksView == BV_INVISIBLE) {
                                // Only check update if blocks get broken or transformed to non-blocksView
                                continue
                            }
                            checkBlockUpdate(player, block.x, block.y, block.z, minHeight = minHeight)
                        }
                    }

                    PacketType.Play.Server.BLOCK_CHANGE       -> {
                        if (shouldSkip()) return
                        val wrapper = WrapperPlayServerBlockChange(event)
                        if (wrapper.blockId.blocksView == BV_INVISIBLE) {
                            // Only check update if blocks get broken or transformed to non-blocksView
                            return
                        }
                        checkBlockUpdate(event.getPlayer(), wrapper.blockPosition)
                    }

                    PacketType.Play.Server.CHUNK_DATA         -> {
                        if (!enabled) {
                            return
                        }
//                        val tm = System.nanoTime()
                        handleChunkPacket(event)
//                        val tim = System.nanoTime() - tm
//                        if (tim < 600_000) nanoTimes.add(tim)
//                        if (nanoTimes.size > 100) println("AVG: ${nanoTimes.takeLast(100).average()}")
//                        event.isCancelled = true
                    }
                }
            } catch (_: SilentException) {
                // Silent
            } catch (t: Throwable) {
                core.err("[ChunkDataThrottle] An exception occurred while processing packet", t)
            }
        }
//        private val nanoTimes = it.unimi.dsi.fastutil.longs.LongArrayList(1_000_000)
    }

    interface SectionGetter {

        fun getContainer(section: LevelChunkSection): PalettedContainer<BlockState>

        companion object {

            val instance = if (ServerInfo.isPaper) Paper else CB

            val LevelChunkSection.container: PalettedContainer<BlockState>
                get() = instance.getContainer(this)
        }

        private object CB: SectionGetter {

            // This field is private on Spigot
            private val getter = LevelChunkSection::class.java.declaredFields.first { it.type == PalettedContainer::class.java }.usObjAccessor

            override fun getContainer(section: LevelChunkSection): PalettedContainer<BlockState> {
                @Suppress("UNCHECKED_CAST")
                return getter[section] as PalettedContainer<BlockState>
            }

        }

        private object Paper: SectionGetter {

            override fun getContainer(section: LevelChunkSection): PalettedContainer<BlockState> {
                return section.states
            }

        }
    }

    private class PlayerData(
        @JvmField
        val throttledChunks: Long2ObjectMap<PlayerChunk> = Long2ObjectOpenHashMap(32, 0.4f),
        @JvmField
        var bvArr: ByteArray = ByteArray(0),
        @JvmField
        var invisibleArr: ByteArray = ByteArray(0),
        @JvmField
        var updating: Boolean = false
    ) {

        fun prepareArray(height: Int) {
            val size = height shl 8
            if (invisibleArr.size < size) {
                bvArr = ByteArray(size + 16 * 16)
                invisibleArr = ByteArray(size)
            } else {
                Arrays.fill(bvArr, 0)
                Arrays.fill(invisibleArr, 0)
            }
        }

        data class PlayerChunk(
            @JvmField
            val invisible: BitSet,
            @JvmField
            var updatedBlocks: Int = 0,
        )
    }

    private object HotDataHandler {

        private val hotDataFile
            get() = module.moduleFolder.resolve("minimalChunksData.tmp")

        fun onEnable() {
            try {
                val file = hotDataFile.toFile()
                if (file.exists()) {
                    val nanoTime = System.nanoTime()
                    val bytes = file.readBytes()
                    file.delete()
                    require(bytes[0] == HOT_DATA_VERSION) { "Different hot data version" }
                    val uncompressedSize = Ints.fromByteArray(bytes.copyOfRange(1, 5))

                    val src = ByteArrayInputStream(
                        LZ4Factory.fastestInstance().fastDecompressor().decompress(bytes, 5, uncompressedSize)
                    ).asSource().buffered()

                    with(src) {
                        val players = readInt()
                        repeat(players) {
                            val mapSize = readInt()
                            if (mapSize == 0) skip(16)
                            val player = Bukkit.getPlayer(readUuid())
                            if (player == null) {
                                for (j in 0 until mapSize) {
                                    readLong()
                                    repeat(readInt()) {
                                        readLong()
                                    }
                                }
                                return@repeat
                            }

                            val throttledChunks = player.throttledChunks
                            for (j in 0 until mapSize) {
                                val chunkKey = readLong()
                                val longArraySize = readInt()
                                if (!player.chunkSent(chunkKey)) {
                                    skip(longArraySize * 8L)
                                    continue
                                }
                                val longArray = LongArray(longArraySize) { readLong() }
                                throttledChunks.put(chunkKey, PlayerData.PlayerChunk(BitSet.valueOf(longArray)))
                            }
                        }
                    }
                    core.info("Loaded ChunkDataThrottle hotData in ${(System.nanoTime() - nanoTime).nanoseconds}")
                }
            } catch (e: Exception) {
                core.err("Failed to load hotData", e)
            }
        }

        fun onTerminate() {
            if (core.disabledHot) {
                val nanoTime = System.nanoTime()

                val filter = playerData.entries.filter { it.value.throttledChunks.isNotEmpty() }
                val buf = Buffer().apply {
                    writeInt(filter.size)
                    for ((player, data) in filter) {
                        val map = data.throttledChunks.long2ObjectEntrySet().filter { it.value !== FULL_CHUNK }
                        writeInt(map.size)
                        writeUuid(player.uniqueId)
                        if (map.isEmpty()) {
                            continue
                        }
                        for ((chunkKey, playerChunk) in map) {
                            writeLong(chunkKey)
                            val longs = playerChunk.invisible.toLongArray()
                            writeInt(longs.size)
                            for (long in longs) {
                                writeLong(long)
                            }
                        }
                    }
                }
                hotDataFile.outputStream(StandardOpenOption.CREATE).buffered().use {
                    val data = buf.readByteArray()
                    it.write(HOT_DATA_VERSION.toInt())
                    it.write(Ints.toByteArray(data.size))
                    it.write(LZ4Factory.fastestInstance().fastCompressor().compress(data))
                    it.flush()
                }
                hotDataFile.toFile().deleteOnExit()
                core.info("Saved ChunkDataThrottle hotData in ${(System.nanoTime() - nanoTime).nanoseconds}. Size ${hotDataFile.fileSize()}")
            }
        }
    }

    private class PlayerDataNotFoundException(player: Player) : NullPointerException("[ChunkDataThrottle] Failed to get player data ${player.name}.")
    private class SilentException : RuntimeException()

    data class HandlerConfig(
        val blockUpdate: BlockUpdate = BlockUpdate(),
        val checks: Checks = Checks(),
        @Comment("""
                This feature doesn't support running along with any other anti-xray plugins.
                You must use the anti-xray here we provide.
                
                We will send non-visible blocks to one of the random block in this list.
                If you don't like to anti-xray, you can set the list to 'bedrock'.
            """)
        val antiXrayRandomBlockList: DefaultedLinkedHashMap<String, MutableList<Block>> = DefaultedLinkedHashMap<String, MutableList<Block>>(
            mutableListOf(Blocks.BEDROCK)
        ).apply {
            put("world", buildList {
                val cavesUpdate = ServerInfo.mcVersion >= 17
                add(Blocks.COAL_ORE)
                if (cavesUpdate) add(Blocks.COPPER_ORE)
                addAll(listOf(Blocks.IRON_ORE, Blocks.GOLD_ORE,
                    Blocks.EMERALD_ORE, Blocks.DIAMOND_ORE, Blocks.REDSTONE_ORE, Blocks.LAPIS_ORE))

                if (cavesUpdate) addAll(listOf(Blocks.DEEPSLATE_COAL_ORE, Blocks.DEEPSLATE_COPPER_ORE,
                    Blocks.DEEPSLATE_IRON_ORE, Blocks.DEEPSLATE_GOLD_ORE, Blocks.DEEPSLATE_EMERALD_ORE,
                    Blocks.DEEPSLATE_DIAMOND_ORE, Blocks.DEEPSLATE_REDSTONE_ORE, Blocks.DEEPSLATE_LAPIS_ORE))
            }.toMutableList())
            put("world_nether", buildList {
                add(Blocks.NETHER_QUARTZ_ORE)
                if (ServerInfo.mcVersion >= 16) {
                    add(Blocks.NETHER_GOLD_ORE)
                    add(Blocks.ANCIENT_DEBRIS)
                }
            }.toMutableList())
            put("world_the_end", mutableListOf(Blocks.END_STONE))
        },
        @Comment("""
                If enabled, we add a extra block type to chunk section palettes for the random block.
                This will greatly enhance anti-xray capabilities while giving only few bytes of additional bandwidth.
                If disabled, the block counts most in the section will be chosen to display as hidden block.
            """)
        val enhancedAntiXray: Boolean = true,
        @Comment("""
                Put any blocks you don't want to hide, so they are ignored while processing.
                For example, you can add any ores to it, so there's no anti-xray effect.
                WARNING: This significantly reduces compression badly. Please make sure you really have to do this.
            """)
        val nonInvisibleBlocksOverrides: Set<Block> = setOf(),
    ) {

        data class BlockUpdate(
            @Comment("""
                Plugin will resent complete original chunk data if resent block amount exceeds this value.
                Set it to -1 will never resent chunk but keep updating nearby blocks, 
                 0 to always resent original chunks.
                Set this to a large value can prevent constantly sending block update packets.
                Original chunk is not with anti-xray functionality. It is recommended to leave this value -1 .
                """)
            val updatesToResentWholeChunk: Int = -1,
            @Comment("How many Manhattan distance of blocks to update from the center when necessary.")
            val updateDistance: Int = 2,
            @Comment("""
                We updates the clicked nearby blocks when a player digs a block immediately.
                If this is enabled, we will check if the block is in the interaction range
                 of the player with a rough calculation.
                """)
            val updateOnLegalInteractOnly: Boolean = true,
            @Comment("""
                Update player position when received non entity damage.
                In case of suffocation, etc. in hidden blocks.
            """)
            val updatePosOnNonEntityDamage: Boolean = true,
            val updatePosOnTeleport: Boolean = true,
        )

        data class Checks(
            @Comment("""
                The bedrock level(minimal height) is never visible unless you are in void.
                We would skip the check, and if you don't like it you can enable it.
            """)
            val minimalHeight: Boolean = false,
            @Comment("""
                Same with minimal-height but it's for nether roof. For out-of-the-box, it's true by default.
                It's highly recommend to set it to FALSE if you don't allow players to get above there.
            """)
            val netherRoof: Boolean = true,
            @Comment("""
                If a non-occluding block is surrounded by occluding blocks, the center block is invisible.
                But should we consider all surrounded blocks invisible to this block face?
                Unless the player joins the game with their eye in the non-occluding block,
                 they will never naturally see those surrounded blocks.
                This step takes extra ~0.02ms, so it's not enabled by default.
                Enable this could help with saving bandwidth in nether, as there's many single-block lava.
            """)
            val invisibleSingleBlock: Boolean = false,
            @Comment("""
                Detect lava pool, consider lava blocks which being covered invisible.
                This step takes extra ~0.03ms, so it's not enabled by default.
                It also requires ESU to detect nearby blocks everytime player moves.
                Enable this could help with saving bandwidth, especially in nether.
            """)
            val lavaPool: Boolean = false,
        )

        val antiXrayRandomBlockIds by lazy {
            with(antiXrayRandomBlockList) {
                DefaultedLinkedHashMap<String, IntArray>((default ?: listOf(Blocks.BEDROCK)).toIdArray())
                    .also { map ->
                        map.putAll(entries.map { it.key to it.value.toIdArray() })
                    }
            }
        }

        private fun List<Block>.toIdArray(): IntArray =
            this.map { Block.BLOCK_STATE_REGISTRY.getId(it.defaultBlockState()) }.toIntArray()

        @PostProcess
        private fun postProcess() {
            fun checkEmptyBlockList(key: String, list: MutableList<Block>) {
                if (list.isEmpty()) {
                    list.add(Blocks.BEDROCK)
                    core.warn("[ChunkDataThrottle] Anti-xray random block list of '$key' is empty! We have added bedrock to it.")
                }
            }
            antiXrayRandomBlockList.default?.let {
                checkEmptyBlockList("default", it)
            }
            antiXrayRandomBlockList.entries.toList().forEach {
                checkEmptyBlockList(it.key, it.value)
            }
        }
    }

}
