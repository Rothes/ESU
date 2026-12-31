package io.github.rothes.esu.bukkit.util.extension

import org.bukkit.Bukkit
import org.bukkit.event.Cancellable
import org.bukkit.event.Event

fun Event.fireEvent(): Boolean { // Event.callEvent is not a spigot api
    Bukkit.getPluginManager().callEvent(this)
    return this !is Cancellable || !this.isCancelled
}