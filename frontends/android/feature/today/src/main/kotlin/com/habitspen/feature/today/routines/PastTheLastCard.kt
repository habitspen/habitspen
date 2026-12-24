package com.habitspen.feature.today.routines

import com.habitspen.core.designsystem.controls.HpTabSwipe

/**
 * Shares one drag of the Routine cards with the tabs (`today_carousel.dart`, the overscroll it hands
 * on): what runs past the last card moves the tabs, and a drag back returns them before it turns a
 * card.
 */
internal class PastTheLastCard(private val tabs: HpTabSwipe?) {
    private var lentPx = 0f
    private var isDriving = false

    /**
     * Moves the tabs by their part of a drag of [dxPx] and returns the cards' part. The cards can
     * still go [roomPx] further on.
     */
    fun share(dxPx: Float, roomPx: Float): Float {
        val forTabs = if (dxPx < 0f) (dxPx + roomPx).coerceAtMost(0f) else dxPx.coerceAtMost(lentPx)
        val shell = tabs
        if (shell == null || forTabs == 0f || !(isDriving || shell.isEnabled())) return dxPx
        if (!isDriving) shell.start()
        isDriving = true
        shell.dragBy(forTabs)
        lentPx -= forTabs
        return dxPx - forTabs
    }

    /** Lets the tabs go, and returns the finger's speed as far as it still concerns the cards. */
    fun letGo(velocityPx: Float): Float {
        if (!isDriving) return velocityPx
        val tabsHadIt = lentPx > 0f
        tabs?.end?.invoke(if (tabsHadIt) velocityPx else 0f)
        isDriving = false
        lentPx = 0f
        return if (tabsHadIt) 0f else velocityPx
    }
}
