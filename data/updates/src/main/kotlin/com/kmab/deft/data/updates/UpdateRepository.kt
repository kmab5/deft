package com.kmab.deft.data.updates

import android.content.Context
import android.os.Build
import android.util.Log
import com.kmab.deft.core.datastore.UpdateSettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

internal sealed interface UpdateState {
    data object Idle : UpdateState

    data object Checking : UpdateState

    data object UpToDate : UpdateState

    data class Available(
        val release: Release,
    ) : UpdateState

    data class Downloading(
        val release: Release,
        val received: Long,
    ) : UpdateState

    data class Verifying(
        val release: Release,
    ) : UpdateState

    data class Ready(
        val release: Release,
    ) : UpdateState

    data class Installing(
        val release: Release,
    ) : UpdateState

    /** [release] is the update a retry downloads again. Without one, a retry checks again. */
    data class Failed(
        val message: String,
        val release: Release?,
    ) : UpdateState
}

/** The release a state is about, if any. */
internal fun UpdateState.release(): Release? =
    when (this) {
        is UpdateState.Available -> release
        is UpdateState.Downloading -> release
        is UpdateState.Verifying -> release
        is UpdateState.Ready -> release
        is UpdateState.Installing -> release
        is UpdateState.Failed -> release
        UpdateState.Idle, UpdateState.Checking, UpdateState.UpToDate -> null
    }

internal class UpdateEnvironment(
    val directory: File,
    val abis: List<String>,
    val checksAtLaunch: suspend () -> Boolean,
)

/** One update flow for the whole app, so the About panel and the launch prompt always agree. */
@Singleton
@Suppress("TooManyFunctions") // One state machine: every transition has to share the same lock.
internal class UpdateRepository(
    private val source: ReleaseSource,
    private val inspector: ApkInspector,
    private val installer: UpdateInstaller,
    private val environment: UpdateEnvironment,
    private val scope: CoroutineScope,
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        source: GitHubReleases,
        inspector: PackageApkInspector,
        installer: SessionInstaller,
        settings: UpdateSettingsRepository,
    ) : this(
        source,
        inspector,
        installer,
        UpdateEnvironment(File(context.cacheDir, "updates"), Build.SUPPORTED_ABIS.toList()) {
            !isRobolectric() && settings.checkUpdatesAtLaunch.first()
        },
        CoroutineScope(SupervisorJob() + Dispatchers.IO),
    )

    private val lock = Any()
    private val current = MutableStateFlow<UpdateState>(UpdateState.Idle)
    private val prompting = MutableStateFlow(false)
    private val launchChecked = AtomicBoolean(false)
    private var job: Job? = null

    @Volatile private var downloaded: File? = null

    val state: StateFlow<UpdateState> = current.asStateFlow()

    /** True while the launch prompt may show the update the automatic check found. */
    val prompt: StateFlow<Boolean> = prompting.asStateFlow()

    /** Looks for an update once per app launch when the reader left the setting on. Failures stay silent. */
    fun checkAtLaunch() {
        if (!launchChecked.compareAndSet(false, true)) return
        scope.launch {
            synchronized(lock) { if (job == null) clear(environment.directory) }
            if (environment.checksAtLaunch()) begin(UpdateState.Checking) { lookUp(manual = false) }
        }
    }

    /** The reader asked, so the result is always shown, in the panel that asked. */
    fun check() {
        if (begin(UpdateState.Checking) { lookUp(manual = true) }) prompting.value = false
    }

    fun download() {
        val known = current.value
        val release = (known as? UpdateState.Available)?.release ?: (known as? UpdateState.Failed)?.release
        if (release != null) begin(UpdateState.Downloading(release, 0)) { fetch(release) }
    }

    /** Stops a download or its verification and offers the update again. */
    fun cancel() {
        synchronized(lock) {
            val known = current.value
            if (known is UpdateState.Downloading || known is UpdateState.Verifying) {
                job?.cancel()
                current.value = known.release()?.let(UpdateState::Available) ?: UpdateState.Idle
            }
        }
    }

    fun install() {
        val release = (current.value as? UpdateState.Ready)?.release
        val apk = downloaded
        if (release != null && apk != null) begin(UpdateState.Installing(release)) { handOver(release, apk) }
    }

    /** Hides the launch prompt until the next launch. */
    fun later() {
        prompting.value = false
    }

    fun onInstallResult(result: InstallResult) {
        synchronized(lock) {
            val release = (current.value as? UpdateState.Installing)?.release
            if (release != null) {
                current.value =
                    when (result) {
                        InstallResult.SUCCESS -> UpdateState.UpToDate
                        InstallResult.CANCELLED -> UpdateState.Ready(release)
                        InstallResult.FAILED -> UpdateState.Failed(UpdateError.INSTALL.message, release)
                    }
            }
        }
    }

    /** Starts [work] unless another step is still running. */
    private fun begin(
        first: UpdateState,
        work: suspend CoroutineScope.() -> Unit,
    ): Boolean =
        synchronized(lock) {
            val free = job?.isActive != true
            if (free) {
                current.value = first
                job = scope.launch(block = work)
            }
            free
        }

    /** A cancelled step must not overwrite the state its cancellation chose. */
    private fun CoroutineScope.publish(next: UpdateState) {
        synchronized(lock) { if (isActive) current.value = next }
    }

    private suspend fun CoroutineScope.lookUp(manual: Boolean) {
        val next =
            try {
                val installed = inspector.installed().versionCode
                val release = source.latest(environment.abis)?.takeIf { it.version.code > installed }
                if (release == null) UpdateState.UpToDate else UpdateState.Available(release)
            } catch (e: UpdateException) {
                Log.w(UPDATES_TAG, "Couldn't check for updates.", e)
                if (manual) UpdateState.Failed(e.error.message, null) else UpdateState.Idle
            }
        synchronized(lock) {
            if (isActive) {
                current.value = next
                if (!manual && next is UpdateState.Available) prompting.value = true
            }
        }
    }

    private suspend fun CoroutineScope.fetch(release: Release) {
        val target = File(environment.directory, "deft-${System.nanoTime()}.apk")
        var next: UpdateState = UpdateState.Failed(UpdateError.DOWNLOAD.message, release)
        try {
            clear(environment.directory)
            if (!environment.directory.isDirectory) throw UpdateException(UpdateError.DOWNLOAD)
            source.download(release.asset, target) { publish(UpdateState.Downloading(release, it)) }
            publish(UpdateState.Verifying(release))
            val rejection = checkDownload(target, release.asset, inspector)
            if (rejection != null) Log.w(UPDATES_TAG, "Rejected the downloaded update: $rejection")
            next =
                if (rejection == null) {
                    UpdateState.Ready(release)
                } else {
                    UpdateState.Failed(UpdateError.UNTRUSTED.message, release)
                }
        } catch (e: UpdateException) {
            Log.w(UPDATES_TAG, "Couldn't download the update.", e)
            next = UpdateState.Failed(e.error.message, release)
        } finally {
            if (next is UpdateState.Ready && isActive) downloaded = target else target.delete()
            publish(next)
        }
    }

    /** Verifies once more, so only the file that passed is ever given to Android. */
    private fun CoroutineScope.handOver(
        release: Release,
        apk: File,
    ) {
        try {
            if (checkDownload(apk, release.asset, inspector) != null) throw UpdateException(UpdateError.UNTRUSTED)
            installer.install(apk)
        } catch (e: IOException) {
            Log.w(UPDATES_TAG, "Couldn't start the install.", e)
            apk.delete()
            publish(UpdateState.Failed(((e as? UpdateException)?.error ?: UpdateError.INSTALL).message, release))
        }
    }
}

/** The app's own tests launch the real app under Robolectric. Those launches must never contact GitHub. */
private fun isRobolectric(): Boolean = Build.FINGERPRINT == "robolectric"

/** Empties the private download folder, creating it when needed. Old downloads never linger. */
private fun clear(directory: File) {
    directory.listFiles()?.forEach { it.deleteRecursively() }
    directory.mkdirs()
}
