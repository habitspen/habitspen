package com.habitspen.feature.settings.appearance

import com.habitspen.core.data.DeviceSetting
import com.habitspen.core.model.ThemeId
import com.habitspen.feature.settings.data.onGuestPhone
import kotlinx.coroutines.flow.first
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

/** What is chosen is written to the phone and comes back from it (ST-03). */
class AppearanceViewModelTest {

    @Test
    fun `a chosen theme is stored and shown`() = onGuestPhone {
        val model = AppearanceViewModel(store)
        model.onEvent(AppearanceEvent.Choose(DeviceSetting.Theme(ThemeId.GLASS)))
        val shown = model.state.first { it.appearance.theme == ThemeId.GLASS }

        assertEquals(expected = ThemeId.GLASS, actual = shown.appearance.theme)
        assertEquals(expected = ThemeId.GLASS, actual = snapshot.meta.appearance.theme)
    }
}
