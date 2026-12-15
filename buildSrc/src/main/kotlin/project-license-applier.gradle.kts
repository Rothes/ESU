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

import dev.yumi.gradle.licenser.api.rule.HeaderRule
import org.gradle.api.provider.Property

plugins {
    id("dev.yumi.gradle.licenser")
}

enum class LicenseType {
    LGPL, GPL
}

interface ProjectLicenseExtension {
    val license: Property<LicenseType>
}

val extension = project.extensions.create<ProjectLicenseExtension>("projectLicense")

afterEvaluate {
    val license = extension.license.orNull ?: LicenseType.GPL

    val type = when (license) {
        LicenseType.LGPL -> "GNU Lesser General Public License"
        LicenseType.GPL  -> "GNU General Public License"
    }
    license {
        rule(HeaderRule.parse("LICENSE", """
            This file is part of ESU - https://github.com/Rothes/ESU
            Copyright (C) 2026 Rothes & contributors
        
            ESU is free software: you can redistribute it and/or modify it
            under the terms of the $type as
            published by the Free Software Foundation, either version 3 of
            the License, or (at your option) any later version.
            
            ESU is distributed in the hope that it will be useful, but
            WITHOUT ANY WARRANTY; without even the implied warranty of
            MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
            See the $type for more details.
            
            You should have received a copy of the ${type.removeSuffix(" License")}
            License along with ESU. If not, see <https://www.gnu.org/licenses/>.
        """.trimIndent().lines()))

        include("**/*.java")
        include("**/*.kt")
    }
}
