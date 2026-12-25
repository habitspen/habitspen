package com.habitspen.buildlogic

/**
 * Kover line and branch coverage floors by module (02b §3.8 G7, stage-a.md §2.6).
 *
 * Floors only rise. Add each module's row in the slice that creates it.
 */
object CoverageFloors {

    /**
     * Minimum covered line and branch percentages required for a module.
     */
    data class Floor(
        val linePercent: Int,
        val branchPercent: Int,
    )

    private val FLOORS: Map<String, Floor> = mapOf(
        ":core:model" to Floor(linePercent = 90, branchPercent = 85),
        ":core:domain" to Floor(linePercent = 90, branchPercent = 85),
        ":core:database" to Floor(linePercent = 80, branchPercent = 70),
        ":core:importer" to Floor(linePercent = 90, branchPercent = 85),
        ":core:sync-protocol" to Floor(linePercent = 90, branchPercent = 85),
        ":core:network" to Floor(linePercent = 85, branchPercent = 75),
        ":core:data" to Floor(linePercent = 80, branchPercent = 70),
        ":core:reminders" to Floor(linePercent = 80, branchPercent = 70),
        // Without `DeviceAuthenticator`, which needs a person (stage-d.md §2).
        ":core:security" to Floor(linePercent = 80, branchPercent = 70),
    )

    /**
     * Returns the coverage floor for [modulePath], or null if this module does not yet have one.
     */
    fun floorFor(modulePath: String): Floor? = FLOORS[modulePath]
}
