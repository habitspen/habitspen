package com.habitspen.feature.settings.about

import com.habitspen.feature.settings.R

/** A licence, with its words as a file of the app. */
internal enum class LicenceText(val title: Int, val words: Int) {
    APACHE(R.string.licence_apache, R.raw.licence_apache_2),
    OFL(R.string.licence_ofl, R.raw.licence_ofl_1_1),
    PUBLIC_DOMAIN(R.string.licence_public_domain, R.raw.licence_sqlite),
}

/**
 * One thing Habits Pen is built with. [covers] are the beginnings of the `group:name` of every
 * library of this row that goes into the app; `LicencesTest` holds them against the build.
 */
internal class LicenceRow(val name: Int, val maker: Int, val licence: LicenceText, val covers: List<String>)

/** Everything on the phone that others made, by hand (choice C31). */
internal val licenceRows: List<LicenceRow> = listOf(
    LicenceRow(
        name = R.string.library_androidx,
        maker = R.string.maker_android,
        licence = LicenceText.APACHE,
        covers = listOf("androidx."),
    ),
    LicenceRow(
        name = R.string.library_kotlin,
        maker = R.string.maker_jetbrains,
        licence = LicenceText.APACHE,
        covers = listOf("org.jetbrains.kotlin:", "org.jetbrains:annotations"),
    ),
    LicenceRow(
        name = R.string.library_coroutines,
        maker = R.string.maker_jetbrains,
        licence = LicenceText.APACHE,
        covers = listOf("org.jetbrains.kotlinx:kotlinx-coroutines"),
    ),
    LicenceRow(
        name = R.string.library_serialization,
        maker = R.string.maker_jetbrains,
        licence = LicenceText.APACHE,
        covers = listOf("org.jetbrains.kotlinx:kotlinx-serialization"),
    ),
    // With Okio, which it is built on.
    LicenceRow(
        name = R.string.library_okhttp,
        maker = R.string.maker_square,
        licence = LicenceText.APACHE,
        covers = listOf("com.squareup.okhttp3:", "com.squareup.okio:"),
    ),
    LicenceRow(
        name = R.string.library_guava,
        maker = R.string.maker_google,
        licence = LicenceText.APACHE,
        covers = listOf("com.google.guava:"),
    ),
    LicenceRow(
        name = R.string.library_jspecify,
        maker = R.string.maker_jspecify,
        licence = LicenceText.APACHE,
        covers = listOf("org.jspecify:"),
    ),
    // SQLite comes inside AndroidX's bundled driver and brings no library of its own.
    LicenceRow(
        name = R.string.library_sqlite,
        maker = R.string.maker_sqlite,
        licence = LicenceText.PUBLIC_DOMAIN,
        covers = emptyList(),
    ),
    // The two type faces are files of the app.
    LicenceRow(
        name = R.string.library_fonts,
        maker = R.string.maker_fonts,
        licence = LicenceText.OFL,
        covers = emptyList(),
    ),
)
