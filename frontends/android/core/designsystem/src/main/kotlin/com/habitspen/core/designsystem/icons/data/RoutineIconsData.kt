// Taken over from the Flutter app (hp_icons.dart, 4.1.2). IconShapesTest compares it with flutter-answers/icons.json.
package com.habitspen.core.designsystem.icons.data

import com.habitspen.core.designsystem.icons.HpIconCatalogEntry
import com.habitspen.core.designsystem.icons.HpIconName
import com.habitspen.core.designsystem.icons.HpIconPart
import com.habitspen.core.designsystem.icons.HpIconRole
import com.habitspen.core.model.IconKey

internal val routineOnlyIconsData: Map<HpIconName, List<HpIconPart>> = mapOf(
    HpIconName("clock") to listOf(
        HpIconPart.Circle(cx = 12f, cy = 12f, radius = 8.5f, role = HpIconRole.F),
        HpIconPart.Path(d = "M12 7.5V12"),
        HpIconPart.Path(d = "m12 12 3 2", role = HpIconRole.OS),
    ),
)

/** The 20 routine icon entries in picker order, matching `shared/habit-icons.json`. */
public val routineIconEntries: List<HpIconCatalogEntry> = listOf(
    HpIconCatalogEntry(key = IconKey("sunrise"), icon = HpIconName("sunrise"), displayName = "Morning"),
    HpIconCatalogEntry(key = IconKey("sun"), icon = HpIconName("sun"), displayName = "Day"),
    HpIconCatalogEntry(key = IconKey("moon"), icon = HpIconName("moon"), displayName = "Evening"),
    HpIconCatalogEntry(key = IconKey("clock"), icon = HpIconName("clock"), displayName = "Any time"),
    HpIconCatalogEntry(key = IconKey("coffee"), icon = HpIconName("coffee"), displayName = "Break"),
    HpIconCatalogEntry(key = IconKey("utensils"), icon = HpIconName("utensils"), displayName = "Meal"),
    HpIconCatalogEntry(key = IconKey("briefcase"), icon = HpIconName("briefcase"), displayName = "Work"),
    HpIconCatalogEntry(key = IconKey("book"), icon = HpIconName("book"), displayName = "Study"),
    HpIconCatalogEntry(key = IconKey("dumbbell"), icon = HpIconName("dumbbell"), displayName = "Workout"),
    HpIconCatalogEntry(key = IconKey("run"), icon = HpIconName("run"), displayName = "Running"),
    HpIconCatalogEntry(key = IconKey("calm"), icon = HpIconName("calm"), displayName = "Mindful"),
    HpIconCatalogEntry(key = IconKey("prayer"), icon = HpIconName("prayer"), displayName = "Prayer"),
    HpIconCatalogEntry(key = IconKey("house"), icon = HpIconName("house"), displayName = "Home"),
    HpIconCatalogEntry(key = IconKey("broom"), icon = HpIconName("broom"), displayName = "Chores"),
    HpIconCatalogEntry(key = IconKey("friends"), icon = HpIconName("friends"), displayName = "Family"),
    HpIconCatalogEntry(key = IconKey("car"), icon = HpIconName("car"), displayName = "Commute"),
    HpIconCatalogEntry(key = IconKey("pill"), icon = HpIconName("pill"), displayName = "Medicine"),
    HpIconCatalogEntry(key = IconKey("bed"), icon = HpIconName("bed"), displayName = "Bedtime"),
    HpIconCatalogEntry(key = IconKey("leaf"), icon = HpIconName("leaf"), displayName = "Outdoors"),
    HpIconCatalogEntry(key = IconKey("heart"), icon = HpIconName("heart"), displayName = "Self-care"),
)
