// Taken over from the Flutter app (hp_icons.dart, 4.1.2). IconShapesTest compares it with flutter-answers/icons.json.
package com.habitspen.core.designsystem.icons.data

import com.habitspen.core.designsystem.icons.HpIconCatalogEntry
import com.habitspen.core.designsystem.icons.HpIconName
import com.habitspen.core.designsystem.icons.HpIconPart
import com.habitspen.core.designsystem.icons.HpIconSetSpec
import com.habitspen.core.model.IconKey
import com.habitspen.core.model.IconSet

internal val iconSpecsByName: Map<HpIconName, List<HpIconPart>> = buildMap {
    putAll(healthIconsData)
    putAll(fitnessIconsData)
    putAll(mindIconsData)
    putAll(foodAndDrinkIconsData)
    putAll(learningAndWorkIconsData)
    putAll(homeIconsData)
    putAll(moneyIconsData)
    putAll(peopleIconsData)
    putAll(hobbiesIconsData)
    putAll(outdoorsIconsData)
    putAll(cutBackIconsData)
    putAll(barIconsData)
    putAll(routineOnlyIconsData)
    putAll(controlIconsData)
}

/** All 11 habit icon sets and 81 icons in picker order, matching `shared/habit-icons.json`. */
public val habitIconSets: List<HpIconSetSpec> = listOf(
    HpIconSetSpec(
        set = IconSet.HEALTH,
        name = "Health",
        entries = listOf(
            HpIconCatalogEntry(key = IconKey("heart"), icon = HpIconName("heart"), displayName = "Heart"),
            HpIconCatalogEntry(key = IconKey("water"), icon = HpIconName("water"), displayName = "Water"),
            HpIconCatalogEntry(key = IconKey("pill"), icon = HpIconName("pill"), displayName = "Medicine"),
            HpIconCatalogEntry(key = IconKey("bed"), icon = HpIconName("bed"), displayName = "Sleep"),
            HpIconCatalogEntry(key = IconKey("alarm"), icon = HpIconName("alarm"), displayName = "Wake up"),
            HpIconCatalogEntry(key = IconKey("tooth"), icon = HpIconName("tooth"), displayName = "Teeth"),
            HpIconCatalogEntry(key = IconKey("eye"), icon = HpIconName("eye"), displayName = "Eyes"),
            HpIconCatalogEntry(key = IconKey("scale"), icon = HpIconName("scale"), displayName = "Weight"),
            HpIconCatalogEntry(key = IconKey("bath"), icon = HpIconName("bath"), displayName = "Bath"),
        ),
    ),
    HpIconSetSpec(
        set = IconSet.FITNESS,
        name = "Fitness",
        entries = listOf(
            HpIconCatalogEntry(key = IconKey("run"), icon = HpIconName("run"), displayName = "Running"),
            HpIconCatalogEntry(key = IconKey("walk"), icon = HpIconName("walk"), displayName = "Walking"),
            HpIconCatalogEntry(key = IconKey("dumbbell"), icon = HpIconName("dumbbell"), displayName = "Workout"),
            HpIconCatalogEntry(key = IconKey("bike"), icon = HpIconName("bike"), displayName = "Cycling"),
            HpIconCatalogEntry(key = IconKey("swim"), icon = HpIconName("swim"), displayName = "Swimming"),
            HpIconCatalogEntry(key = IconKey("stretch"), icon = HpIconName("stretch"), displayName = "Stretching"),
            HpIconCatalogEntry(key = IconKey("ball"), icon = HpIconName("ball"), displayName = "Sports"),
            HpIconCatalogEntry(key = IconKey("hike"), icon = HpIconName("hike"), displayName = "Hiking"),
            HpIconCatalogEntry(key = IconKey("timer"), icon = HpIconName("timer"), displayName = "Timer"),
            HpIconCatalogEntry(key = IconKey("flame"), icon = HpIconName("flame"), displayName = "Flame"),
        ),
    ),
    HpIconSetSpec(
        set = IconSet.MIND,
        name = "Mind",
        entries = listOf(
            HpIconCatalogEntry(key = IconKey("calm"), icon = HpIconName("calm"), displayName = "Breathing"),
            HpIconCatalogEntry(key = IconKey("prayer"), icon = HpIconName("prayer"), displayName = "Prayer"),
            HpIconCatalogEntry(key = IconKey("smile"), icon = HpIconName("smile"), displayName = "Mood"),
            HpIconCatalogEntry(key = IconKey("journal"), icon = HpIconName("journal"), displayName = "Journal"),
            HpIconCatalogEntry(key = IconKey("target"), icon = HpIconName("target"), displayName = "Goal"),
            HpIconCatalogEntry(key = IconKey("hourglass"), icon = HpIconName("hourglass"), displayName = "Patience"),
            HpIconCatalogEntry(key = IconKey("star"), icon = HpIconName("star"), displayName = "Star"),
        ),
    ),
    HpIconSetSpec(
        set = IconSet.FOOD_AND_DRINK,
        name = "Food & drink",
        entries = listOf(
            HpIconCatalogEntry(key = IconKey("utensils"), icon = HpIconName("utensils"), displayName = "Meal"),
            HpIconCatalogEntry(key = IconKey("coffee"), icon = HpIconName("coffee"), displayName = "Cup"),
            HpIconCatalogEntry(key = IconKey("fruit"), icon = HpIconName("fruit"), displayName = "Fruit"),
            HpIconCatalogEntry(key = IconKey("veggies"), icon = HpIconName("veggies"), displayName = "Veggies"),
            HpIconCatalogEntry(key = IconKey("salad"), icon = HpIconName("salad"), displayName = "Salad"),
            HpIconCatalogEntry(key = IconKey("drink"), icon = HpIconName("drink"), displayName = "Drink"),
            HpIconCatalogEntry(key = IconKey("cooking"), icon = HpIconName("cooking"), displayName = "Cooking"),
        ),
    ),
    HpIconSetSpec(
        set = IconSet.LEARNING_AND_WORK,
        name = "Learning & work",
        entries = listOf(
            HpIconCatalogEntry(key = IconKey("book"), icon = HpIconName("book"), displayName = "Book"),
            HpIconCatalogEntry(key = IconKey("graduation"), icon = HpIconName("graduation"), displayName = "Study"),
            HpIconCatalogEntry(key = IconKey("pencil"), icon = HpIconName("pencil"), displayName = "Pen"),
            HpIconCatalogEntry(key = IconKey("laptop"), icon = HpIconName("laptop"), displayName = "Laptop"),
            HpIconCatalogEntry(key = IconKey("briefcase"), icon = HpIconName("briefcase"), displayName = "Work"),
            HpIconCatalogEntry(key = IconKey("lightbulb"), icon = HpIconName("lightbulb"), displayName = "Idea"),
            HpIconCatalogEntry(key = IconKey("code"), icon = HpIconName("code"), displayName = "Code"),
            HpIconCatalogEntry(key = IconKey("checklist"), icon = HpIconName("checklist"), displayName = "To-do"),
            HpIconCatalogEntry(key = IconKey("calendar"), icon = HpIconName("calendar"), displayName = "Plan"),
            HpIconCatalogEntry(key = IconKey("mail"), icon = HpIconName("mail"), displayName = "Email"),
        ),
    ),
    HpIconSetSpec(
        set = IconSet.HOME,
        name = "Home",
        entries = listOf(
            HpIconCatalogEntry(key = IconKey("house"), icon = HpIconName("house"), displayName = "Home"),
            HpIconCatalogEntry(key = IconKey("broom"), icon = HpIconName("broom"), displayName = "Cleaning"),
            HpIconCatalogEntry(key = IconKey("laundry"), icon = HpIconName("laundry"), displayName = "Laundry"),
            HpIconCatalogEntry(key = IconKey("dishes"), icon = HpIconName("dishes"), displayName = "Dishes"),
            HpIconCatalogEntry(key = IconKey("plant"), icon = HpIconName("plant"), displayName = "Plants"),
            HpIconCatalogEntry(key = IconKey("trash"), icon = HpIconName("trash"), displayName = "Bins"),
            HpIconCatalogEntry(key = IconKey("groceries"), icon = HpIconName("groceries"), displayName = "Groceries"),
        ),
    ),
    HpIconSetSpec(
        set = IconSet.MONEY,
        name = "Money",
        entries = listOf(
            HpIconCatalogEntry(key = IconKey("wallet"), icon = HpIconName("wallet"), displayName = "Money"),
            HpIconCatalogEntry(key = IconKey("savings"), icon = HpIconName("savings"), displayName = "Savings"),
            HpIconCatalogEntry(key = IconKey("card"), icon = HpIconName("card"), displayName = "Spending"),
            HpIconCatalogEntry(key = IconKey("budget"), icon = HpIconName("budget"), displayName = "Budget"),
            HpIconCatalogEntry(key = IconKey("investing"), icon = HpIconName("investing"), displayName = "Investing"),
            HpIconCatalogEntry(key = IconKey("shopping"), icon = HpIconName("shopping"), displayName = "Shopping"),
        ),
    ),
    HpIconSetSpec(
        set = IconSet.PEOPLE,
        name = "People",
        entries = listOf(
            HpIconCatalogEntry(key = IconKey("phone"), icon = HpIconName("phone"), displayName = "Phone"),
            HpIconCatalogEntry(key = IconKey("friends"), icon = HpIconName("friends"), displayName = "Friends"),
            HpIconCatalogEntry(key = IconKey("chat"), icon = HpIconName("chat"), displayName = "Message"),
            HpIconCatalogEntry(key = IconKey("gift"), icon = HpIconName("gift"), displayName = "Gift"),
            HpIconCatalogEntry(key = IconKey("pet"), icon = HpIconName("pet"), displayName = "Pet"),
        ),
    ),
    HpIconSetSpec(
        set = IconSet.HOBBIES,
        name = "Hobbies",
        entries = listOf(
            HpIconCatalogEntry(key = IconKey("music"), icon = HpIconName("music"), displayName = "Music"),
            HpIconCatalogEntry(
                key = IconKey("headphones"),
                icon = HpIconName("headphones"),
                displayName = "Listening",
            ),
            HpIconCatalogEntry(key = IconKey("mic"), icon = HpIconName("mic"), displayName = "Singing"),
            HpIconCatalogEntry(key = IconKey("camera"), icon = HpIconName("camera"), displayName = "Photos"),
            HpIconCatalogEntry(key = IconKey("art"), icon = HpIconName("art"), displayName = "Art"),
            HpIconCatalogEntry(key = IconKey("games"), icon = HpIconName("games"), displayName = "Games"),
            HpIconCatalogEntry(key = IconKey("movies"), icon = HpIconName("movies"), displayName = "Movies"),
        ),
    ),
    HpIconSetSpec(
        set = IconSet.OUTDOORS,
        name = "Outdoors",
        entries = listOf(
            HpIconCatalogEntry(key = IconKey("sun"), icon = HpIconName("sun"), displayName = "Sun"),
            HpIconCatalogEntry(key = IconKey("sunrise"), icon = HpIconName("sunrise"), displayName = "Sunrise"),
            HpIconCatalogEntry(key = IconKey("moon"), icon = HpIconName("moon"), displayName = "Moon"),
            HpIconCatalogEntry(key = IconKey("leaf"), icon = HpIconName("leaf"), displayName = "Leaf"),
            HpIconCatalogEntry(key = IconKey("tree"), icon = HpIconName("tree"), displayName = "Nature"),
            HpIconCatalogEntry(key = IconKey("globe"), icon = HpIconName("globe"), displayName = "Travel"),
            HpIconCatalogEntry(key = IconKey("car"), icon = HpIconName("car"), displayName = "Driving"),
        ),
    ),
    HpIconSetSpec(
        set = IconSet.CUT_BACK,
        name = "Cut back",
        entries = listOf(
            HpIconCatalogEntry(key = IconKey("shield"), icon = HpIconName("shield"), displayName = "Shield"),
            HpIconCatalogEntry(key = IconKey("ban"), icon = HpIconName("ban"), displayName = "Stop"),
            HpIconCatalogEntry(key = IconKey("smoking"), icon = HpIconName("smoking"), displayName = "Smoking"),
            HpIconCatalogEntry(key = IconKey("alcohol"), icon = HpIconName("alcohol"), displayName = "Alcohol"),
            HpIconCatalogEntry(key = IconKey("sweets"), icon = HpIconName("sweets"), displayName = "Sweets"),
            HpIconCatalogEntry(key = IconKey("tv"), icon = HpIconName("tv"), displayName = "TV"),
        ),
    ),
)
