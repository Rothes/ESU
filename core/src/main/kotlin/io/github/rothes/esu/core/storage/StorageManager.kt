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

package io.github.rothes.esu.core.storage

import com.google.common.cache.CacheBuilder
import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import io.github.rothes.esu.core.EsuCore
import io.github.rothes.esu.core.config.EsuConfig
import io.github.rothes.esu.core.coroutine.IOScope
import io.github.rothes.esu.core.storage.StorageManager.UsersTable.colorScheme
import io.github.rothes.esu.core.storage.StorageManager.UsersTable.dbId
import io.github.rothes.esu.core.storage.StorageManager.UsersTable.language
import io.github.rothes.esu.core.storage.StorageManager.UsersTable.name
import io.github.rothes.esu.core.storage.StorageManager.UsersTable.tableName
import io.github.rothes.esu.core.storage.StorageManager.UsersTable.uuid
import io.github.rothes.esu.core.user.ConsoleConst
import io.github.rothes.esu.core.user.User
import io.github.rothes.esu.core.user.UserManager
import kotlinx.coroutines.launch
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.java.javaUUID
import org.jetbrains.exposed.v1.exceptions.ExposedSQLException
import org.jetbrains.exposed.v1.jdbc.*
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import java.sql.SQLIntegrityConstraintViolationException
import java.util.*
import java.util.concurrent.TimeUnit

object StorageManager {

    private val datasource = HikariDataSource(HikariConfig().apply {
        poolName = "ESU-HikariPool"
        driverClassName = EsuConfig.get().database.driverClassName
        jdbcUrl         = EsuConfig.get().database.url
        username        = EsuConfig.get().database.username
        password        = EsuConfig.get().database.password
    })
    val database: Database = try {
        Database.connect(datasource)
    } catch (e: Exception) {
        throw RuntimeException("Failed to connect to database", e)
    }

    private val userDataCache = CacheBuilder.newBuilder().expireAfterAccess(4, TimeUnit.HOURS).build<Int, UserData>()

    object MetaTable : Table("metadata") {
        val key = varchar("key", 32)
        val value = text("value")

        override val primaryKey = PrimaryKey(key)
    }

    object UsersTable : Table("users") {
        val dbId = integer("id").autoIncrement()
        val uuid = javaUUID("uuid").uniqueIndex("uk_uuid")
        val name = varchar("name", 16, "utf8mb3_bin").nullable().uniqueIndex("uk_name")
        val language = varchar("language", 12, "utf8mb3_general_ci").nullable()
        val colorScheme = varchar("color_scheme", 32, "utf8mb3_general_ci").nullable()

        override val primaryKey: PrimaryKey = PrimaryKey(dbId)
    }

    init {
        transaction(database) {
            SchemaUtils.create(MetaTable)
            // <editor-fold desc="TableUpgrader">
            UsersTable.upgrader({
                exec("ALTER TABLE `$tableName` RENAME TO `${tableName}_old`")
                val oldTable = object : Table("users_old") {
                    val dbId = integer("id").autoIncrement()
                    val uuid = varchar("uuid", 36).uniqueIndex()
                    val name = varchar("name", 16).nullable().uniqueIndex()
                    val language = varchar("language", 12).nullable()
                    val colorScheme = varchar("color_scheme", 32).nullable()
                }
                SchemaUtils.create(UsersTable)
                UsersTable.batchInsert(oldTable.selectAll()) { data ->
                    this[dbId] = data[oldTable.dbId]
                    this[uuid] = UUID.fromString(data[oldTable.uuid])
                    this[name] = data[oldTable.name]
                    this[language] = data[oldTable.language]
                    this[colorScheme] = data[oldTable.colorScheme]
                }
                SchemaUtils.drop(oldTable)
            }, {
                exec("ALTER TABLE `$tableName` DROP INDEX `users_uuid_unique`")
                exec("ALTER TABLE `$tableName` DROP INDEX `users_name_unique`")
                exec("ALTER TABLE `$tableName` ADD UNIQUE INDEX `uk_uuid` (uuid)")
                exec("ALTER TABLE `$tableName` ADD UNIQUE INDEX `uk_name` (name)")
            }, {
                exec("ALTER TABLE `$tableName` MODIFY COLUMN `name` VARCHAR(16) COLLATE utf8mb3_bin")
            })
            // </editor-fold>
            SchemaUtils.create(UsersTable)
            UsersTable.insertIgnore {
                it[dbId] = ConsoleConst.DATABASE_ID
                it[uuid] = ConsoleConst.UUID
                it[name] = ConsoleConst.NAME
            }
        }
    }

    fun getUuid(userId: Int): UUID {
        return getUserData(userId).uuid
    }

    fun getName(userId: Int): String? {
        val data = getUserData(userId)
        return data.name ?: UserManager.instance.getCache(data.uuid)?.nameUnsafe
    }

    fun getUserData(userId: Int): UserData {
        return userDataCache.asMap().computeIfAbsent(userId) {
            with(UsersTable) {
                transaction(database) {
                    select(uuid, name, language, colorScheme).where(dbId eq userId).singleOrNull()?.let {
                        UserData(userId, it[uuid], it[name], it[language], it[colorScheme])
                    }
                }
            }
        }
    }

    fun getUserData(where: UUID, initName: String? = null): UserData {
        return with(UsersTable) {
            transaction(database) {
                select(dbId, name, language, colorScheme).where(uuid eq where).singleOrNull()?.let {
                    UserData(it[dbId], where, it[name],  it[language], it[colorScheme])
                } ?: let {
                    val id = try {
                        insert { it[uuid] = where; it[name] = initName }[dbId]
                    } catch (e: ExposedSQLException) {
                        if (e.cause is SQLIntegrityConstraintViolationException && initName != null) {
                            EsuCore.instance.err("Failed to create user $initName ($where): " + e.message)
                            if (!clearUserDataName(initName)) throw e
                            insert { it[uuid] = where; it[name] = initName }[dbId]
                        } else {
                            throw e
                        }
                    }
                    UserData(id, where, initName, null, null)
                }
            }
        }
    }

    fun getUserDataByName(where: String): UserData? {
        return with(UsersTable) {
            transaction(database) {
                select(uuid, dbId, language, colorScheme).where(name eq where).singleOrNull()?.let {
                    UserData(it[dbId], it[uuid], where, it[language], it[colorScheme])
                }
            }
        }
    }

    fun getConsoleUserData(): UserData {
        return readUserData(ConsoleConst.DATABASE_ID)
    }

    fun loadUserDataCache(userId: Int) {
        userDataCache.put(userId, readUserData(userId))
    }

    fun loadUserDataCache(users: Iterable<Int>) {
        val map = userDataCache.asMap()
        transaction(database) {
            with(UsersTable) {
                select(dbId, uuid, name, language, colorScheme)
                    .where { dbId inList users }
                    .map {
                        val data = UserData(it[dbId], it[uuid], it[name], it[language], it[colorScheme])
                        map[data.dbId] = data
                    }
            }
        }
    }

    private fun readUserData(userId: Int): UserData {
        return transaction(database) {
            with(UsersTable) {
                select(uuid, name, language, colorScheme)
                    .where { dbId eq userId }
                    .single()
                    .let {
                        UserData(userId, it[uuid], it[name], it[language], it[colorScheme])
                    }
            }
        }
    }

    fun updateUserNow(user: User) {
        if (!needsUpdate(user)) return
        transaction(database) {
            try {
                doUpdateUser(user)
            } catch (e: ExposedSQLException) {
                if (e.cause is SQLIntegrityConstraintViolationException) {
                    EsuCore.instance.err("Failed to update user ${user.dbId} data ${user.nameUnsafe} (${user.uuid}): " + e.message)
                    user.nameUnsafe?.let { dbName ->
                        if (clearUserDataName(dbName)) {
                            doUpdateUser(user)
                            EsuCore.instance.warn("Re-attached name ${user.nameUnsafe} to user ${user.dbId}")
                        }
                    }
                } else {
                    throw e
                }
            }
        }
    }

    fun updateUserAsync(user: User) {
        if (!needsUpdate(user)) return
        IOScope.launch {
            updateUserNow(user)
        }
    }

    private fun doUpdateUser(user: User) {
        with(UsersTable) {
            update({ dbId eq user.dbId }) {
                it[name] = user.nameUnsafe
                it[language] = user.languageUnsafe
                it[colorScheme] = user.colorSchemeUnsafe
            }
        }
        user.dbDirty = false
    }

    private fun needsUpdate(user: User): Boolean {
        return user.dbDirty || user.nameUnsafe != null && user.nameUnsafe != user.dbName
    }

    private fun clearUserDataName(where: String): Boolean {
        val get = getUserDataByName(where)
        if (get != null) {
            EsuCore.instance.warn("Set null name to db user ${get.dbId}: ${get.name} (${get.uuid})")
            with(UsersTable) {
                update({ dbId eq get.dbId }) {
                    it[name] = null
                }
            }
            return true
        }
        return false
    }

    fun shutdown() {
        datasource.close()
        TransactionManager.closeAndUnregister(database)
    }

    data class UserData(
        val dbId: Int,
        val uuid: UUID,
        val name: String?,
        val language: String?,
        val colorScheme: String?,
    )

    fun Table.upgrader(vararg upgradeHandlers: () -> Unit) {
        TableUpgrader(this, *upgradeHandlers)
    }

    class TableUpgrader(
        table: Table,
        vararg upgradeHandlers: () -> Unit,
    ) {
        init {
            val tableName = table.tableName
            val tbKey = "tbv_$tableName"

            val version = upgradeHandlers.size + 1

            var currentVer = 1
            if (SchemaUtils.listTables().map { it.substringAfter('.') }.any { it.equals(tableName, true)}) {
                currentVer = MetaTable.select(MetaTable.value).where(MetaTable.key eq tbKey)
                    .singleOrNull()?.let { it[MetaTable.value].toInt() } ?: 1
                while (currentVer < version) {
                    EsuCore.instance.info("Upgrading schema of db table $tableName to $currentVer")
                    try {
                        upgradeHandlers[currentVer - 1]()
                    } catch (e: Exception) {
                        EsuCore.instance.err("Failed to upgrade schema of db table $tableName to $currentVer, ignoring: ${e.message ?: e.toString()}")
                        break
                    }
                    currentVer++
                }
            } else {
                currentVer = version
            }
            MetaTable.upsert {
                it[key] = tbKey
                it[value] = currentVer.toString()
            }
        }
    }

}