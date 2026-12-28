// Taken over from the Flutter app (hp_icons.dart, 4.1.2). IconShapesTest compares it with flutter-answers/icons.json.
package com.habitspen.core.designsystem.icons.data

import com.habitspen.core.designsystem.icons.HpIconName
import com.habitspen.core.designsystem.icons.HpIconPart
import com.habitspen.core.designsystem.icons.HpIconRole

internal val moneyIconsData: Map<HpIconName, List<HpIconPart>> = mapOf(
    HpIconName("wallet") to listOf(
        HpIconPart.Rect(x = 3.5f, y = 6.5f, width = 17f, height = 13f, radius = 3f, role = HpIconRole.F),
        HpIconPart.Path(d = "M6.5 6.5v-1A1.5 1.5 0 0 1 8 4h8.5A1.5 1.5 0 0 1 18 5.5v1"),
        HpIconPart.Rect(x = 14f, y = 10.75f, width = 6.5f, height = 4.5f, radius = 2.25f, role = HpIconRole.O),
    ),
    HpIconName("savings") to listOf(
        HpIconPart.Path(
            d = "M12 7.5c4.15 0 7.5-1.1 7.5-2.5S16.15 2.5 12 2.5 4.5 3.6 4.5 5s3.35 2.5 7.5 2.5z",
            role = HpIconRole.O,
        ),
        HpIconPart.Path(d = "M4.5 5v14c0 1.4 3.35 2.5 7.5 2.5s7.5-1.1 7.5-2.5V5", role = HpIconRole.F),
        HpIconPart.Path(d = "M4.5 12c0 1.4 3.35 2.5 7.5 2.5s7.5-1.1 7.5-2.5"),
    ),
    HpIconName("card") to listOf(
        HpIconPart.Rect(x = 3f, y = 5.5f, width = 18f, height = 13f, radius = 3f, role = HpIconRole.F),
        HpIconPart.Path(d = "M3 10h18"),
        HpIconPart.Rect(x = 6.25f, y = 13.5f, width = 4.5f, height = 2f, radius = 1f, role = HpIconRole.O),
    ),
    HpIconName("budget") to listOf(
        HpIconPart.Path(d = "M5 2.5h14v19l-2.5-1.5-2.25 1.5-2.25-1.5-2.25 1.5-2.25-1.5L5 21.5z", role = HpIconRole.F),
        HpIconPart.Path(d = "M8.5 7.5h7M8.5 11.5h7", role = HpIconRole.OS),
        HpIconPart.Path(d = "M8.5 15.5h4"),
    ),
    HpIconName("investing") to listOf(
        HpIconPart.Rect(x = 3.5f, y = 3.5f, width = 17f, height = 17f, radius = 4f, role = HpIconRole.F),
        HpIconPart.Path(d = "M7.5 15l3-3 2.5 2.5 3.5-4", role = HpIconRole.OS),
        HpIconPart.Path(d = "M13.75 10.5h2.75v2.75"),
    ),
    HpIconName("shopping") to listOf(
        HpIconPart.Path(d = "M5 8h14l-.9 11a1.5 1.5 0 0 1-1.5 1.5H7.4A1.5 1.5 0 0 1 5.9 19z", role = HpIconRole.F),
        HpIconPart.Path(d = "M9 8V6.5a3 3 0 0 1 6 0V8", role = HpIconRole.OS),
    ),
)
