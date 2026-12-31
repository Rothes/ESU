package io.github.rothes.esu.bukkit.util.version.adapter.v26_1_2__folia

import ca.spottedleaf.concurrentutil.scheduler.Scheduler
import io.github.rothes.esu.bukkit.util.version.adapter.TickThreadAdapter
import io.github.rothes.esu.core.util.ReflectionUtils.getter
import io.papermc.paper.threadedregions.TickRegionScheduler
import io.papermc.paper.threadedregions.TickRegions
import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.entity.Entity

object TickThreadAdapterFoliaImpl : TickThreadAdapter {

    private val SCHEDULER_FIELD = TickRegionScheduler::class.java.getField("scheduler").getter

    override fun isOwnedByCurrentRegion(entity: Entity): Boolean = Bukkit.isOwnedByCurrentRegion(entity)
    override fun isOwnedByCurrentRegion(location: Location): Boolean = Bukkit.isOwnedByCurrentRegion(location)

    override fun getAliveRegionThreads(): List<Thread> {
        val scheduler = SCHEDULER_FIELD.invokeExact(TickRegions.getScheduler()) as Scheduler
        return scheduler.aliveThreads.toList()
    }

}