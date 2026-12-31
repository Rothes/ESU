package io.github.rothes.esu.bukkit.util.version.adapter.v1

import io.github.rothes.esu.bukkit.util.version.adapter.TickThreadAdapter
import net.minecraft.server.MinecraftServer
import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.entity.Entity

object TickThreadAdapterCBImpl : TickThreadAdapter {

    override fun isOwnedByCurrentRegion(entity: Entity): Boolean = Bukkit.isPrimaryThread()
    override fun isOwnedByCurrentRegion(location: Location): Boolean = Bukkit.isPrimaryThread()

    override fun getAliveRegionThreads(): List<Thread> = @Suppress("DEPRECATION") listOf(MinecraftServer.getServer().serverThread)

}