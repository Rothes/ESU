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

package io.github.rothes.esu.bukkit.module.chatantispam.check

import io.github.rothes.esu.bukkit.module.chatantispam.message.MessageRequest
import io.github.rothes.esu.bukkit.module.chatantispam.message.meta.WhisperMessage
import io.github.rothes.esu.bukkit.module.chatantispam.user.SpamData
import io.github.rothes.esu.core.configuration.data.MessageData.Companion.message

object WhisperTargets: Check("whisper-targets") {

    override val defaultBlockedMessage = "<ec>You are whispering too many players!".message

    override fun check(request: MessageRequest): CheckResult {
        val messageMeta = request.context
        if (messageMeta !is WhisperMessage)
            return CheckResult()

        val conf = config.whisperTargets

        val spamData = request.spamData
        val time = request.sendTime

        val receiver = messageMeta.receiver
        val whisperTargets = spamData.whisperTargets()
        val index = whisperTargets.indexOfFirst { it.player == receiver }
        if (index != -1) {
            if (conf.safeTargets > index && whisperTargets.size <= conf.safeTargetsMax) {
                whisperTargets[index].lastTime = time
                return CheckResult(endChecks = true, score = -1.0)
            } else if (spamData.muteUntil() <= time) {
                // Not muted
                if (index >= conf.maxTargets) {
                    notifyBlocked(request.user)
                    return CheckResult("wide msg", 0.25)
                }
                whisperTargets[index].lastTime = time
            }
        } else {
            spamData.addWhisperTarget(SpamData.WhisperTarget(receiver, time))
            val size = spamData.whisperTargetsSize()
            if (conf.safeTargets > size + 1) {
                return CheckResult(endChecks = true, score = -1.0)
            } else if (spamData.muteUntil() <= time) {
                if (size >= conf.maxTargets) {
                    notifyBlocked(request.user)
                    return CheckResult("wide msg", 0.25)
                }
            }
        }
        return CheckResult()
    }
}