// Taken over from the Flutter app (hp_icons.dart, 4.1.2). IconShapesTest compares it with flutter-answers/icons.json.
package com.habitspen.core.designsystem.icons.data

import com.habitspen.core.designsystem.icons.HpIconName
import com.habitspen.core.designsystem.icons.HpIconPart
import com.habitspen.core.designsystem.icons.HpIconRole

internal val learningAndWorkIconsData: Map<HpIconName, List<HpIconPart>> = mapOf(
    HpIconName("book") to listOf(
        HpIconPart.Path(d = "M3.5 5.5h5A3.5 3.5 0 0 1 12 9v11.5a2.5 2.5 0 0 0-2.5-2.5h-6z", role = HpIconRole.F),
        HpIconPart.Path(d = "M20.5 5.5h-5A3.5 3.5 0 0 0 12 9v11.5a2.5 2.5 0 0 1 2.5-2.5h6z"),
        HpIconPart.Path(d = "M15.5 5.5h3v5.5l-1.5-1.25-1.5 1.25z", role = HpIconRole.O),
    ),
    HpIconName("graduation") to listOf(
        HpIconPart.Path(d = "M12 4.5 2.5 9.25 12 14l9.5-4.75z", role = HpIconRole.F),
        HpIconPart.Path(d = "M6.5 11.5v4.25c0 1.5 2.5 3 5.5 3s5.5-1.5 5.5-3V11.5M20.75 9.5v3.5"),
        HpIconPart.Circle(cx = 20.75f, cy = 14.5f, radius = 1.1f, role = HpIconRole.O),
    ),
    HpIconName("pencil") to listOf(
        HpIconPart.Path(d = "M15.5 4a2.12 2.12 0 0 1 3 3L8 17.5l-4 1 1-4z", role = HpIconRole.F),
        HpIconPart.Path(d = "M13.5 6l3 3", role = HpIconRole.OS),
    ),
    HpIconName("laptop") to listOf(
        HpIconPart.Rect(x = 4.5f, y = 5f, width = 15f, height = 10.5f, radius = 2f, role = HpIconRole.F),
        HpIconPart.Rect(x = 2.5f, y = 17.5f, width = 19f, height = 2.5f, radius = 1.25f, role = HpIconRole.O),
    ),
    HpIconName("briefcase") to listOf(
        HpIconPart.Rect(x = 3f, y = 7.5f, width = 18f, height = 12.5f, radius = 3f, role = HpIconRole.F),
        HpIconPart.Path(d = "M9 7.5V6a1.5 1.5 0 0 1 1.5-1.5h3A1.5 1.5 0 0 1 15 6v1.5M3 13h7.5M13.5 13H21"),
        HpIconPart.Rect(x = 10.5f, y = 11.5f, width = 3f, height = 3f, radius = 1f, role = HpIconRole.O),
    ),
    HpIconName("lightbulb") to listOf(
        HpIconPart.Path(
            d = "M9 14.5c0-1-.6-1.9-1.4-2.6A6 6 0 1 1 16.4 11.9c-.8.7-1.4 1.6-1.4 2.6v.5H9z",
            role = HpIconRole.F,
        ),
        HpIconPart.Rect(x = 9f, y = 17.5f, width = 6f, height = 3.5f, radius = 1.5f, role = HpIconRole.O),
    ),
    HpIconName("code") to listOf(
        HpIconPart.Rect(x = 3f, y = 4.5f, width = 18f, height = 15f, radius = 3.5f, role = HpIconRole.F),
        HpIconPart.Path(d = "M9.5 9.5 7 12l2.5 2.5M14.5 9.5 17 12l-2.5 2.5", role = HpIconRole.OS),
    ),
    HpIconName("checklist") to listOf(
        HpIconPart.Rect(x = 4f, y = 3.5f, width = 16f, height = 17f, radius = 3.5f, role = HpIconRole.F),
        HpIconPart.Path(d = "M7.75 9.25l1.5 1.5 2.75-2.75", role = HpIconRole.KO),
        HpIconPart.Path(d = "M14 9.5h2.25M7.75 15h8.5"),
    ),
    HpIconName("calendar") to listOf(
        HpIconPart.Rect(x = 3.5f, y = 5f, width = 17f, height = 15.5f, radius = 3.5f, role = HpIconRole.F),
        HpIconPart.Path(d = "M8 3v3.5M16 3v3.5M3.5 10h17"),
        HpIconPart.Circle(cx = 15.5f, cy = 15.25f, radius = 1.5f, role = HpIconRole.O),
    ),
    HpIconName("mail") to listOf(
        HpIconPart.Rect(x = 3f, y = 5f, width = 18f, height = 14f, radius = 3.5f, role = HpIconRole.F),
        HpIconPart.Path(d = "M7 9.5l5 3.5 5-3.5", role = HpIconRole.OS),
    ),
)
