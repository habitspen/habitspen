package com.habitspen.feature.settings.notifications

import com.habitspen.core.reminders.Reminders
import com.habitspen.core.testing.MutableClock
import com.habitspen.feature.settings.data.GuestPhone
import kotlinx.coroutines.flow.launchIn
import org.robolectric.RuntimeEnvironment
import java.time.LocalDate
import java.time.LocalTime

/** The page's model on this phone, watched as if the page were open at noon on [day]. */
internal fun GuestPhone.notificationsModel(day: LocalDate): NotificationsViewModel {
    val reminders = Reminders(
        context = RuntimeEnvironment.getApplication(),
        store = store,
        clock = MutableClock(date = day, time = LocalTime.NOON),
        scope = scope.backgroundScope,
        io = io,
    )
    val model = NotificationsViewModel(store, reminders, default = io)
    model.state.launchIn(scope.backgroundScope)
    return model
}
