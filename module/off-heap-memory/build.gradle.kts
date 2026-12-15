plugins {
    `multi-release-jar`
    `esu-publishing`
}

projectLicense {
    license = Project_license_applier_gradle.LicenseType.LGPL
}

multiReleaseJar {
    javaVersions.add(JavaVersion.VERSION_22)
}
