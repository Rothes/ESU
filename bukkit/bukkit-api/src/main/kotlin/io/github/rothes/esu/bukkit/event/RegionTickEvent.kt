package io.github.rothes.esu.bukkit.event

import com.destroystokyo.paper.event.server.ServerTickEndEvent
import io.github.rothes.esu.bukkit.plugin
import io.github.rothes.esu.bukkit.util.extension.fireEvent
import io.github.rothes.esu.bukkit.util.version.VersionedInstance.versioned
import io.github.rothes.esu.bukkit.util.version.adapter.nms.server.TickGetter
import io.github.rothes.esu.core.util.extension.ClassUtils
import org.bukkit.Bukkit
import org.bukkit.event.Event
import org.bukkit.event.EventPriority
import org.bukkit.event.HandlerList
import org.bukkit.event.Listener

class RegionTickEvent(val tickNumber: Int): Event(false) {

    override fun getHandlers(): HandlerList = Companion.handlers

    companion object {

        private val handlers = HandlerList()

        init {
            if (ClassUtils.existsClass("com.destroystokyo.paper.event.server.ServerTickEndEvent")) {
                Bukkit.getPluginManager().registerEvent(
                    ServerTickEndEvent::class.java,
                    object : Listener {},
                    EventPriority.MONITOR,
                    { _, e ->
                        if (handlers.registeredListeners.isNotEmpty())
                            RegionTickEvent((e as ServerTickEndEvent).tickNumber).fireEvent()
                    },
                    plugin,
                )
            } else {
                val tickGetter = versioned<TickGetter>()
                Bukkit.getScheduler().runTaskTimer(plugin, Runnable {
                    if (handlers.registeredListeners.isNotEmpty())
                        RegionTickEvent(tickGetter.getCurrentServerTick()).fireEvent()
                }, 1, 1)
            }
        }

        @JvmStatic fun getHandlerList(): HandlerList = handlers
    }

}