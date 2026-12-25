package com.habitspen.feature.auth.login

/** Opens the server's own pages in the browser. */
internal class WebPages(val openTerms: () -> Unit, val openPrivacy: () -> Unit)
