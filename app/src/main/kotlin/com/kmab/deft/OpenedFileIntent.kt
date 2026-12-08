package com.kmab.deft

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle

/** A book file another app asked Deft to open. Only content URIs qualify: Deft holds no storage permission. */
internal data class OpenedFileRequest(
    val uri: Uri,
    val mimeType: String?,
)

internal object OpenedFileIntent {
    private const val HANDLED = "com.kmab.deft.extra.OPENED_FILE_HANDLED"
    private const val FORWARDED_GRANTS =
        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION

    /** Any other VIEW intent, such as an https link, is left to the normal start. */
    fun request(intent: Intent?): OpenedFileRequest? =
        intent
            ?.takeIf { it.action == Intent.ACTION_VIEW }
            ?.data
            ?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT }
            ?.let { OpenedFileRequest(it, intent.type) }

    /**
     * The request still to handle. A recreated activity or one relaunched from Recents carries the intent it was
     * first started with, and that file was already handled.
     */
    fun pending(
        intent: Intent?,
        savedInstanceState: Bundle?,
    ): OpenedFileRequest? {
        val fromHistory = ((intent?.flags ?: 0) and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0
        val handled = intent?.getBooleanExtra(HANDLED, false) == true
        return if (savedInstanceState != null || fromHistory || handled) null else request(intent)
    }

    fun markHandled(intent: Intent) {
        intent.putExtra(HANDLED, true)
    }

    /**
     * Moves the request into Deft's own task, reusing the library already open there, so closing the book returns
     * to the library rather than to the sending app's task. The read grant moves with it. Anything that is not a
     * file, such as a link to Deft's site, resumes Deft the way its launcher icon does, leaving an open book open.
     */
    fun forward(
        context: Context,
        source: Intent,
    ): Intent {
        val request = request(source) ?: return resume(context)
        val reuseLibrary =
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        return Intent(context, MainActivity::class.java)
            .addFlags(reuseLibrary)
            .setAction(Intent.ACTION_VIEW)
            .setDataAndType(request.uri, request.mimeType)
            .addFlags(source.flags and FORWARDED_GRANTS)
    }

    private fun resume(context: Context): Intent =
        Intent(context, MainActivity::class.java)
            .setAction(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
}
