// Taken over from the Flutter app (hp_icons.dart, 4.1.2). IconShapesTest compares it with flutter-answers/icons.json.
package com.habitspen.core.designsystem.icons.data

import com.habitspen.core.designsystem.icons.HpIconName
import com.habitspen.core.designsystem.icons.HpIconPart
import com.habitspen.core.designsystem.icons.HpIconRole

internal val fitnessIconsData: Map<HpIconName, List<HpIconPart>> = mapOf(
    HpIconName("run") to listOf(
        HpIconPart.Path(
            d = "M3.5 6.5h4l1.75 4 6.25 2A5 5 0 0 1 20.5 17.25v.75a1.5 1.5 0 0 1-1.5 1.5H5A1.5 1.5 0 0 1 3.5 18z",
            role = HpIconRole.F,
        ),
        HpIconPart.Path(d = "M3.5 15.75h16.75"),
        HpIconPart.Path(d = "M10.25 12.75l1.25-1.5M13 13.5l1.25-1.5", role = HpIconRole.OS),
    ),
    HpIconName("walk") to listOf(
        HpIconPart.Rect(x = 4.5f, y = 3.5f, width = 5.5f, height = 9.5f, radius = 2.75f, role = HpIconRole.F),
        HpIconPart.Rect(x = 5f, y = 15f, width = 4.5f, height = 3.5f, radius = 1.75f),
        HpIconPart.Rect(x = 14f, y = 6.5f, width = 5.5f, height = 9.5f, radius = 2.75f, role = HpIconRole.F),
        HpIconPart.Rect(x = 14.5f, y = 18f, width = 4.5f, height = 3f, radius = 1.5f, role = HpIconRole.O),
    ),
    HpIconName("dumbbell") to listOf(
        HpIconPart.Rect(x = 4f, y = 6.5f, width = 4f, height = 11f, radius = 1.75f, role = HpIconRole.F),
        HpIconPart.Rect(x = 16f, y = 6.5f, width = 4f, height = 11f, radius = 1.75f, role = HpIconRole.O),
        HpIconPart.Path(d = "M8 12h8M2.5 10v4M21.5 10v4"),
    ),
    HpIconName("bike") to listOf(
        HpIconPart.Circle(cx = 6f, cy = 16f, radius = 3.5f, role = HpIconRole.F),
        HpIconPart.Circle(cx = 18f, cy = 16f, radius = 3.5f, role = HpIconRole.F),
        HpIconPart.Path(d = "M6 16l3.5-7.5h5.5L18 16M9.5 8.5 12 16l3-7.5M9.5 8.5V6.5M8 6.5h3"),
        HpIconPart.Circle(cx = 12f, cy = 16f, radius = 1.25f, role = HpIconRole.O),
    ),
    HpIconName("swim") to listOf(
        HpIconPart.Circle(cx = 17f, cy = 6.5f, radius = 2.25f, role = HpIconRole.O),
        HpIconPart.Path(d = "M4 13l4.5-4 3 2.5 3.5-2.5"),
        HpIconPart.Path(
            d = "M2.5 17.5c1.5 0 2.25-1 3.5-1s2 1 3.5 1 2.25-1 3.5-1 2 1 3.5 1 2.25-1 3.5-1M2.5 21c1." +
                "5 0 2.25-1 3.5-1s2 1 3.5 1 2.25-1 3.5-1 2 1 3.5 1 2.25-1 3.5-1",
        ),
    ),
    HpIconName("stretch") to listOf(
        HpIconPart.Circle(cx = 12f, cy = 4.75f, radius = 2.25f, role = HpIconRole.O),
        HpIconPart.Path(d = "M3.5 10l8.5 1.75L20.5 10M12 11.75v4.25M8 20.5l4-4.5 4 4.5"),
    ),
    HpIconName("ball") to listOf(
        HpIconPart.Circle(cx = 12f, cy = 12f, radius = 8.5f, role = HpIconRole.F),
        HpIconPart.Path(d = "M3.5 12h17M12 3.5v17"),
        HpIconPart.Path(d = "M6 6c2.75 2.75 2.75 9.25 0 12M18 6c-2.75 2.75-2.75 9.25 0 12", role = HpIconRole.OS),
    ),
    HpIconName("hike") to listOf(
        HpIconPart.Path(d = "M2.5 20 9 9l3.75 6L15 12l6.5 8z", role = HpIconRole.F),
        HpIconPart.Path(d = "M15 12V3.5"),
        HpIconPart.Path(d = "M15 3.5h4.25L18 5.25 19.25 7H15z", role = HpIconRole.O),
    ),
    HpIconName("timer") to listOf(
        HpIconPart.Circle(cx = 12f, cy = 13.5f, radius = 7f, role = HpIconRole.F),
        HpIconPart.Path(d = "M10 3h4M12 3v3.5M18.25 7.75 19.5 6.5"),
        HpIconPart.Path(d = "M12 13.5V9.5a4 4 0 0 1 4 4z", role = HpIconRole.O),
    ),
    HpIconName("flame") to listOf(
        HpIconPart.Path(
            d = "M12 3c1.6 3.4 6.5 6 6.5 11a6.5 6.5 0 0 1-13 0c0-2.5 1.2-4.3 2.6-5.8.3 2 1.3 3.1 2.6 " +
                "3.4-.4-3-.2-5.8 1.3-8.6z",
            role = HpIconRole.F,
        ),
        HpIconPart.Path(
            d = "M12 18.5a2.5 2.5 0 0 1-2.5-2.5c0-1.5 1.2-2.6 2.5-4.25 1.3 1.65 2.5 2.75 2.5 4.25a2.5" +
                " 2.5 0 0 1-2.5 2.5z",
            role = HpIconRole.O,
        ),
    ),
)
