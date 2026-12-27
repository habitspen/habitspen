package com.habitspen.buildlogic

/**
 * Computes Android versionCode from semantic versionName (ADR 0001 rule 3).
 *
 * Formula: major * 1_000_000 + minor * 10_000 + patch * 100 + target
 * where target 0 = phone, 1 = watch, 2..9 reserved.
 */
object VersionCode {
    private val VERSION_REGEX = Regex("""^(\d+)\.(\d+)\.(\d+)$""")
    private const val MAJOR_MULTIPLIER = 1_000_000
    private const val MINOR_MULTIPLIER = 10_000
    private const val PATCH_MULTIPLIER = 100
    private const val MAX_MINOR_OR_PATCH = 99
    private const val MAX_TARGET = 9
    private const val PLAY_MAX_VERSION_CODE = 2_100_000_000

    fun compute(
        versionName: String,
        target: Int = 0,
        minAcceptedCode: Int = 44,
    ): Int {
        require(target in 0..MAX_TARGET) {
            "Target must be in 0..$MAX_TARGET, got $target"
        }
        val match = VERSION_REGEX.matchEntire(versionName.trim())
            ?: throw IllegalArgumentException("Version name must be major.minor.patch, got '$versionName'")
        val major = match.groupValues[1].toInt()
        val minor = match.groupValues[2].toInt()
        val patch = match.groupValues[3].toInt()
        require(minor in 0..MAX_MINOR_OR_PATCH) {
            "Minor version must be in 0..$MAX_MINOR_OR_PATCH, got $minor"
        }
        require(patch in 0..MAX_MINOR_OR_PATCH) {
            "Patch version must be in 0..$MAX_MINOR_OR_PATCH, got $patch"
        }
        val codeLong = major.toLong() * MAJOR_MULTIPLIER +
            minor.toLong() * MINOR_MULTIPLIER +
            patch.toLong() * PATCH_MULTIPLIER +
            target.toLong()
        require(codeLong <= PLAY_MAX_VERSION_CODE) {
            "Computed versionCode $codeLong exceeds Play limit $PLAY_MAX_VERSION_CODE"
        }
        val code = codeLong.toInt()
        require(code > minAcceptedCode) {
            "Computed versionCode $code for '$versionName' must exceed last Play versionCode $minAcceptedCode"
        }
        return code
    }
}
