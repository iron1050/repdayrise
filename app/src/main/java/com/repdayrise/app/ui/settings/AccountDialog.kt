package com.repdayrise.app.ui.settings

import android.text.format.DateUtils
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.repdayrise.app.data.account.AccountState
import com.repdayrise.app.data.account.GoogleSignIn
import com.repdayrise.app.data.account.SignInCancelled
import com.repdayrise.app.data.account.SignInResult
import com.repdayrise.app.data.account.SyncRepository
import com.repdayrise.app.data.model.countLabel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private sealed interface AccountStep {
    data object Main : AccountStep
    data class Choose(val accountHabits: Int, val phoneHabits: Int) : AccountStep
    data object ConfirmSignOut : AccountStep
    data object ConfirmDelete : AccountStep
}

/** One-line status for the Settings row. */
fun accountSubtitle(state: AccountState): String = when {
    !state.signedIn -> state.lastError ?: "Sync with the web app and your other phones"
    state.lastError != null -> state.lastError
    state.lastSyncedAt > 0 -> "Synced ${DateUtils.getRelativeTimeSpanString(state.lastSyncedAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)}"
    else -> "Syncing…"
}

@Composable
fun AccountDialog(state: AccountState, sync: SyncRepository, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var step by remember { mutableStateOf<AccountStep>(AccountStep.Main) }
    var busy by remember { mutableStateOf(false) }

    fun perform(block: suspend () -> Result<*>, onSuccess: () -> Unit = {}) {
        busy = true
        scope.launch {
            block().onSuccess { onSuccess() }.onFailure { Toast.makeText(context, it.message, Toast.LENGTH_LONG).show() }
            busy = false
        }
    }

    fun signIn() {
        val activity = context.findActivity() ?: return
        busy = true
        scope.launch {
            try {
                val idToken = GoogleSignIn.requestIdToken(activity)
                sync.signIn(idToken)
                    .onSuccess { result ->
                        when (result) {
                            SignInResult.Done -> { toast(context, "Signed in"); onDismiss() }
                            is SignInResult.NeedsChoice -> step = AccountStep.Choose(result.accountHabits, result.phoneHabits)
                        }
                    }
                    .onFailure { Toast.makeText(context, it.message, Toast.LENGTH_LONG).show() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: SignInCancelled) {
                // They closed Google's sheet; nothing to say.
            } catch (e: Exception) {
                Toast.makeText(context, e.message, Toast.LENGTH_LONG).show()
            }
            busy = false
        }
    }

    when (val s = step) {
        AccountStep.Main -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(if (state.signedIn) "Account" else "Sync your habits") },
            text = {
                Column {
                    if (!state.signedIn) {
                        Text(
                            "Sign in to keep this phone, the Dayrise web app and your other phones in step. " +
                                "Your habits stay on this phone too, and keep working offline.",
                        )
                        Spacer(Modifier.height(12.dp))
                        DialogAction("Sign in with Google", !busy) { signIn() }
                    } else {
                        Text("Signed in as ${state.email}")
                        Text(accountSubtitle(state), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(12.dp))
                        DialogAction("Sync now", !busy) { perform({ sync.syncNow() }) { toast(context, "Synced") } }
                        DialogAction("Sign out", !busy) { step = AccountStep.ConfirmSignOut }
                        DialogAction("Delete account", !busy) { step = AccountStep.ConfirmDelete }
                    }
                }
            },
            confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        )

        is AccountStep.Choose -> AlertDialog(
            onDismissRequest = {},
            title = { Text("Your account already has habits") },
            text = {
                Column {
                    Text(
                        "It has ${countLabel(s.accountHabits, "habits")} and this phone has ${countLabel(s.phoneHabits, "habits")}. " +
                            "Merging keeps both. Where the same habit is in both, the account's version wins.",
                    )
                    Spacer(Modifier.height(12.dp))
                    DialogAction("Merge both", !busy) {
                        perform({ sync.finishSignIn(keepPhoneData = true) }) { toast(context, "Signed in"); onDismiss() }
                    }
                    DialogAction("Replace this phone's habits with the account's", !busy) {
                        perform({ sync.finishSignIn(keepPhoneData = false) }) { toast(context, "Signed in"); onDismiss() }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = { sync.cancelSignIn(); step = AccountStep.Main }) { Text("Cancel") }
            },
        )

        AccountStep.ConfirmSignOut -> AlertDialog(
            onDismissRequest = { step = AccountStep.Main },
            title = { Text("Sign out?") },
            text = { Text("Your habits stay on this phone, but changes stop syncing until you sign in again.") },
            confirmButton = {
                TextButton(enabled = !busy, onClick = { perform({ sync.signOut() }) { onDismiss() } }) { Text("Sign out") }
            },
            dismissButton = { TextButton(onClick = { step = AccountStep.Main }) { Text("Cancel") } },
        )

        AccountStep.ConfirmDelete -> AlertDialog(
            onDismissRequest = { step = AccountStep.Main },
            title = { Text("Delete your account?") },
            text = {
                Text(
                    "This deletes your account and everything synced to it from the server, for good. " +
                        "The web app and your other phones lose access. Habits on this phone stay.",
                )
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = { perform({ sync.deleteAccount() }) { toast(context, "Account deleted"); onDismiss() } }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { step = AccountStep.Main }) { Text("Cancel") } },
        )
    }
}
