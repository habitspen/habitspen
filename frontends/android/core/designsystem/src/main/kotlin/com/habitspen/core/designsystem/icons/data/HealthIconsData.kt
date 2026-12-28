// Taken over from the Flutter app (hp_icons.dart, 4.1.2). IconShapesTest compares it with flutter-answers/icons.json.
package com.habitspen.core.designsystem.icons.data

import com.habitspen.core.designsystem.icons.HpIconName
import com.habitspen.core.designsystem.icons.HpIconPart
import com.habitspen.core.designsystem.icons.HpIconRole

internal val healthIconsData: Map<HpIconName, List<HpIconPart>> = mapOf(
    HpIconName("heart") to listOf(
        HpIconPart.Path(
            d = "M12 20c-4.9-3-8.5-6.4-8.5-10.6A4.4 4.4 0 0 1 7.9 5c1.75 0 3.2.9 4.1 2.3.9-1.4 2.35-2" +
                ".3 4.1-2.3a4.4 4.4 0 0 1 4.4 4.4c0 4.2-3.6 7.6-8.5 10.6z",
            role = HpIconRole.F,
        ),
        HpIconPart.Path(d = "M7 11.5h2.25l1.5-2.5 2.5 5 1.5-2.5H17", role = HpIconRole.OS),
    ),
    HpIconName("water") to listOf(
        HpIconPart.Path(
            d = "M12 3.5c2.9 3.3 6.5 7 6.5 10.75a6.5 6.5 0 0 1-13 0C5.5 10.5 9.1 6.8 12 3.5z",
            role = HpIconRole.F,
        ),
        HpIconPart.Path(d = "M12 17.75a3.25 3.25 0 0 1-3.25-3.25", role = HpIconRole.OS),
    ),
    HpIconName("pill") to listOf(
        HpIconPart.Rect(x = 3.5f, y = 8.25f, width = 17f, height = 7.5f, radius = 3.75f, role = HpIconRole.F),
        HpIconPart.Path(d = "M12 8.25h4.75a3.75 3.75 0 0 1 0 7.5H12z", role = HpIconRole.O),
    ),
    HpIconName("bed") to listOf(
        HpIconPart.Path(d = "M3.5 5.5v14M20.5 17.5v2"),
        HpIconPart.Path(d = "M3.5 11.5H18a2.5 2.5 0 0 1 2.5 2.5v3.5h-17z", role = HpIconRole.F),
        HpIconPart.Rect(x = 6.25f, y = 7.5f, width = 5.5f, height = 4f, radius = 1.75f, role = HpIconRole.O),
    ),
    HpIconName("alarm") to listOf(
        HpIconPart.Circle(cx = 12f, cy = 13f, radius = 7f, role = HpIconRole.F),
        HpIconPart.Path(d = "M4 6.75 6.75 4M20 6.75 17.25 4"),
        HpIconPart.Path(d = "M12 9.5V13l2.5 1.75", role = HpIconRole.OS),
    ),
    HpIconName("tooth") to listOf(
        HpIconPart.Path(
            d = "M7.5 3.5C5 3.5 3.5 5.5 3.5 8c0 2.5 1 4 1.5 6.5.45 2.2.9 6 2.75 6 1.75 0 1.75-4.5 3.2" +
                "5-4.5h2c1.5 0 1.5 4.5 3.25 4.5 1.85 0 2.3-3.8 2.75-6 .5-2.5 1.5-4 1.5-6.5 0-2.5-1.5-" +
                "4.5-4-4.5-1.8 0-2.7 1-4.5 1s-2.7-1-4.5-1z",
            role = HpIconRole.F,
        ),
        HpIconPart.Path(d = "M9 8c.9.4 1.9.6 3 .6", role = HpIconRole.OS),
    ),
    HpIconName("eye") to listOf(
        HpIconPart.Path(
            d = "M3 12c2-3.85 5.25-6 9-6s7 2.15 9 6c-2 3.85-5.25 6-9 6s-7-2.15-9-6z",
            role = HpIconRole.F,
        ),
        HpIconPart.Circle(cx = 12f, cy = 12f, radius = 2.75f, role = HpIconRole.O),
    ),
    HpIconName("scale") to listOf(
        HpIconPart.Rect(x = 3.5f, y = 3.5f, width = 17f, height = 17f, radius = 4f, role = HpIconRole.F),
        HpIconPart.Path(d = "M7.75 11a4.25 4.25 0 0 1 8.5 0"),
        HpIconPart.Path(d = "M12 11l1.75-2.5", role = HpIconRole.OS),
    ),
    HpIconName("bath") to listOf(
        HpIconPart.Path(d = "M3.5 12h17v1.5a5.5 5.5 0 0 1-5.5 5.5H9a5.5 5.5 0 0 1-5.5-5.5z", role = HpIconRole.F),
        HpIconPart.Path(d = "M6.5 12V7.25a2.5 2.5 0 0 1 4.6-1.35M7.5 19l-1 1.5M16.5 19l1 1.5"),
        HpIconPart.Circle(cx = 16f, cy = 8f, radius = 1.5f, role = HpIconRole.O),
    ),
)
