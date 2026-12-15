plugins {
    `relocate-sources`
    `esu-publishing`
}

projectLicense {
    license = Project_license_applier_gradle.LicenseType.LGPL
}

repositories {
    mavenLocal()
    mavenCentral()

    maven("https://repo.codemc.org/repository/maven-public/")
}

dependencies {
}

relocateSources {
    relocate("net.kyori")
    relocate("net.kyori.adventure", "adventure")
}

esuPublishing {
    artifactIdOverride = "esu-velocity-lib"
    useShadow = true
}
