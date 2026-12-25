package com.habitspen.app

import android.os.Bundle
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.LogInResult
import com.habitspen.core.data.StoreState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Logs in to the throwaway account of a server on the PC, until the app has its Log in screen
 * (stage-e.md §3.4). Only this phone's own address is taken: what is typed after `am start` can be
 * read in the phone's log, so no real account may come through here.
 */
class TestLogInActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val line = TextView(this)
        setContentView(line)
        val server = intent.getStringExtra("server").orEmpty()
        if (!server.startsWith("http://localhost:")) {
            line.text = getString(R.string.test_log_in_local_only)
            return
        }
        val store = (application as HabitsApplication).graph.store
        lifecycleScope.launch {
            store.state.first { it is StoreState.Ready }
            line.text = store.enter(server).toString()
        }
    }

    private suspend fun HabitStore.enter(server: String): LogInResult {
        val result = account.logIn(
            server = server,
            email = intent.getStringExtra("email").orEmpty(),
            password = intent.getStringExtra("password").orEmpty(),
        )
        if (result !is LogInResult.Choose) return result
        return account.finishGuestLogIn(result.choice, addPhoneData = intent.getBooleanExtra("add", true))
    }
}
