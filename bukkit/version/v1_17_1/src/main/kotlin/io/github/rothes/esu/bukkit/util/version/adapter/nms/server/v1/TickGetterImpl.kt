package io.github.rothes.esu.bukkit.util.version.adapter.nms.server.v1

import io.github.rothes.esu.bukkit.util.version.adapter.nms.server.TickGetter
import net.minecraft.server.MinecraftServer

object TickGetterImpl : TickGetter {

    override fun getCurrentServerTick(): Int {
        @Suppress("DEPRECATION")
        return MinecraftServer.getServer().tickCount // Bukkit.getCurrentTick() is Paper api
    }

}