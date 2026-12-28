// Taken over from the Flutter app (hp_icons.dart, 4.1.2). IconShapesTest compares it with flutter-answers/icons.json.
package com.habitspen.core.designsystem.icons.data

import com.habitspen.core.designsystem.icons.HpIconMotion
import com.habitspen.core.designsystem.icons.HpIconName
import com.habitspen.core.designsystem.icons.HpIconPart
import com.habitspen.core.designsystem.icons.HpIconRole

internal val barIconsData: Map<HpIconName, List<HpIconPart>> = mapOf(
    HpIconName("today") to listOf(
        HpIconPart.Rect(x = 3f, y = 5f, width = 18f, height = 15.5f, radius = 3.5f, role = HpIconRole.F),
        HpIconPart.Path(d = "M8 3v4M16 3v4"),
        HpIconPart.Path(d = "M8.75 13l2.25 2.25 4.25-4.5", role = HpIconRole.KO),
    ),
    HpIconName("tiles") to listOf(
        HpIconPart.Rect(
            x = 3.5f,
            y = 3.5f,
            width = 7.25f,
            height = 7.25f,
            radius = 1.5f,
            role = HpIconRole.F,
            motion = HpIconMotion.DP,
        ),
        HpIconPart.Rect(
            x = 13.25f,
            y = 3.5f,
            width = 7.25f,
            height = 7.25f,
            radius = 1.5f,
            role = HpIconRole.O,
            motion = HpIconMotion.DP,
            motionIndex = 1,
        ),
        HpIconPart.Rect(
            x = 3.5f,
            y = 13.25f,
            width = 7.25f,
            height = 7.25f,
            radius = 1.5f,
            role = HpIconRole.F,
            motion = HpIconMotion.DP,
            motionIndex = 2,
        ),
        HpIconPart.Rect(
            x = 13.25f,
            y = 13.25f,
            width = 7.25f,
            height = 7.25f,
            radius = 1.5f,
            role = HpIconRole.F,
            motion = HpIconMotion.DP,
            motionIndex = 3,
        ),
    ),
    HpIconName("stats") to listOf(
        HpIconPart.Rect(
            x = 3.5f,
            y = 12f,
            width = 4f,
            height = 8.5f,
            radius = 1.5f,
            role = HpIconRole.F,
            motion = HpIconMotion.BR,
        ),
        HpIconPart.Rect(
            x = 10f,
            y = 3.5f,
            width = 4f,
            height = 17f,
            radius = 1.5f,
            role = HpIconRole.O,
            motion = HpIconMotion.BR,
            motionIndex = 1,
        ),
        HpIconPart.Rect(
            x = 16.5f,
            y = 8f,
            width = 4f,
            height = 12.5f,
            radius = 1.5f,
            role = HpIconRole.F,
            motion = HpIconMotion.BR,
            motionIndex = 2,
        ),
    ),
    HpIconName("settings") to listOf(
        HpIconPart.Path(d = "M3 7.5h9.5M17.5 7.5H21M3 16.5h3.5M11.5 16.5H21"),
        HpIconPart.Circle(cx = 15f, cy = 7.5f, radius = 2.5f, role = HpIconRole.F, motion = HpIconMotion.K1),
        HpIconPart.Circle(cx = 9f, cy = 16.5f, radius = 2.5f, role = HpIconRole.O, motion = HpIconMotion.K2),
    ),
)
