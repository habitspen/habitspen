// Taken over from the Flutter app (hp_icons.dart, 4.1.2). IconShapesTest compares it with flutter-answers/icons.json.
package com.habitspen.core.designsystem.icons.data

import com.habitspen.core.designsystem.icons.HpIconName
import com.habitspen.core.designsystem.icons.HpIconPart
import com.habitspen.core.designsystem.icons.HpIconRole

internal val homeIconsData: Map<HpIconName, List<HpIconPart>> = mapOf(
    HpIconName("house") to listOf(
        HpIconPart.Path(
            d = "M3.5 10.5 12 3.75l8.5 6.75V18a2.5 2.5 0 0 1-2.5 2.5H6A2.5 2.5 0 0 1 3.5 18z",
            role = HpIconRole.F,
        ),
        HpIconPart.Path(d = "M9.75 20.5v-4.25a2.25 2.25 0 0 1 4.5 0v4.25z", role = HpIconRole.O),
    ),
    HpIconName("broom") to listOf(
        HpIconPart.Path(d = "M10.5 9.5C7 10.5 4.5 13.5 3 18l3 3c4.5-1.5 7.5-4 8.5-7.5", role = HpIconRole.F),
        HpIconPart.Path(d = "M21 3l-8.5 8.5M10.5 9.5l4 4"),
        HpIconPart.Path(d = "M7.5 14.5L5 17M10 16.5l-2 2", role = HpIconRole.OS),
    ),
    HpIconName("laundry") to listOf(
        HpIconPart.Path(
            d = "M8.5 3.5L3 6.5 5 11l2-1v10.5h10V10l2 1 2-4.5-5.5-3a3.5 3.5 0 0 1-7 0z",
            role = HpIconRole.F,
        ),
        HpIconPart.Path(d = "M10 14.5h4", role = HpIconRole.OS),
    ),
    HpIconName("dishes") to listOf(
        HpIconPart.Circle(cx = 12f, cy = 12f, radius = 9f, role = HpIconRole.F),
        HpIconPart.Circle(cx = 12f, cy = 12f, radius = 5f, role = HpIconRole.O),
    ),
    HpIconName("plant") to listOf(
        HpIconPart.Path(
            d = "M6.5 13.5h11l-1.4 6.6a1.5 1.5 0 0 1-1.5 1.4H9.4a1.5 1.5 0 0 1-1.5-1.4z",
            role = HpIconRole.F,
        ),
        HpIconPart.Path(d = "M12 13.5V8"),
        HpIconPart.Path(
            d = "M12 10c0-3-2-5-5.5-5 0 3 2 5 5.5 5zM12 8.5c0-2.5 2-4.5 5-4.5 0 2.5-2 4.5-5 4.5z",
            role = HpIconRole.O,
        ),
    ),
    HpIconName("trash") to listOf(
        HpIconPart.Path(d = "M6 6.5l.9 12.1a2 2 0 0 0 2 1.9h6.2a2 2 0 0 0 2-1.9L18 6.5", role = HpIconRole.F),
        HpIconPart.Path(
            d = "M4 6.5h16M9.5 6.5V4.75c0-.7.55-1.25 1.25-1.25h2.5c.7 0 1.25.55 1.25 1.25V6.5",
            role = HpIconRole.OS,
        ),
    ),
    HpIconName("groceries") to listOf(
        HpIconPart.Path(d = "M3 4h2.5l.7 3.5"),
        HpIconPart.Path(
            d = "M6.2 7.5h14.3l-1.8 6.9a1.5 1.5 0 0 1-1.45 1.1H8.9a1.5 1.5 0 0 1-1.47-1.2z",
            role = HpIconRole.F,
        ),
        HpIconPart.Circle(cx = 9.5f, cy = 19.5f, radius = 1.5f, role = HpIconRole.O),
        HpIconPart.Circle(cx = 17f, cy = 19.5f, radius = 1.5f, role = HpIconRole.O),
    ),
)
