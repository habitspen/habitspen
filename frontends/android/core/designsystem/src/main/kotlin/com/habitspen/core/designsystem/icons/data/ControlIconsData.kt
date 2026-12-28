// Taken over from the Flutter app (hp_icons.dart, 4.1.2). IconShapesTest compares it with flutter-answers/icons.json.
package com.habitspen.core.designsystem.icons.data

import com.habitspen.core.designsystem.icons.HpIconName
import com.habitspen.core.designsystem.icons.HpIconPart
import com.habitspen.core.designsystem.icons.HpIconRole

internal val controlIconsData: Map<HpIconName, List<HpIconPart>> = mapOf(
    HpIconName("check") to listOf(
        HpIconPart.Path(d = "M5 12.5l4.5 4.5L19 7.5", role = HpIconRole.KO),
    ),
    HpIconName("plus") to listOf(
        HpIconPart.Path(d = "M12 5v14M5 12h14"),
    ),
    HpIconName("bell") to listOf(
        HpIconPart.Path(d = "M6 8a6 6 0 0 1 12 0c0 7 3 9 3 9H3s3-2 3-9M10.3 21a1.94 1.94 0 0 0 3.4 0"),
    ),
    HpIconName("later") to listOf(
        HpIconPart.Path(d = "M12 22a10 10 0 1 0 0-20 10 10 0 0 0 0 20zM12 6v6l4 2"),
    ),
    HpIconName("sound") to listOf(
        HpIconPart.Path(d = "M11 5L6 9H2v6h4l5 4V5zM15.54 8.46a5 5 0 0 1 0 7.07M19.07 4.93a10 10 0 0 1 0 14.14"),
    ),
    HpIconName("vibe") to listOf(
        HpIconPart.Path(d = "M8 4h8a1 1 0 0 1 1 1v14a1 1 0 0 1-1 1H8a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1zM3 9v6M21 9v6"),
    ),
    HpIconName("left") to listOf(
        HpIconPart.Path(d = "m14.5 6-6 6 6 6"),
    ),
    HpIconName("right") to listOf(
        HpIconPart.Path(d = "m9.5 6 6 6-6 6"),
    ),
    HpIconName("arrow") to listOf(
        HpIconPart.Path(d = "M5 12h14M13 6l6 6-6 6"),
    ),
    HpIconName("layout") to listOf(
        HpIconPart.Rect(x = 3.5f, y = 3.5f, width = 17f, height = 7.25f, radius = 1.5f, role = HpIconRole.O),
        HpIconPart.Rect(x = 3.5f, y = 13.25f, width = 7.25f, height = 7.25f, radius = 1.5f, role = HpIconRole.F),
        HpIconPart.Rect(x = 13.25f, y = 13.25f, width = 7.25f, height = 7.25f, radius = 1.5f, role = HpIconRole.F),
    ),
    HpIconName("expand") to listOf(
        HpIconPart.Path(d = "M20.5 3.5l-6 6M3.5 20.5l6-6"),
        HpIconPart.Path(d = "M14.5 3.5h6v6M9.5 20.5h-6v-6", role = HpIconRole.OS),
    ),
    HpIconName("shrink") to listOf(
        HpIconPart.Path(d = "M14 10l6.5-6.5M10 14l-6.5 6.5"),
        HpIconPart.Path(d = "M14 4v6h6M10 20v-6H4", role = HpIconRole.OS),
    ),
    HpIconName("list") to listOf(
        HpIconPart.Path(d = "M10 6h11M10 12h11M10 18h11M3 6l1.5 1.5L7 5M3 12l1.5 1.5L7 11M3 18l1.5 1.5L7 17"),
    ),
    HpIconName("offline") to listOf(
        HpIconPart.Path(
            d = "M1 1l22 22M16.72 11.06A10.94 10.94 0 0 1 19 12.55M5 12.55a10.94 10.94 0 0 1 5.17-2.3" +
                "9M10.71 5.05A16 16 0 0 1 22.58 9M1.42 9a15.91 15.91 0 0 1 4.7-2.88M8.53 16.11a6 6 0 " +
                "0 1 6.95 0M12 20h.01",
        ),
    ),
    HpIconName("finger") to listOf(
        HpIconPart.Path(
            d = "M12 11v4M8 8.5a5 5 0 0 1 8.5 2.5c0 3-1 5-2 7M6.5 12c0 3.5.8 5.5 2 7.5M12 3a8 8 0 0 1" +
                " 8 8c0 2.5-.3 4.5-1 6.5M4.3 8A8 8 0 0 1 8 4",
        ),
    ),
    HpIconName("sync") to listOf(
        HpIconPart.Path(
            d = "M23 4v6h-6M1 20v-6h6M3.51 9a9 9 0 0 1 14.85-3.36L23 10M1 14l4.64 4.36A9 9 0 0 0 20.49 15",
        ),
    ),
    HpIconName("archive") to listOf(
        HpIconPart.Rect(x = 3f, y = 4f, width = 18f, height = 5f, radius = 1.75f, role = HpIconRole.O),
        HpIconPart.Path(d = "M4.5 9h15v8.5a3 3 0 0 1-3 3h-9a3 3 0 0 1-3-3z", role = HpIconRole.F),
        HpIconPart.Path(d = "M10 13h4"),
    ),
    HpIconName("key") to listOf(
        HpIconPart.Path(
            d = "M21 2l-2 2m-7.61 7.61a5.5 5.5 0 1 1-7.78 7.78 5.5 5.5 0 0 1 7.78-7.78zm0 0L15.5 7.5m" +
                "0 0l3 3L22 7l-3-3m-3.5 3.5L19 4",
        ),
    ),
    HpIconName("signin") to listOf(
        HpIconPart.Path(d = "M15 3h4a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2h-4M10 17l5-5-5-5M15 12H3"),
    ),
    HpIconName("signout") to listOf(
        HpIconPart.Path(d = "M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4M16 17l5-5-5-5M21 12H9"),
    ),
    HpIconName("download") to listOf(
        HpIconPart.Path(d = "M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4M7 10l5 5 5-5M12 15V3"),
    ),
    HpIconName("info") to listOf(
        HpIconPart.Path(d = "M12 22a10 10 0 1 0 0-20 10 10 0 0 0 0 20zM12 16v-4M12 8h.01"),
    ),
    HpIconName("external") to listOf(
        HpIconPart.Path(d = "M18 13v6a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h6M15 3h6v6M10 14L21 3"),
    ),
    HpIconName("down") to listOf(
        HpIconPart.Path(d = "M6 9l6 6 6-6"),
    ),
    HpIconName("close") to listOf(
        HpIconPart.Path(d = "M18 6L6 18M6 6l12 12"),
    ),
    HpIconName("shieldAlert") to listOf(
        HpIconPart.Path(d = "M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10zM12 8v4M12 16h.01"),
    ),
    HpIconName("history") to listOf(
        HpIconPart.Path(d = "M3 12a9 9 0 1 0 3-6.7L3 8M3 3v5h5M12 7v5l3 3"),
    ),
    HpIconName("cloudCheck") to listOf(
        HpIconPart.Path(d = "M17.5 19H9a7 7 0 1 1 6.71-9h1.79a4.5 4.5 0 1 1 0 9zM9 14l2 2 4-4"),
    ),
    HpIconName("refresh") to listOf(
        HpIconPart.Path(d = "M21 12a9 9 0 1 1-3-6.7L21 8M21 3v5h-5"),
    ),
    HpIconName("bellOff") to listOf(
        HpIconPart.Path(
            d = "M13.73 21a2 2 0 0 1-3.46 0M18.63 13A17.9 17.9 0 0 1 18 8M6.26 6.26A5.9 5.9 0 0 0 6 8" +
                "c0 7-3 9-3 9h14M18 8a6 6 0 0 0-9.33-5M1 1l22 22",
        ),
    ),
    HpIconName("user") to listOf(
        HpIconPart.Path(d = "M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2M12 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8z"),
    ),
    HpIconName("sparkle") to listOf(
        HpIconPart.Path(d = "M12 2.5l2.6 5.6 6.1.7-4.5 4.2 1.2 6-5.4-3-5.4 3 1.2-6-4.5-4.2 6.1-.7z"),
    ),
    HpIconName("monitor") to listOf(
        HpIconPart.Path(d = "M4 4h16a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1zM8 20h8M12 16v4"),
    ),
    HpIconName("arrowUpRight") to listOf(
        HpIconPart.Path(d = "M7 17L17 7M8 7h9v9"),
    ),
    HpIconName("arrowDownRight") to listOf(
        HpIconPart.Path(d = "M7 7l10 10M17 8v9H8"),
    ),
    HpIconName("play") to listOf(
        HpIconPart.Path(d = "M7 4l13 8-13 8z"),
    ),
    HpIconName("minus") to listOf(
        HpIconPart.Path(d = "M5 12h14"),
    ),
    HpIconName("grip") to listOf(
        HpIconPart.Path(d = "M9 5h.01M15 5h.01M9 12h.01M15 12h.01M9 19h.01M15 19h.01"),
    ),
    HpIconName("up") to listOf(
        HpIconPart.Path(d = "M18 15l-6-6-6 6"),
    ),
    HpIconName("search") to listOf(
        HpIconPart.Path(d = "M11 19a8 8 0 1 0 0-16 8 8 0 0 0 0 16zM21 21l-4.35-4.35"),
    ),
    HpIconName("shuffle") to listOf(
        HpIconPart.Path(d = "M16 3h5v5M4 20L21 3M21 16v5h-5M15 15l6 6M4 4l5 5"),
    ),
    HpIconName("ai") to listOf(
        HpIconPart.Path(
            d = "M12 3c.6 4.2 2.8 6.4 7 7-4.2.6-6.4 2.8-7 7-.6-4.2-2.8-6.4-7-7 4.2-.6 6.4-2.8 7-7zM19" +
                " 16c.3 1.4 1.1 2.2 2.5 2.5-1.4.3-2.2 1.1-2.5 2.5-.3-1.4-1.1-2.2-2.5-2.5 1.4-.3 2.2-1" +
                ".1 2.5-2.5z",
        ),
    ),
    HpIconName("copy") to listOf(
        HpIconPart.Path(
            d = "M9 9h11a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H9a2 2 0 0 1-2-2v-9a2 2 0 0 1 2-2zM5 15H4a2 2 0" +
                " 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1",
        ),
    ),
    HpIconName("diamond") to listOf(
        HpIconPart.Path(d = "M6.5 4.5h11l3 4.5L12 20 3.5 9z", role = HpIconRole.F),
        HpIconPart.Path(d = "M3.5 9h17M10 4.5 8.5 9 12 20l3.5-11L14 4.5"),
    ),
    HpIconName("slip") to listOf(
        HpIconPart.Circle(cx = 12f, cy = 12f, radius = 8.5f, role = HpIconRole.F),
        HpIconPart.Path(d = "M9.5 9.5l5 5M14.5 9.5l-5 5", role = HpIconRole.OS),
    ),
    HpIconName("pen") to listOf(
        HpIconPart.Path(d = "M15.5 4.5a2.12 2.12 0 0 1 3 3L8 18l-4 1 1-4z"),
        HpIconPart.Path(d = "M13.5 6.5l3 3", role = HpIconRole.OS),
    ),
    HpIconName("grow") to listOf(
        HpIconPart.Path(d = "M20.5 3.5l-6 6M3.5 20.5l6-6"),
        HpIconPart.Path(d = "M14.5 3.5h6v6M9.5 20.5h-6v-6", role = HpIconRole.OS),
    ),
    HpIconName("cl") to listOf(
        HpIconPart.Path(d = "m14.5 6-6 6 6 6"),
    ),
    HpIconName("cr") to listOf(
        HpIconPart.Path(d = "m9.5 6 6 6-6 6"),
    ),
    HpIconName("calendarMonth") to listOf(
        HpIconPart.Rect(x = 3.5f, y = 5f, width = 17f, height = 15.5f, radius = 3.5f, role = HpIconRole.F),
        HpIconPart.Path(d = "M8 3v3.5M16 3v3.5M3.5 10h17"),
        HpIconPart.Circle(cx = 15.5f, cy = 15.25f, radius = 1.5f, role = HpIconRole.O),
    ),
    HpIconName("filter") to listOf(
        HpIconPart.Path(d = "M4 6h16M7 12h10M10 18h4"),
    ),
    HpIconName("link") to listOf(
        HpIconPart.Path(d = "M10 13a5 5 0 0 0 7.54.54l3-3a5 5 0 0 0-7.07-7.07l-1.72 1.71"),
        HpIconPart.Path(d = "M14 11a5 5 0 0 0-7.54-.54l-3 3a5 5 0 0 0 7.07 7.07l1.71-1.71"),
    ),
    HpIconName("hash") to listOf(
        HpIconPart.Path(d = "M4 9h16M4 15h16M10 3L8 21M16 3l-2 18"),
    ),
    HpIconName("server") to listOf(
        HpIconPart.Rect(x = 3.5f, y = 4f, width = 17f, height = 6.5f, radius = 2.2f, role = HpIconRole.F),
        HpIconPart.Rect(x = 3.5f, y = 13.5f, width = 17f, height = 6.5f, radius = 2.2f, role = HpIconRole.F),
        HpIconPart.Circle(cx = 7.25f, cy = 7.25f, radius = 1f, role = HpIconRole.O),
        HpIconPart.Circle(cx = 7.25f, cy = 16.75f, radius = 1f, role = HpIconRole.O),
        HpIconPart.Path(d = "M11.5 7.25h5M11.5 16.75h5"),
    ),
    HpIconName("bold") to listOf(
        HpIconPart.Path(d = "M7 5h6a3.5 3.5 0 0 1 0 7H7z"),
        HpIconPart.Path(d = "M7 12h7a3.5 3.5 0 0 1 0 7H7z"),
    ),
    HpIconName("italic") to listOf(
        HpIconPart.Path(d = "M10 5h8M6 19h8M14 5l-4 14"),
    ),
    HpIconName("underline") to listOf(
        HpIconPart.Path(d = "M7 4.5v7a5 5 0 0 0 10 0v-7M5.5 19.5h13"),
    ),
    HpIconName("moreHorizontal") to listOf(
        HpIconPart.Circle(cx = 6f, cy = 12f, radius = 1.5f, role = HpIconRole.F),
        HpIconPart.Circle(cx = 12f, cy = 12f, radius = 1.5f, role = HpIconRole.F),
        HpIconPart.Circle(cx = 18f, cy = 12f, radius = 1.5f, role = HpIconRole.F),
    ),
)
