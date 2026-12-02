package com.kmab.deft.data.backup

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
@Suppress("TooManyFunctions") // The screen exposes separate manual, restore, folder and weekly actions.
internal class BackupViewModel
    @Inject
    constructor(
        private val backups: BackupRepository,
        private val weekly: WeeklyBackup,
    ) : ViewModel() {
        var folders by mutableStateOf(emptyList<RestoreFolder>())
            private set
        var options by mutableStateOf(weekly.options())
            private set
        var preview by mutableStateOf<RestorePreview?>(null)
            private set
        var operation by mutableStateOf<BackupOperation?>(null)
            private set
        var message by mutableStateOf<String?>(null)
            private set
        var messageKind by mutableStateOf(com.kmab.deft.core.designsystem.DeftNoticeKind.Error)
            private set
        var finished by mutableStateOf(false)
            private set
        private var source: Uri? = null

        fun refresh() =
            perform(BackupOperation.LOAD) {
                folders = backups.outstanding()
                options = weekly.options()
                message = backups.restoreFailure()
            }

        fun save(uri: Uri) =
            perform(BackupOperation.SAVE) {
                backups.save(uri)
                messageKind = com.kmab.deft.core.designsystem.DeftNoticeKind.Success
                message = "Backup saved and verified."
            }

        fun inspect(uri: Uri) =
            perform(BackupOperation.INSPECT) {
                cancelPreview()
                source = uri
                preview = backups.inspect(uri)
            }

        fun restore(safetyDestination: Uri?) =
            perform(BackupOperation.RESTORE) {
                val prepared = requireNotNull(preview)
                if (safetyDestination != null) {
                    require(safetyDestination != source) { "Choose a separate file for the safety backup." }
                    backups.save(safetyDestination)
                }
                withContext(Dispatchers.IO) { backups.confirm(prepared) }
                preview = null
                finished = true
            }

        fun dismissMessage() {
            message = null
        }

        fun cancelPreview() {
            val abandoned = preview
            preview = null
            source = null
            discard(abandoned)
        }

        override fun onCleared() {
            discard(preview)
            super.onCleared()
        }

        private fun discard(abandoned: RestorePreview?) {
            if (abandoned != null) {
                kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch { abandoned.stage.deleteRecursively() }
            }
        }

        fun configure(
            folder: Uri?,
            keep: Int,
        ) = perform(BackupOperation.CONFIGURE) {
            withContext(Dispatchers.IO) { weekly.configure(folder, keep) }
            options = weekly.options()
        }

        fun grant(
            folder: RestoreFolder,
            uri: Uri,
        ) = perform(BackupOperation.GRANT) {
            backups.grant(folder, uri)
            folders = backups.outstanding()
            messageKind = com.kmab.deft.core.designsystem.DeftNoticeKind.Success
            message = "Folder reconnected. Scanning for your books."
        }

        @Suppress("TooGenericExceptionCaught") // SAF providers and archive readers report heterogeneous failures.
        private fun perform(
            task: BackupOperation,
            action: suspend () -> Unit,
        ) {
            if (operation != null) return
            operation = task
            messageKind = com.kmab.deft.core.designsystem.DeftNoticeKind.Error
            message = null
            viewModelScope.launch {
                try {
                    action()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    message = failure.localizedMessage ?: "Could not complete the operation. Try again."
                } finally {
                    operation = null
                }
            }
        }
    }

internal enum class BackupOperation(
    val title: String,
    val detail: String,
) {
    LOAD("opening backup settings", "Checking this device’s folders and schedule."),
    SAVE("creating backup", "Saving your library and verifying the ZIP."),
    INSPECT("checking backup", "Verifying the archive before showing what it contains."),
    RESTORE("preparing restore", "Preparing your library for the next time you open Deft."),
    CONFIGURE("updating schedule", "Applying your weekly backup settings."),
    GRANT("reconnecting folder", "Checking folder access and starting a library scan."),
}
