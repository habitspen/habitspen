// Taken over from the Flutter app (hp_icons.dart, 4.1.2). IconShapesTest compares it with flutter-answers/icons.json.
package com.habitspen.core.designsystem.icons.data

import com.habitspen.core.designsystem.icons.HpIconMotion
import com.habitspen.core.designsystem.icons.HpIconName
import com.habitspen.core.designsystem.icons.HpIconPart
import com.habitspen.core.designsystem.icons.HpIconRole

internal val mindIconsData: Map<HpIconName, List<HpIconPart>> = mapOf(
    HpIconName("calm") to listOf(
        HpIconPart.Path(d = "M3.5 9h9.5a2.5 2.5 0 1 0-2.5-2.5"),
        HpIconPart.Path(d = "M3.5 13h13.5a2.5 2.5 0 1 1-2.5 2.5", role = HpIconRole.OS),
        HpIconPart.Path(d = "M3.5 17h5"),
    ),
    HpIconName("prayer") to listOf(
        HpIconPart.Path(d = "M6 12a6 6 0 0 1 12 0z", role = HpIconRole.F),
        HpIconPart.Path(d = "M3 20.5h18M5 20.5V12h14v8.5M12 6V3.5"),
        HpIconPart.Path(d = "M10 20.5v-3a2 2 0 0 1 4 0v3z", role = HpIconRole.O),
    ),
    HpIconName("smile") to listOf(
        HpIconPart.Circle(cx = 12f, cy = 12f, radius = 8.5f, role = HpIconRole.F),
        HpIconPart.Circle(cx = 9f, cy = 10f, radius = 0.8f),
        HpIconPart.Circle(cx = 15f, cy = 10f, radius = 0.8f),
        HpIconPart.Path(d = "M8.5 14.25a4.2 4.2 0 0 0 7 0", role = HpIconRole.OS),
    ),
    HpIconName("journal") to listOf(
        HpIconPart.Path(
            d = "M7 3.5h10.5A3.5 3.5 0 0 1 21 7v10a3.5 3.5 0 0 1-3.5 3.5H7A3.5 3.5 0 0 1 3.5 17V7A3.5" +
                " 3.5 0 0 1 7 3.5z",
            role = HpIconRole.F,
        ),
        HpIconPart.Path(d = "M13 3.5v6l2-1.5 2 1.5v-6", role = HpIconRole.O, motion = HpIconMotion.RB),
    ),
    HpIconName("target") to listOf(
        HpIconPart.Circle(cx = 12f, cy = 12f, radius = 8.5f, role = HpIconRole.F),
        HpIconPart.Circle(cx = 12f, cy = 12f, radius = 4.75f),
        HpIconPart.Circle(cx = 12f, cy = 12f, radius = 1.75f, role = HpIconRole.O),
    ),
    HpIconName("hourglass") to listOf(
        HpIconPart.Path(d = "M6 3.5h12M6 20.5h12"),
        HpIconPart.Path(
            d = "M7.5 3.5v3c0 2.5 4.5 3.5 4.5 5.5 0-2 4.5-3 4.5-5.5v-3zM7.5 20.5v-3c0-2.5 4.5-3.5 4.5" +
                "-5.5 0 2 4.5 3 4.5 5.5v3z",
            role = HpIconRole.F,
        ),
        HpIconPart.Path(d = "M9.5 20.5v-1c0-1 1.25-1.75 2.5-2.25 1.25.5 2.5 1.25 2.5 2.25v1z", role = HpIconRole.O),
    ),
    HpIconName("star") to listOf(
        HpIconPart.Path(
            d = "M12 3.5l2.6 5.3 5.9.85-4.25 4.15 1 5.85L12 16.9l-5.25 2.75 1-5.85L3.5 9.65l5.9-.85z",
            role = HpIconRole.F,
        ),
        HpIconPart.Circle(cx = 12f, cy = 12.25f, radius = 1.75f, role = HpIconRole.O),
    ),
)
