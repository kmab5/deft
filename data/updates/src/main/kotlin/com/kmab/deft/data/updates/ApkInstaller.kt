package com.kmab.deft.data.updates

import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageInstaller
import android.os.Build
import android.util.Log
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import java.io.IOException
import javax.inject.Inject

internal interface UpdateInstaller {
    /** Hands a verified APK to Android. The outcome arrives later through [InstallStatusReceiver]. */
    @Throws(IOException::class)
    fun install(file: File)
}

internal enum class InstallResult { SUCCESS, CANCELLED, FAILED }

private const val ACTION_INSTALL_STATUS = "com.kmab.deft.data.updates.INSTALL_STATUS"
private const val SESSION_ENTRY = "deft.apk"
internal const val UPDATES_TAG = "DeftUpdates"

internal class SessionInstaller
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : UpdateInstaller {
        override fun install(file: File) {
            val installer = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            params.setAppPackageName(context.packageName)
            params.setSize(file.length())
            val id = installer.createSession(params)
            try {
                installer.openSession(id).use { session ->
                    write(session, file)
                    session.commit(statusSender(id))
                }
            } catch (e: IOException) {
                installer.abandonSession(id)
                throw UpdateException(UpdateError.INSTALL, e)
            } catch (e: SecurityException) {
                installer.abandonSession(id)
                throw UpdateException(UpdateError.INSTALL, e)
            }
        }

        private fun write(
            session: PackageInstaller.Session,
            file: File,
        ) {
            session.openWrite(SESSION_ENTRY, 0, file.length()).use { output ->
                file.inputStream().use { it.copyTo(output) }
                session.fsync(output)
            }
        }

        private fun statusSender(id: Int): IntentSender {
            val intent = Intent(context, InstallStatusReceiver::class.java).setAction(ACTION_INSTALL_STATUS)
            // Android adds the status to the intent, which it can only do when the intent is mutable.
            val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            return PendingIntent
                .getBroadcast(context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or mutable)
                .intentSender
        }
    }

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface UpdatesEntryPoint {
    fun updateRepository(): UpdateRepository
}

/** Receives Android's answer for an install session. Not exported: only Android and Deft can reach it. */
internal class InstallStatusReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action != ACTION_INSTALL_STATUS) return
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val result =
            if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                confirm(context, intent)
            } else {
                val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                Log.i(UPDATES_TAG, "Android answered the install with status $status: $message")
                installResult(status)
            }
        if (result != null) {
            EntryPointAccessors
                .fromApplication(context.applicationContext, UpdatesEntryPoint::class.java)
                .updateRepository()
                .onInstallResult(result)
        }
    }

    /** Opens Android's install confirmation. Null means the reader is now deciding. */
    @Suppress("DEPRECATION") // The typed overload needs API 33.
    private fun confirm(
        context: Context,
        intent: Intent,
    ): InstallResult? {
        val confirmation: Intent? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
            } else {
                intent.getParcelableExtra(Intent.EXTRA_INTENT)
            }
        return try {
            context.startActivity(checkNotNull(confirmation).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            null
        } catch (e: ActivityNotFoundException) {
            Log.w(UPDATES_TAG, "Android offered no install confirmation.", e)
            InstallResult.FAILED
        } catch (e: IllegalStateException) {
            Log.w(UPDATES_TAG, "Android sent no install confirmation.", e)
            InstallResult.FAILED
        } catch (e: SecurityException) {
            Log.w(UPDATES_TAG, "Deft may not open the install confirmation.", e)
            InstallResult.FAILED
        }
    }
}

internal fun installResult(status: Int): InstallResult =
    when (status) {
        PackageInstaller.STATUS_SUCCESS -> InstallResult.SUCCESS
        PackageInstaller.STATUS_FAILURE_ABORTED -> InstallResult.CANCELLED
        else -> InstallResult.FAILED
    }
