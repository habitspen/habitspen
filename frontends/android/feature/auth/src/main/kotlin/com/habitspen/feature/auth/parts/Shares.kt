package com.habitspen.feature.auth.parts

/** How far along something is: this number, kept between none (0) and all (1). */
internal fun Float.asShare(): Float = coerceIn(minimumValue = 0f, maximumValue = 1f)
