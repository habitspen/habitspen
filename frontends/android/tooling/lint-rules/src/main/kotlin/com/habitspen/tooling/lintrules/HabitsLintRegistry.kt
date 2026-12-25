package com.habitspen.tooling.lintrules

import com.android.tools.lint.client.api.IssueRegistry
import com.android.tools.lint.client.api.Vendor
import com.android.tools.lint.detector.api.CURRENT_API
import com.android.tools.lint.detector.api.Issue

/**
 * Registers all Habits Pen Android Lint checks (02b §4).
 */
public class HabitsLintRegistry : IssueRegistry() {

    override val issues: List<Issue> = listOf(
        ColorLiteralDetector.ISSUE,
        HardcodedTextDetector.ISSUE,
        ForbiddenTypeNameDetector.ISSUE,
        InterfaceAllowlistDetector.ISSUE,
        ExposedMutableStateDetector.ISSUE,
        SuppressReasonDetector.ISSUE,
        FileLengthDetector.ISSUE,
        GlossaryWordsDetector.ISSUE,
        CodePointLengthDetector.ISSUE,
        ApiOwnerDetector.ISSUE,
        LogMessageDetector.ISSUE,
        SqlConstantDetector.ISSUE,
        FeaturePublicApiDetector.ISSUE,
        ViewModelShapeDetector.ISSUE,
    )

    override val api: Int = CURRENT_API

    override val minApi: Int = CURRENT_API

    override val vendor: Vendor = Vendor(
        vendorName = "Habits Pen",
        identifier = "com.habitspen.tooling.lintrules",
    )
}
