package com.habitspen.feature.settings.data

import com.habitspen.core.testing.FakeAnswer
import com.habitspen.core.testing.Fate
import com.habitspen.core.testing.SharedFiles
import com.habitspen.feature.settings.AccountPhone
import com.habitspen.feature.settings.onAccountPhone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

private const val FULL = 400

/** An import into an account goes to the server once and ends one of three ways (DA-01, 04c §6). */
public class ImportIntoAccountTest {

    private val storage = FakeDocuments()

    private fun AccountPhone.picked(): DataViewModel {
        val model = DataViewModel(store = store, documents = storage.documents, clock = clock, io = io)
        storage.hold(uri = "sample", words = SharedFiles.readSharedText("import-cases/habits-sample.csv"))
        model.pick(DataAction.IMPORT, "sample")
        settle()
        return model
    }

    private fun AccountPhone.sent(model: DataViewModel): DataUiState {
        model.onEvent(DataEvent.ConfirmImport)
        settle()
        return model.state.value
    }

    private fun AccountPhone.imports(): Int = server.requests.count { it.asked == "POST /import" }

    @Test
    public fun `it is sent once and the sheet closes`() {
        onAccountPhone {
            val state = sent(picked())

            assertEquals(1, imports())
            assertNull(state.import)
            assertNull(state.busy)
            assertEquals(DataNotice.Imported, state.notice)
        }
    }

    @Test
    public fun `a failed sync afterwards says the phone will catch up`() {
        onAccountPhone {
            val model = picked()
            server.fate = { if (it.asked == "POST /sync") Fate.LOST_ON_THE_WAY else Fate.ANSWERED }

            assertEquals(DataNotice.ImportedNotSynced, sent(model).notice)
        }
    }

    @Test
    public fun `an answer that never comes closes the sheet, so it isn't sent again`() {
        onAccountPhone {
            val model = picked()
            server.fate = { if (it.asked == "POST /import") Fate.ANSWER_LOST else Fate.ANSWERED }

            val state = sent(model)

            assertEquals(DataNotice.ImportUnknown, state.notice)
            assertNull(state.import)
            assertEquals(1, imports())
        }
    }

    @Test
    public fun `what the server refuses is said and the sheet stays for another try`() {
        onAccountPhone {
            val model = picked()
            server.answerInstead = { asked ->
                if (asked.asked == "POST /import") FakeAnswer(FULL, """{"detail": "Too many habits."}""") else null
            }

            val state = sent(model)

            assertEquals(ImportError.Said("Too many habits."), state.import?.error)
            assertEquals(false, state.import?.isImporting)
            server.answerInstead = { null }
            assertEquals(DataNotice.Imported, sent(model).notice)
        }
    }
}
