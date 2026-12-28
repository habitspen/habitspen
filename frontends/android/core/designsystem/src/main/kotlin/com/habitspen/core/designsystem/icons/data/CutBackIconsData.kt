// Taken over from the Flutter app (hp_icons.dart, 4.1.2). IconShapesTest compares it with flutter-answers/icons.json.
package com.habitspen.core.designsystem.icons.data

import com.habitspen.core.designsystem.icons.HpIconName
import com.habitspen.core.designsystem.icons.HpIconPart
import com.habitspen.core.designsystem.icons.HpIconRole

internal val cutBackIconsData: Map<HpIconName, List<HpIconPart>> = mapOf(
    HpIconName("shield") to listOf(
        HpIconPart.Path(d = "M12 3.5l7 2.5v5.5c0 4.5-3 7.5-7 9-4-1.5-7-4.5-7-9V6z", role = HpIconRole.F),
        HpIconPart.Path(d = "M9 12.25l2 2 4-4.25", role = HpIconRole.KO),
    ),
    HpIconName("ban") to listOf(
        HpIconPart.Circle(cx = 12f, cy = 12f, radius = 8.5f, role = HpIconRole.F),
        HpIconPart.Path(d = "M6 6l12 12", role = HpIconRole.OS),
    ),
    HpIconName("smoking") to listOf(
        HpIconPart.Rect(x = 2.5f, y = 14.5f, width = 11.5f, height = 4f, radius = 1.5f, role = HpIconRole.F),
        HpIconPart.Rect(x = 14f, y = 14.5f, width = 3.5f, height = 4f, radius = 1f, role = HpIconRole.O),
        HpIconPart.Path(d = "M20.5 14.5v4M17.5 11.5c0-2 2-2 2-4s-2-2-2-4"),
    ),
    HpIconName("alcohol") to listOf(
        HpIconPart.Path(d = "M7.5 2.5h9v4.5a4.5 4.5 0 0 1-9 0z", role = HpIconRole.F),
        HpIconPart.Path(d = "M12 11.5v9.5M8.5 21h7"),
        HpIconPart.Path(d = "M7.75 5.5h8.5", role = HpIconRole.OS),
    ),
    HpIconName("sweets") to listOf(
        HpIconPart.Circle(cx = 12f, cy = 12f, radius = 4.75f, role = HpIconRole.F),
        HpIconPart.Path(d = "M7.25 12L3 8v8zM16.75 12L21 8v8z", role = HpIconRole.OS),
        HpIconPart.Path(d = "M10 9.5l3.5 5"),
    ),
    HpIconName("tv") to listOf(
        HpIconPart.Rect(x = 2.5f, y = 6f, width = 19f, height = 13f, radius = 2.5f, role = HpIconRole.F),
        HpIconPart.Path(d = "M8 21.5h8"),
        HpIconPart.Path(d = "M8.5 2.5L12 6l3.5-3.5", role = HpIconRole.OS),
    ),
)
