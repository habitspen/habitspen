// Taken over from the Flutter app (hp_icons.dart, 4.1.2). IconShapesTest compares it with flutter-answers/icons.json.
package com.habitspen.core.designsystem.icons.data

import com.habitspen.core.designsystem.icons.HpIconName
import com.habitspen.core.designsystem.icons.HpIconPart
import com.habitspen.core.designsystem.icons.HpIconRole

internal val hobbiesIconsData: Map<HpIconName, List<HpIconPart>> = mapOf(
    HpIconName("music") to listOf(
        HpIconPart.Path(d = "M9 17.5V6l11-2.5v12"),
        HpIconPart.Circle(cx = 6.5f, cy = 17.5f, radius = 2.5f, role = HpIconRole.F),
        HpIconPart.Circle(cx = 17.5f, cy = 15.5f, radius = 2.5f, role = HpIconRole.O),
    ),
    HpIconName("headphones") to listOf(
        HpIconPart.Path(d = "M3.5 18v-6a8.5 8.5 0 0 1 17 0v6"),
        HpIconPart.Path(d = "M3.5 14h3a1 1 0 0 1 1 1v4.5a1 1 0 0 1-1 1h-1a2 2 0 0 1-2-2z", role = HpIconRole.F),
        HpIconPart.Path(d = "M20.5 14h-3a1 1 0 0 0-1 1v4.5a1 1 0 0 0 1 1h1a2 2 0 0 0 2-2z", role = HpIconRole.O),
    ),
    HpIconName("mic") to listOf(
        HpIconPart.Rect(x = 9f, y = 2.5f, width = 6f, height = 11.5f, radius = 3f, role = HpIconRole.F),
        HpIconPart.Path(d = "M5.5 11a6.5 6.5 0 0 0 13 0M12 17.5v4M9 21.5h6", role = HpIconRole.OS),
    ),
    HpIconName("camera") to listOf(
        HpIconPart.Path(
            d = "M4 7h3l1.5-2.5h7L17 7h3a1.5 1.5 0 0 1 1.5 1.5v10A1.5 1.5 0 0 1 20 20H4a1.5 1.5 0 0 1" +
                "-1.5-1.5v-10A1.5 1.5 0 0 1 4 7z",
            role = HpIconRole.F,
        ),
        HpIconPart.Circle(cx = 12f, cy = 13.25f, radius = 3.5f, role = HpIconRole.O),
    ),
    HpIconName("art") to listOf(
        HpIconPart.Path(
            d = "M12 3a9 9 0 0 0 0 18c1.2 0 1.8-.8 1.8-1.8 0-1.3-1-1.5-1-2.6 0-1 .8-1.6 1.8-1.6H17a4 " +
                "4 0 0 0 4-4C21 6.6 17 3 12 3z",
            role = HpIconRole.F,
        ),
        HpIconPart.Circle(cx = 7.5f, cy = 11f, radius = 1.25f, role = HpIconRole.O),
        HpIconPart.Circle(cx = 10f, cy = 7f, radius = 1.25f, role = HpIconRole.O),
        HpIconPart.Circle(cx = 14.75f, cy = 7f, radius = 1.25f, role = HpIconRole.O),
    ),
    HpIconName("games") to listOf(
        HpIconPart.Path(
            d = "M7 7h10a5 5 0 0 1 5 5v1.5a3.5 3.5 0 0 1-6.25 2.15L14.5 14h-5l-1.25 1.65A3.5 3.5 0 0 " +
                "1 2 13.5V12a5 5 0 0 1 5-5z",
            role = HpIconRole.F,
        ),
        HpIconPart.Path(d = "M7 9.75v4M5 11.75h4"),
        HpIconPart.Circle(cx = 16.25f, cy = 11.75f, radius = 1.25f, role = HpIconRole.O),
    ),
    HpIconName("movies") to listOf(
        HpIconPart.Rect(x = 3f, y = 4f, width = 18f, height = 16f, radius = 2.5f, role = HpIconRole.F),
        HpIconPart.Path(d = "M7.5 4v16M16.5 4v16"),
        HpIconPart.Path(d = "M3 9h4.5M3 15h4.5M16.5 9H21M16.5 15H21", role = HpIconRole.OS),
    ),
)
