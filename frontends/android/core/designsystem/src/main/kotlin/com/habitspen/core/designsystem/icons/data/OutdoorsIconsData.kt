// Taken over from the Flutter app (hp_icons.dart, 4.1.2). IconShapesTest compares it with flutter-answers/icons.json.
package com.habitspen.core.designsystem.icons.data

import com.habitspen.core.designsystem.icons.HpIconName
import com.habitspen.core.designsystem.icons.HpIconPart
import com.habitspen.core.designsystem.icons.HpIconRole

internal val outdoorsIconsData: Map<HpIconName, List<HpIconPart>> = mapOf(
    HpIconName("sun") to listOf(
        HpIconPart.Circle(cx = 12f, cy = 12f, radius = 4f, role = HpIconRole.F),
        HpIconPart.Path(
            d = "M12 3.5v2M12 18.5v2M3.5 12h2M18.5 12h2M6 6l1.4 1.4M16.6 16.6 18 18M6 18l1.4-1.4M16.6 7.4 18 6",
            role = HpIconRole.OS,
        ),
    ),
    HpIconName("sunrise") to listOf(
        HpIconPart.Path(d = "M3 19h18"),
        HpIconPart.Path(d = "M6.5 19a5.5 5.5 0 0 1 11 0z", role = HpIconRole.F),
        HpIconPart.Path(d = "M12 5v3M5.3 8.8l1.8 1.8M18.7 8.8l-1.8 1.8", role = HpIconRole.OS),
    ),
    HpIconName("moon") to listOf(
        HpIconPart.Path(d = "M19.5 14.5A7.5 7.5 0 0 1 9.5 4.5a7.5 7.5 0 1 0 10 10z", role = HpIconRole.F),
        HpIconPart.Circle(cx = 17.5f, cy = 5.5f, radius = 1.2f, role = HpIconRole.O),
    ),
    HpIconName("leaf") to listOf(
        HpIconPart.Path(
            d = "M19.5 4.5c0 9-4.5 15-11 15-1.4 0-2.6-.3-3.5-.9-.6-.9-.9-2.1-.9-3.5 0-6.5 6-10.6 15.4-10.6z",
            role = HpIconRole.F,
        ),
        HpIconPart.Path(d = "M3.5 20.5 12 12", role = HpIconRole.OS),
    ),
    HpIconName("tree") to listOf(
        HpIconPart.Path(d = "M12 2.5l6 8h-2.5l4 5.5h-15l4-5.5H6z", role = HpIconRole.F),
        HpIconPart.Path(d = "M12 16v5.5", role = HpIconRole.OS),
    ),
    HpIconName("globe") to listOf(
        HpIconPart.Circle(cx = 12f, cy = 12f, radius = 8.5f, role = HpIconRole.F),
        HpIconPart.Path(
            d = "M3.5 12h17M12 3.5c2.3 2.3 3.5 5.2 3.5 8.5s-1.2 6.2-3.5 8.5c-2.3-2.3-3.5-5.2-3.5-8.5s" +
                "1.2-6.2 3.5-8.5z",
            role = HpIconRole.OS,
        ),
    ),
    HpIconName("car") to listOf(
        HpIconPart.Path(d = "M5.5 10.5l1.75-4.25A2 2 0 0 1 9.1 5h5.8a2 2 0 0 1 1.85 1.25l1.75 4.25"),
        HpIconPart.Rect(x = 3f, y = 10.5f, width = 18f, height = 7f, radius = 2.5f, role = HpIconRole.F),
        HpIconPart.Path(d = "M6.5 17.5v2M17.5 17.5v2"),
        HpIconPart.Circle(cx = 7.25f, cy = 14f, radius = 1.1f, role = HpIconRole.O),
        HpIconPart.Circle(cx = 16.75f, cy = 14f, radius = 1.1f, role = HpIconRole.O),
    ),
)
