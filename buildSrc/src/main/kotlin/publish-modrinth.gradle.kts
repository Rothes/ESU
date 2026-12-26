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

import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar.Companion.shadowJar
import com.google.gson.FieldNamingPolicy
import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.reflect.TypeToken
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

plugins {
    id("com.modrinth.minotaur")
}

project.modrinth {
    val finalVersionName = finalVersionName
    val changelog = if (isRelease) {
        "Changelog pending, please wait a moment..."
    } else {
        fun Commit.toline(): String {
            val markdownParsed = message.replace("\n", "\\\n") // Markdown new line
            return "[$hashShort](https://github.com/Rothes/ESU/commit/$hashShort): $markdownParsed"
        }

        val commits = System.getenv("PREVIOUS_COMMIT")
            ?.takeUnless { it.isBlank() || it.all { char -> char == '0' } }
            ?.let { baseCommit -> rootProject.logSinceCommit(baseCommit).asReversed() }
            ?.ifEmpty { null }
            ?: listOf(rootProject.lastCommit)

        commits.joinToString("\n\n") { commit -> commit.toline() }
    }
    val versionName = "ESU-${project.name} $finalVersionName"

    token.set(System.getenv("MODRINTH_TOKEN"))
    projectId.set("ESU")
    this.versionNumber.set(finalVersionName)
    this.versionName.set(versionName)
    this.changelog.set(changelog)
    versionType.set(if (isRelease) "release" else "alpha")
    gameVersions = listOf(
        "26.4", "26.4.1",
        "26.3",
        "26.2",
        "26.1", "26.1.1", "26.1.2",
        "1.21", "1.21.1", "1.21.2", "1.21.3", "1.21.4", "1.21.5", "1.21.6", "1.21.7", "1.21.8", "1.21.9", "1.21.10", "1.21.11",
        "1.20", "1.20.1", "1.20.2", "1.20.3", "1.20.4", "1.20.5", "1.20.6",
        "1.19.4",
        "1.18.2",
        "1.17.1",
    )
    uploadFile.set(tasks.shadowJar)
}

tasks.register("editChangelog") {
    doLast {
        val versionNumber = System.getenv("GIT_TAG") ?: finalVersionName
        val client = OkHttpClient.Builder().build()
        val response = client.newCall(
            Request.Builder().addHeader("Content-Type", "application/json")
                .url("https://api.modrinth.com/v2/project/esu/version").get().build()
        ).execute().use { it.body!!.string() }

        val token = System.getenv("MODRINTH_TOKEN") ?: error("No token set")
        val changelog = System.getenv("CHANGELOG_CONTENT") ?: error("No changelog set")
        val json = JsonObject().apply {
            addProperty("changelog", changelog)
        }.toString()
        val body = json.toRequestBody("application/json".toMediaType())
        val versions = GsonBuilder().setFieldNamingPolicy(FieldNamingPolicy.LOWER_CASE_WITH_UNDERSCORES).create()
            .fromJson<List<Version>>(response, object : TypeToken<List<Version>>() {}.type)
            .filter { it.versionNumber == versionNumber && it.name == "ESU-${project.name} $versionNumber" }
        for (version in versions) {
            client.newCall(
                Request.Builder().addHeader("Content-Type", "application/json").addHeader("Authorization", token)
                    .url("https://api.modrinth.com/v2/version/${version.id}").patch(body).build()
            ).execute().use { response ->
                if (!response.isSuccessful) {
                    error("Failed to modify version ${version.id}: ${response.body?.string()}")
                } else {
                    println("Successfully updated version ${version.id}")
                }
            }
        }
    }
}

data class Version(
    val id: String,
    val versionNumber: String,
    val name: String,
)