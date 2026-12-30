package ai.antigem.ui.agents

import ai.antigem.data.remote.AgyAccounts
import ai.antigem.i18n.L
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SavedAccountsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun activeAndInactiveRowsKeepTheirActionsAligned() {
        val active = AgyAccounts.Account("first@example.org", "first@example.org", "", 0, 0, true)
        val other = active.copy(name = "long.second.address@example.org", email = "long.second.address@example.org", active = false)
        var width by mutableStateOf(320.dp)
        var busy by mutableStateOf(false)
        var switched: AgyAccounts.Account? = null
        var deleted: AgyAccounts.Account? = null
        compose.setContent {
            MaterialTheme {
                Box(Modifier.width(width)) {
                    SavedAccounts(listOf(active, other), busy, onSwitch = { switched = it }, onDelete = { deleted = it })
                }
            }
        }
        fun switch(account: AgyAccounts.Account) =
            compose.onNodeWithContentDescription(L.agents.agyAccountsUi.switch + " · " + account.name)
        fun delete(account: AgyAccounts.Account) =
            compose.onNodeWithContentDescription(L.agents.agyAccountsUi.deleteSavedCopy + " · " + account.name)
        for (size in listOf(320.dp, 220.dp)) {
            compose.runOnIdle { width = size }
            compose.onNodeWithText(active.name).assertIsSelected()
            switch(active).assertDoesNotExist()
            val first = delete(active).fetchSemanticsNode().boundsInRoot
            val second = delete(other).fetchSemanticsNode().boundsInRoot
            assertEquals(first.center.x, second.center.x, 1f)
            assertEquals(second.center.y, switch(other).fetchSemanticsNode().boundsInRoot.center.y, 1f)
            assertEquals(second.center.y, compose.onNodeWithText(other.name).fetchSemanticsNode().boundsInRoot.center.y, 1f)
        }
        switch(other).performClick()
        delete(active).performClick()
        compose.runOnIdle {
            assertEquals(other, switched)
            assertEquals(active, deleted)
            busy = true
        }
        switch(other).assertIsNotEnabled()
        delete(active).assertIsNotEnabled()
    }
}
