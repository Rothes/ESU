rootProject.name = "ESU"

include("module")
include("module:off-heap-memory")

include("core")
include("core:core-lib")
include("common")

include("bukkit")
include("bukkit:bukkit-lib")
include("bukkit:bukkit-common")
include("bukkit:bukkit-api")
include("bukkit:version")
include("bukkit:version:remapped-api")
include("bukkit:version:remapped")
include("bukkit:version:v1_17_1")
include("bukkit:version:v1_18")
include("bukkit:version:v1_18_2")
include("bukkit:version:v1_19")
include("bukkit:version:v1_19_3")
include("bukkit:version:v1_20")
include("bukkit:version:v1_20_2")
include("bukkit:version:v1_20_4")
include("bukkit:version:v1_20_6") // dev bundle of 1.20.5 seems broken, use 1.20.6 hotfix
include("bukkit:version:v1_21")
include("bukkit:version:v1_21_1")
include("bukkit:version:v1_21_3")
include("bukkit:version:v1_21_6")
include("bukkit:version:v1_21_9")
include("bukkit:version:v1_21_11")
include("bukkit:version:v26_1_2", "bukkit:version:v26_2", "bukkit:version:v26_3", "bukkit:version:v26_4")

include("bukkit:version:v1_19_4__folia")
include("bukkit:version:v26_1_2__folia")

include("velocity")
include("velocity:dep-velocity")