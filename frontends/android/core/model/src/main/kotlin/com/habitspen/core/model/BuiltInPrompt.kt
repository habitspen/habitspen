package com.habitspen.core.model

/**
 * One of the 24 curated built-in reflection prompts (03 §2.2, exception X4).
 */
public data class BuiltInPrompt(
    /** Stable prompt identifier matching `shared/journal-prompts.json`. */
    val id: String,
    /** Exact English prompt text stored on entries when selected. */
    val text: String,
    /** Prompt topic matching `shared/journal-prompts.json` `category`. */
    val topic: PromptTopic,
)

/**
 * The 24 built-in reflection prompts in exact `shared/journal-prompts.json` order (exception X4).
 */
public val BUILT_IN_PROMPTS: List<BuiltInPrompt> = listOf(
    BuiltInPrompt(
        id = "gratitude-1",
        text = "What small moment today would you want to remember next month?",
        topic = PromptTopic.GRATITUDE,
    ),
    BuiltInPrompt(
        id = "gratitude-2",
        text = "Who made your day a little easier or lighter today?",
        topic = PromptTopic.GRATITUDE,
    ),
    BuiltInPrompt(
        id = "gratitude-3",
        text = "What ordinary thing worked smoothly today that you usually overlook?",
        topic = PromptTopic.GRATITUDE,
    ),
    BuiltInPrompt(
        id = "gratitude-4",
        text = "What skill, tool, or past choice of yours paid off today?",
        topic = PromptTopic.GRATITUDE,
    ),
    BuiltInPrompt(
        id = "energy-1",
        text = "When did your energy feel highest today, and what were you doing?",
        topic = PromptTopic.ENERGY,
    ),
    BuiltInPrompt(
        id = "energy-2",
        text = "What drained you more than expected today?",
        topic = PromptTopic.ENERGY,
    ),
    BuiltInPrompt(
        id = "energy-3",
        text = "How did sleep, food, or movement shape your mood today?",
        topic = PromptTopic.ENERGY,
    ),
    BuiltInPrompt(
        id = "energy-4",
        text = "What gave you a genuine lift without costing you later?",
        topic = PromptTopic.ENERGY,
    ),
    BuiltInPrompt(
        id = "friction-1",
        text = "Where did you hesitate or put something off today, and why?",
        topic = PromptTopic.FRICTION,
    ),
    BuiltInPrompt(
        id = "friction-2",
        text = "What annoyance repeated today that you could remove once and for all?",
        topic = PromptTopic.FRICTION,
    ),
    BuiltInPrompt(
        id = "friction-3",
        text = "What took more willpower than it should have today?",
        topic = PromptTopic.FRICTION,
    ),
    BuiltInPrompt(
        id = "friction-4",
        text = "If you could redo one hour of today, which hour and why?",
        topic = PromptTopic.FRICTION,
    ),
    BuiltInPrompt(
        id = "habits-1",
        text = "Which habit felt almost automatic today?",
        topic = PromptTopic.HABITS,
    ),
    BuiltInPrompt(
        id = "habits-2",
        text = "What cue or environment change helped (or hurt) your routine today?",
        topic = PromptTopic.HABITS,
    ),
    BuiltInPrompt(
        id = "habits-3",
        text = "If you skipped a habit today, was it timing, energy, or scope?",
        topic = PromptTopic.HABITS,
    ),
    BuiltInPrompt(
        id = "habits-4",
        text = "Which habit deserves a smaller, easier version on busy days?",
        topic = PromptTopic.HABITS,
    ),
    BuiltInPrompt(
        id = "focus-1",
        text = "What actually mattered most today, and did it get your best hours?",
        topic = PromptTopic.FOCUS,
    ),
    BuiltInPrompt(
        id = "focus-2",
        text = "What pulled your attention away when you wanted to stay locked in?",
        topic = PromptTopic.FOCUS,
    ),
    BuiltInPrompt(
        id = "focus-3",
        text = "What is one unfinished thing you can either schedule or drop?",
        topic = PromptTopic.FOCUS,
    ),
    BuiltInPrompt(
        id = "focus-4",
        text = "What deserves your first 30 minutes tomorrow morning?",
        topic = PromptTopic.FOCUS,
    ),
    BuiltInPrompt(
        id = "wind_down-1",
        text = "What can you set down tonight so tomorrow starts cleaner?",
        topic = PromptTopic.WIND_DOWN,
    ),
    BuiltInPrompt(
        id = "wind_down-2",
        text = "What is one thing you handled well enough today, even if imperfectly?",
        topic = PromptTopic.WIND_DOWN,
    ),
    BuiltInPrompt(
        id = "wind_down-3",
        text = "How does your mind feel right now in three honest words?",
        topic = PromptTopic.WIND_DOWN,
    ),
    BuiltInPrompt(
        id = "wind_down-4",
        text = "What boundary or rest would serve you best tonight?",
        topic = PromptTopic.WIND_DOWN,
    ),
)
