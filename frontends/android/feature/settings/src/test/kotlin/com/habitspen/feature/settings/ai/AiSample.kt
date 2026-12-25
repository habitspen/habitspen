package com.habitspen.feature.settings.ai

import com.habitspen.core.data.AiConnection
import com.habitspen.core.data.AiRight
import com.habitspen.feature.settings.AccountPhone
import java.time.Duration

internal val claude = ConnectionRow(
    id = "1",
    name = "Claude Desktop",
    isApp = false,
    keyStart = "hp_pat_ab",
    created = "Dec 25, 14:05",
    lastUsedAgo = "2 hours ago",
    rights = setOf(AiRight.LOG_HABITS, AiRight.WRITE_HABITS),
)

/** A key and an app connected to the account on the server. */
internal fun AccountPhone.twoConnections() {
    val now = clock.instant()
    account.connected(
        AiConnection(
            id = "key",
            isApp = false,
            name = "Laptop key",
            keyStart = "hp_pat_ab",
            rights = setOf(AiRight.LOG_HABITS, AiRight.WRITE_HABITS),
            createdAt = now - Duration.ofDays(1),
            lastUsedAt = now - Duration.ofHours(2),
        ),
    )
    account.connected(
        AiConnection(
            id = "app",
            isApp = true,
            name = "Claude",
            keyStart = "hp_at_cd",
            rights = setOf(AiRight.READ_JOURNAL),
            createdAt = now,
            lastUsedAt = null,
        ),
    )
}
