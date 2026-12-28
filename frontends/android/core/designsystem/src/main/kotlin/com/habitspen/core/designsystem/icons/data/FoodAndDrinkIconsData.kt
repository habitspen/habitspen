// Taken over from the Flutter app (hp_icons.dart, 4.1.2). IconShapesTest compares it with flutter-answers/icons.json.
package com.habitspen.core.designsystem.icons.data

import com.habitspen.core.designsystem.icons.HpIconName
import com.habitspen.core.designsystem.icons.HpIconPart
import com.habitspen.core.designsystem.icons.HpIconRole

internal val foodAndDrinkIconsData: Map<HpIconName, List<HpIconPart>> = mapOf(
    HpIconName("utensils") to listOf(
        HpIconPart.Path(d = "M5.5 3.5v5a2.5 2.5 0 0 0 5 0v-5M8 3.5v17"),
        HpIconPart.Path(d = "M18.5 3.5c-2 1-3.25 3.5-3.25 6.5v4h3.25z", role = HpIconRole.O),
        HpIconPart.Path(d = "M18.5 13.5v7"),
    ),
    HpIconName("coffee") to listOf(
        HpIconPart.Path(d = "M4 8.5h12v5.5a5 5 0 0 1-5 5H9a5 5 0 0 1-5-5z", role = HpIconRole.F),
        HpIconPart.Path(d = "M16 10.25h1.25a2.75 2.75 0 0 1 0 5.5H16"),
        HpIconPart.Path(d = "M8 3.5v2M12 3.5v2", role = HpIconRole.OS),
    ),
    HpIconName("fruit") to listOf(
        HpIconPart.Path(
            d = "M12 8c-1-1.5-2.75-2-4.25-2C5 6 3.5 8.5 3.5 11.5c0 4.5 3 9 6 9 1 0 1.5-.5 2.5-.5s1.5." +
                "5 2.5.5c3 0 6-4.5 6-9 0-3-1.5-5.5-4.25-5.5-1.5 0-3.25.5-4.25 2z",
            role = HpIconRole.F,
        ),
        HpIconPart.Path(d = "M12 8c0-2.4 1.5-4 4-4.5 0 2.4-1.5 4-4 4.5z", role = HpIconRole.O),
    ),
    HpIconName("veggies") to listOf(
        HpIconPart.Path(d = "M15.5 8.5c-2-2-5-1.5-6.5 0L3 21l12.5-6c1.5-1.5 2-4.5 0-6.5z", role = HpIconRole.F),
        HpIconPart.Path(d = "M15.5 8.5L20.5 3.5M15.5 8.5c0-2 1-4 3-5M15.5 8.5c2 0 4-1 5-3", role = HpIconRole.OS),
        HpIconPart.Path(d = "M8 13.5l1.5 1.5M10.5 11l1 1"),
    ),
    HpIconName("salad") to listOf(
        HpIconPart.Path(d = "M3 11.5h18a9 9 0 0 1-18 0z", role = HpIconRole.F),
        HpIconPart.Path(d = "M7.5 11.5c0-2.5 1.5-4.25 4-4.75"),
        HpIconPart.Path(d = "M12 11.5c0-3.5 2.5-6 6-6.5.5 3.5-2 6-6 6.5z", role = HpIconRole.O),
    ),
    HpIconName("drink") to listOf(
        HpIconPart.Path(d = "M5.5 3.5h13l-1.6 16.15a2 2 0 0 1-2 1.85H9.1a2 2 0 0 1-2-1.85z", role = HpIconRole.F),
        HpIconPart.Path(d = "M6.3 10h11.4", role = HpIconRole.OS),
    ),
    HpIconName("cooking") to listOf(
        HpIconPart.Path(d = "M4 10.5h16v5.5a4.5 4.5 0 0 1-4.5 4.5h-7A4.5 4.5 0 0 1 4 16z", role = HpIconRole.F),
        HpIconPart.Path(d = "M2 10.5h20"),
        HpIconPart.Path(
            d = "M9 7.5c0-1.25 1.25-1.25 1.25-2.5S9 3.75 9 2.5M14.25 7.5c0-1.25 1.25-1.25 1.25-2.5s-1" +
                ".25-1.25-1.25-2.5",
            role = HpIconRole.OS,
        ),
    ),
)
