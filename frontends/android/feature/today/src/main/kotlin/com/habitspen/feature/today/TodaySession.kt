package com.habitspen.feature.today

import java.time.LocalDate

/** What Today remembers itself, beside what the store holds. */
internal data class TodaySession(
    /** The picked day; null is today, whatever day that is, so midnight moves it along. */
    val picked: LocalDate? = null,
    /** The Monday of a week looked at without picking a day in it. */
    val browsed: LocalDate? = null,
    val mode: TodayMode = TodayMode.BROWSE,
    /** How often the day in [celebratedOn] reached 100%. */
    val celebrations: Int = 0,
    val celebratedOn: LocalDate? = null,
    val notice: Noticed? = null,
    val noticeCount: Int = 0,
) {
    fun telling(notice: TodayNotice): TodaySession =
        copy(notice = Noticed(id = noticeCount + 1, notice = notice), noticeCount = noticeCount + 1)

    fun celebrating(day: LocalDate): TodaySession = copy(celebrations = celebrations + 1, celebratedOn = day)

    /** How [event] changes the screen itself; what it writes is [TodayWrites]' part. */
    fun after(event: TodayEvent, today: LocalDate): TodaySession = when (event) {
        is TodayEvent.PickDay -> copy(picked = event.day.takeIf { it != today }, browsed = null)

        is TodayEvent.ShowWeek -> copy(browsed = event.monday.takeIf { it != mondayOf(picked ?: today) })

        TodayEvent.BackToToday -> copy(picked = null, browsed = null)

        TodayEvent.EnterEditLayout -> copy(mode = TodayMode.EDITING)

        TodayEvent.OpenMenu -> copy(mode = TodayMode.MENU)

        TodayEvent.LeaveModes -> copy(mode = TodayMode.BROWSE)

        is TodayEvent.NoticeShown -> if (notice?.id == event.id) copy(notice = null) else this

        TodayEvent.CameIntoView,
        is TodayEvent.Tick,
        is TodayEvent.SetValue,
        TodayEvent.UndoClear,
        TodayEvent.FoldCompleted,
        is TodayEvent.FoldGroup,
        is TodayEvent.Arrange,
        is TodayEvent.Step,
        is TodayEvent.Resize,
        -> this
    }

    /** [content] with the screen's own state laid over it. */
    fun over(content: TodayUiState): TodayUiState = content.copy(
        score = content.score.copy(celebration = if (celebratedOn == content.today) celebrations else 0),
        mode = mode,
        notice = notice,
    )
}
