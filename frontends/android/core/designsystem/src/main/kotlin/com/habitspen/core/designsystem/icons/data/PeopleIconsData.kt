// Taken over from the Flutter app (hp_icons.dart, 4.1.2). IconShapesTest compares it with flutter-answers/icons.json.
package com.habitspen.core.designsystem.icons.data

import com.habitspen.core.designsystem.icons.HpIconName
import com.habitspen.core.designsystem.icons.HpIconPart
import com.habitspen.core.designsystem.icons.HpIconRole

internal val peopleIconsData: Map<HpIconName, List<HpIconPart>> = mapOf(
    HpIconName("phone") to listOf(
        HpIconPart.Rect(x = 6.5f, y = 3f, width = 11f, height = 18f, radius = 3.5f, role = HpIconRole.F),
        HpIconPart.Path(d = "M10.5 17.5h3", role = HpIconRole.OS),
    ),
    HpIconName("friends") to listOf(
        HpIconPart.Circle(cx = 9f, cy = 7.5f, radius = 3.5f, role = HpIconRole.F),
        HpIconPart.Path(d = "M2.5 20.5v-1a5 5 0 0 1 5-5h3a5 5 0 0 1 5 5v1"),
        HpIconPart.Path(d = "M16 4.25a3.5 3.5 0 0 1 0 6.5M21.5 20.5v-1a5 5 0 0 0-3.5-4.75", role = HpIconRole.OS),
    ),
    HpIconName("chat") to listOf(
        HpIconPart.Path(
            d = "M7 4.5h10A3.5 3.5 0 0 1 20.5 8v6a3.5 3.5 0 0 1-3.5 3.5h-7l-4.5 3.5v-3.65A3.5 3.5 0 0" +
                " 1 3.5 14V8A3.5 3.5 0 0 1 7 4.5z",
            role = HpIconRole.F,
        ),
        HpIconPart.Path(d = "M8 9.5h8M8 13h5", role = HpIconRole.OS),
    ),
    HpIconName("gift") to listOf(
        HpIconPart.Rect(x = 5f, y = 12f, width = 14f, height = 8.5f, radius = 1.5f, role = HpIconRole.F),
        HpIconPart.Rect(x = 3.5f, y = 8f, width = 17f, height = 4f, radius = 1f),
        HpIconPart.Path(d = "M12 8v12.5"),
        HpIconPart.Path(
            d = "M12 8C10.5 4 6.5 4 7.5 6.5 8 8 12 8 12 8zM12 8c1.5-4 5.5-4 4.5-1.5C16 8 12 8 12 8z",
            role = HpIconRole.OS,
        ),
    ),
    HpIconName("pet") to listOf(
        HpIconPart.Path(
            d = "M12 12c-3 0-5.5 3.5-5.5 6a2.5 2.5 0 0 0 2.5 2.5c1.2 0 1.8-.75 3-.75s1.8.75 3 .75a2.5" +
                " 2.5 0 0 0 2.5-2.5c0-2.5-2.5-6-5.5-6z",
            role = HpIconRole.F,
        ),
        HpIconPart.Circle(cx = 5.5f, cy = 10f, radius = 1.75f, role = HpIconRole.O),
        HpIconPart.Circle(cx = 9.5f, cy = 5.5f, radius = 1.75f, role = HpIconRole.O),
        HpIconPart.Circle(cx = 14.5f, cy = 5.5f, radius = 1.75f, role = HpIconRole.O),
        HpIconPart.Circle(cx = 18.5f, cy = 10f, radius = 1.75f, role = HpIconRole.O),
    ),
)
