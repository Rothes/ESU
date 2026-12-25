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

package io.github.rothes.esu.bukkit.module.chatantispam.user

import com.google.gson.annotations.SerializedName
import io.github.rothes.esu.bukkit.module.ChatAntiSpamModule.config
import io.github.rothes.esu.core.util.CollectionUtils.removeWhile
import io.github.rothes.esu.core.util.extension.DurationExt.compareTo
import io.github.rothes.esu.core.util.extension.DurationExt.valuePositive
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write
import kotlin.math.min

data class SpamData(
    @SerializedName("t")
    private var muteUntil: Long = -1,
    @SerializedName("m")
    private var muteMultiplier: Double = 1.0,
    /**
     * Sent messages.
     */
    @SerializedName("rc")
    private val records: ArrayDeque<MessageRecord> = ArrayDeque(),
    @SerializedName("sc")
    private val scores: ArrayDeque<SpamScore> = ArrayDeque(),
    /**
     * Other player names tried to whisper.
     */
    @SerializedName("wt")
    private val whisperTargets: ArrayDeque<WhisperTarget> = ArrayDeque(),
    /**
     * All timestamps that the user tried to send a message, whatever filtered.
     */
    @SerializedName("rq")
    private val requests: ArrayDeque<Long> = ArrayDeque(),
    /**
     * All timestamps that the message filtered sent.
     */
    @SerializedName("ft")
    private val filtered: ArrayDeque<Long> = ArrayDeque(),
) {


    @Transient var lastAccess: Long = -1

    @Transient private val consecutiveUnfiltered: AtomicInteger = AtomicInteger(0)
    @Transient private val lock = ReentrantReadWriteLock()

    fun muteUntil(): Long = lock.read { muteUntil }
    fun muteMultiplier(): Double = lock.read { muteMultiplier }

    fun records(): List<MessageRecord> = lock.read { records.toList() }
    fun addRecord(record: MessageRecord) {
        lock.write { records.sizedAdd(config.expireSize.messageRecord, record) }
    }
    fun nonExpiredRecords(now: Long, afkTime: Long): Int {
        var i = 0
        val config = config.expireTime.messageRecord
        lock.read {
            for ((_, time) in records.asReversed()) {
                if (config.expired(now - time, afkTime)) {
                    break
                }
                i++
            }
            return i
        }
    }

    fun scores(): List<SpamScore> = lock.read { scores.toList() }
    fun addScore(score: SpamScore) {
        lock.write { scores.sizedAdd(config.expireSize.score, score) }
    }

    fun whisperTargets(): List<WhisperTarget> = lock.read { whisperTargets.toList() }
    fun addWhisperTarget(whisperTarget: WhisperTarget) {
        lock.write { whisperTargets.sizedAdd(config.expireSize.whisperTarget, whisperTarget) }
    }
    fun whisperTargetsSize(): Int = lock.read { whisperTargets.size }

    fun requests(): List<Long> = lock.read { requests.toList() }
    fun addRequest(time: Long) {
        lock.write { requests.sizedAdd(config.expireSize.chatRequest, time) }
    }

    fun filtered(): List<Long> = lock.read { filtered.toList() }
    fun filteredSize(): Int = lock.read { filtered.size }
    fun addFiltered(time: Long) {
        lock.write { filtered.sizedAdd(config.expireSize.filtered, time) }
    }

    fun onUnfiltered() {
        lock.write {
            if (config.consecutiveUnfilteredThreshold > 0 && filtered.isNotEmpty()) {
                if (consecutiveUnfiltered.addAndGet(1) >= config.consecutiveUnfilteredThreshold) {
                    filtered.removeFirst()
                    consecutiveUnfiltered.set(0)
                }
            }
        }
    }

    fun onFiltered() {
        consecutiveUnfiltered.set(0)
    }

    fun mute(): Long {
        val now = System.currentTimeMillis()
        lock.write {
            val oldMuteUntil = muteUntil()
            val oldMuteMultiplier = muteMultiplier()

            val newMultiplier = with(config.muteHandler.muteDurationMultiplier) {
                if (now - oldMuteUntil <= doubleInterval)
                    min(oldMuteMultiplier * multiplier, multiplierMax)
                else if (now - oldMuteUntil <= resetInterval)
                    min(oldMuteMultiplier             , multiplierMax)
                else 1.0
            }
            val currMute = if (oldMuteUntil > now) oldMuteUntil - now else 0
            val newMute = (now + config.muteHandler.baseMuteDuration.toMillis() * newMultiplier).toLong()
            muteMultiplier = newMultiplier
            muteUntil = newMute
            lastAccess = newMute
            val muteDuration = newMute - now
            if (config.muteHandler.keepMessageRecords) {
                // We don't want it to keep forever if someone is getting muted while already muted
                records.forEach { it.time = it.time + muteDuration - currMute }
            }
            if (config.muteHandler.keepScores) {
                scores.forEach { it.time = it.time + muteDuration - currMute }
            }
            return muteDuration
        }
    }

    fun purge(afkTime: Long): SpamData {
        val expireTime = config.expireTime
        val now = System.currentTimeMillis()
        lock.write {
            var rm = records.size - expireTime.recordsMinKeep.coerceAtLeast(0)

            records.removeWhile { rm-- > 0 && expireTime.messageRecord.expired(now - it.time, afkTime) }
            if (expireTime.whisperTarget.valuePositive)
                whisperTargets.removeIf { now - it.lastTime > expireTime.whisperTarget.toMillis() }
            if (expireTime.chatRequest.valuePositive)
                requests.removeWhile { now - it > expireTime.chatRequest.toMillis() }
            if (expireTime.filtered.valuePositive)
                filtered.removeWhile { now - it > expireTime.filtered.toMillis() }
            if (expireTime.score > 0)
                scores.removeWhile { now - it.time > expireTime.score }
            return this
        }
    }

    private fun <T> ArrayDeque<T>.sizedAdd(fullOn: Int, obj: T): ArrayDeque<T> {
        if (size == fullOn) removeFirst()
        add(obj)
        return this
    }

    data class MessageRecord(
        @SerializedName("m")
        val message: String,
        @SerializedName("t")
        var time: Long,
    )

    data class SpamScore(
        @SerializedName("k")
        val type: String,
        @SerializedName("s")
        var score: Double,
        @SerializedName("t")
        var time: Long
    )

    data class WhisperTarget(
        @SerializedName("p")
        val player: String,
        @SerializedName("t")
        var lastTime: Long,
    )
}