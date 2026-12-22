package com.habitspen.core.model

/**
 * Wire identifier for a habit or routine icon (`""` means automatic).
 *
 * Unknown habit icon names are preserved as stored and drawn as automatic by the UI.
 */
@JvmInline
public value class IconKey(
    /** Wire and database icon name, or `""` for [AUTOMATIC]. */
    public val wire: String,
) {
    /** True when this key is one of the 81 built-in habit icons in [IconSet]. */
    public val isHabitIcon: Boolean
        get() = this in HABIT_ICON_SET

    /** True when this key is one of the 20 built-in routine icons in [ROUTINE_ICONS]. */
    public val isRoutineIcon: Boolean
        get() = this in ROUTINE_ICON_SET

    /** Known icon sets and wire parsing for [IconKey]. */
    public companion object {
        /** Sentinel meaning the app chooses the icon automatically. */
        public val AUTOMATIC: IconKey = IconKey("")

        /** The 20 routine icons in picker order, matching `shared/habit-icons.json`. */
        public val ROUTINE_ICONS: List<IconKey> = listOf(
            "sunrise",
            "sun",
            "moon",
            "clock",
            "coffee",
            "utensils",
            "briefcase",
            "book",
            "dumbbell",
            "run",
            "calm",
            "prayer",
            "house",
            "broom",
            "friends",
            "car",
            "pill",
            "bed",
            "leaf",
            "heart",
        ).map(::IconKey)

        /** All 81 habit icons in picker order across every [IconSet]. */
        public val HABIT_ICONS: List<IconKey> = IconSet.entries.flatMap { it.icons }

        private val HABIT_ICON_SET: Set<IconKey> = HABIT_ICONS.toSet()
        private val ROUTINE_ICON_SET: Set<IconKey> = ROUTINE_ICONS.toSet()

        /**
         * Parses a routine icon from wire string [raw], returning [AUTOMATIC] unless it is
         * one of the 20 [ROUTINE_ICONS].
         */
        public fun routineFromWire(raw: String?): IconKey {
            if (raw.isNullOrEmpty()) return AUTOMATIC
            val key = IconKey(raw)
            return if (key.isRoutineIcon) key else AUTOMATIC
        }
    }
}

/**
 * The 11 named sets of habit icons in picker order, matching `shared/habit-icons.json`.
 *
 * Labels and vector drawings live in `:core:designsystem`.
 */
public enum class IconSet(
    /** Name matching `shared/habit-icons.json` `habit_groups[].name`. */
    public val wireName: String,
    /** Habit icons belonging to this set, in picker order. */
    public val icons: List<IconKey>,
) {
    /** Health icon set. */
    HEALTH(
        wireName = "Health",
        icons = iconKeys("heart", "water", "pill", "bed", "alarm", "tooth", "eye", "scale", "bath"),
    ),

    /** Fitness icon set. */
    FITNESS(
        wireName = "Fitness",
        icons = iconKeys(
            "run",
            "walk",
            "dumbbell",
            "bike",
            "swim",
            "stretch",
            "ball",
            "hike",
            "timer",
            "flame",
        ),
    ),

    /** Mind icon set. */
    MIND(
        wireName = "Mind",
        icons = iconKeys("calm", "prayer", "smile", "journal", "target", "hourglass", "star"),
    ),

    /** Food & drink icon set. */
    FOOD_AND_DRINK(
        wireName = "Food & drink",
        icons = iconKeys("utensils", "coffee", "fruit", "veggies", "salad", "drink", "cooking"),
    ),

    /** Learning & work icon set. */
    LEARNING_AND_WORK(
        wireName = "Learning & work",
        icons = iconKeys(
            "book",
            "graduation",
            "pencil",
            "laptop",
            "briefcase",
            "lightbulb",
            "code",
            "checklist",
            "calendar",
            "mail",
        ),
    ),

    /** Home icon set. */
    HOME(
        wireName = "Home",
        icons = iconKeys("house", "broom", "laundry", "dishes", "plant", "trash", "groceries"),
    ),

    /** Money icon set. */
    MONEY(
        wireName = "Money",
        icons = iconKeys("wallet", "savings", "card", "budget", "investing", "shopping"),
    ),

    /** People icon set. */
    PEOPLE(
        wireName = "People",
        icons = iconKeys("phone", "friends", "chat", "gift", "pet"),
    ),

    /** Hobbies icon set. */
    HOBBIES(
        wireName = "Hobbies",
        icons = iconKeys("music", "headphones", "mic", "camera", "art", "games", "movies"),
    ),

    /** Outdoors icon set. */
    OUTDOORS(
        wireName = "Outdoors",
        icons = iconKeys("sun", "sunrise", "moon", "leaf", "tree", "globe", "car"),
    ),

    /** Cut back icon set. */
    CUT_BACK(
        wireName = "Cut back",
        icons = iconKeys("shield", "ban", "smoking", "alcohol", "sweets", "tv"),
    ),
}

private fun iconKeys(vararg names: String): List<IconKey> = names.map(::IconKey)
