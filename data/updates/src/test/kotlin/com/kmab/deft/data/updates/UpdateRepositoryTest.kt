package com.kmab.deft.data.updates

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

private const val APK = "a newer deft"
private const val APK_SHA256 = "5c0d2a9b3e7a3c8f6f2c1f0f8f6b9e0d6f4f7f3f0e1d2c3b4a5968778695a4b3"

private const val APK_URL = "https://github.com/kmab5/deft/releases/download/v1.2.0-1/deft-1.2.0.apk"

private val release =
    Release(ReleaseVersion("1.2.0", 1_020_001), "Notes", ReleaseAsset("deft-1.2.0.apk", APK_URL, 12, null))

private class FakeSource(
    var latest: Release? = release,
) : ReleaseSource {
    var failure: UpdateError? = null
    var checks = 0
    var content = APK
    var hang = false
    var duringDownload: () -> Unit = {}
    val targets = mutableListOf<File>()

    override suspend fun latest(abis: List<String>): Release? {
        checks++
        failure?.let { throw UpdateException(it) }
        return latest
    }

    override suspend fun download(
        asset: ReleaseAsset,
        target: File,
        onProgress: (Long) -> Unit,
    ) {
        targets += target
        failure?.let { throw UpdateException(it) }
        target.writeText(content.take(1))
        onProgress(1)
        duringDownload()
        if (hang) awaitCancellation()
        target.writeText(content)
        onProgress(content.length.toLong())
    }
}

private class FakeInstaller : UpdateInstaller {
    var failure: IOException? = null
    val installed = mutableListOf<String>()

    override fun install(file: File) {
        failure?.let { throw it }
        installed += file.readText()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UpdateRepositoryTest {
    @get:Rule val temp = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val source = FakeSource()
    private val inspector = FakeInspector()
    private val installer = FakeInstaller()
    private var checksAtLaunch = true
    private val directory by lazy { File(temp.root, "updates") }

    /** A new repository stands for a new app launch. */
    private fun launch(): UpdateRepository {
        val environment = UpdateEnvironment(directory, listOf("arm64-v8a")) { checksAtLaunch }
        return UpdateRepository(source, inspector, installer, environment, scope)
    }

    private fun ready(): UpdateRepository =
        launch().apply {
            check()
            download()
            assertEquals(UpdateState.Ready(release), state.value)
        }

    @After fun stop() {
        scope.cancel()
    }

    @Test fun theLaunchCheckRunsOnceAndPromptsForANewerRelease() {
        val repository = launch()
        assertEquals(UpdateState.Idle, repository.state.value)
        repository.checkAtLaunch()
        repository.checkAtLaunch()
        assertEquals(1, source.checks)
        assertEquals(UpdateState.Available(release), repository.state.value)
        assertTrue(repository.prompt.value)
        assertEquals("the launch check must never download", emptyList<File>(), source.targets)
    }

    @Test fun theLaunchCheckHonoursTheSetting() {
        checksAtLaunch = false
        val repository = launch()
        repository.checkAtLaunch()
        checksAtLaunch = true
        repository.checkAtLaunch()
        assertEquals(0, source.checks)
        assertEquals(UpdateState.Idle, repository.state.value)
        assertFalse(repository.prompt.value)
    }

    @Test fun theLaunchCheckIsSilentWhenItFailsOrFindsNothingNew() {
        source.failure = UpdateError.OFFLINE
        val offline = launch().apply { checkAtLaunch() }
        assertEquals(UpdateState.Idle, offline.state.value)
        assertFalse(offline.prompt.value)
        source.failure = null
        inspector.installed = installedDeft.copy(versionCode = release.version.code)
        val current = launch().apply { checkAtLaunch() }
        assertEquals(UpdateState.UpToDate, current.state.value)
        assertFalse(current.prompt.value)
    }

    @Test fun theLaunchCheckClearsDownloadsLeftByAnEarlierLaunch() {
        directory.mkdirs()
        val stale = File(directory, "deft-1.apk").apply { writeText("old") }
        checksAtLaunch = false
        launch().checkAtLaunch()
        assertFalse(stale.exists())
    }

    @Test fun aManualCheckAlwaysShowsItsResult() {
        val repository = launch()
        repository.check()
        assertEquals(UpdateState.Available(release), repository.state.value)
        assertFalse("the panel that asked shows the result", repository.prompt.value)
        inspector.installed = installedDeft.copy(versionCode = release.version.code + 1)
        repository.check()
        assertEquals(UpdateState.UpToDate, repository.state.value)
        source.latest = null
        repository.check()
        assertEquals(UpdateState.UpToDate, repository.state.value)
        UpdateError.entries.forEach {
            source.failure = it
            repository.check()
            assertEquals(UpdateState.Failed(it.message, null), repository.state.value)
        }
        assertEquals(3 + UpdateError.entries.size, source.checks)
    }

    @Test fun laterHidesThePromptUntilTheNextLaunch() {
        val repository = launch().apply { checkAtLaunch() }
        repository.later()
        assertFalse(repository.prompt.value)
        assertEquals(UpdateState.Available(release), repository.state.value)
        repository.checkAtLaunch()
        assertFalse(repository.prompt.value)
        assertTrue(launch().apply { checkAtLaunch() }.prompt.value)
    }

    @Test fun aDownloadIsVerifiedBeforeInstallIsOffered() {
        val repository = launch().apply { checkAtLaunch() }
        var midway: UpdateState? = null
        source.duringDownload = { midway = repository.state.value }
        repository.download()
        assertEquals(UpdateState.Downloading(release, 1), midway)
        assertEquals(UpdateState.Ready(release), repository.state.value)
        val apk = source.targets.single()
        assertEquals(directory, apk.parentFile)
        assertEquals(APK, apk.readText())
        assertEquals(listOf(apk), inspector.inspected)
        assertEquals("install waits for the reader", emptyList<String>(), installer.installed)
    }

    @Test fun aDownloadThatFailsAnyCheckIsDeletedAndNeverInstalled() {
        val rejected =
            listOf(
                null,
                newerDeft.copy(packageName = "com.example.other"),
                installedDeft,
                newerDeft.copy(signers = setOf("someone-else")),
            )
        rejected.forEach {
            inspector.archive = it
            val repository = launch().apply { check() }
            repository.download()
            assertEquals(UpdateState.Failed(UpdateError.UNTRUSTED.message, release), repository.state.value)
            repository.install()
            assertEquals(UpdateState.Failed(UpdateError.UNTRUSTED.message, release), repository.state.value)
        }
        inspector.archive = newerDeft
        source.latest = release.copy(asset = release.asset.copy(sha256 = APK_SHA256))
        val digest = launch().apply { check() }
        digest.download()
        assertEquals(UpdateState.Failed(UpdateError.UNTRUSTED.message, source.latest), digest.state.value)
        source.content = "shorter"
        digest.download()
        assertEquals(UpdateState.Failed(UpdateError.UNTRUSTED.message, source.latest), digest.state.value)
        assertEquals(rejected.size + 2, source.targets.size)
        assertEquals(emptyList<File>(), source.targets.filter { it.exists() })
        assertEquals(emptyList<String>(), installer.installed)
    }

    @Test fun aMatchingDigestPassesAndARetryStartsAFreshDownload() {
        val digest = sha256(temp.newFile().apply { writeText(APK) })
        source.latest = release.copy(asset = release.asset.copy(sha256 = digest))
        source.failure = UpdateError.DOWNLOAD
        val repository = launch().apply { check() }
        assertEquals(UpdateState.Failed(UpdateError.DOWNLOAD.message, null), repository.state.value)
        source.failure = null
        repository.check()
        source.failure = UpdateError.DOWNLOAD
        repository.download()
        assertEquals(UpdateState.Failed(UpdateError.DOWNLOAD.message, source.latest), repository.state.value)
        source.failure = null
        repository.download()
        assertEquals(UpdateState.Ready(source.latest!!), repository.state.value)
        assertEquals(listOf(source.targets.last()), directory.listFiles()?.toList())
    }

    @Test fun cancelStopsTheDownloadDeletesThePartialFileAndOffersTheUpdateAgain() {
        val repository = launch().apply { check() }
        source.hang = true
        repository.download()
        assertEquals(UpdateState.Downloading(release, 1), repository.state.value)
        assertTrue(source.targets.single().exists())
        repository.check()
        assertEquals("a running download is not interrupted by a check", 1, source.checks)
        repository.cancel()
        assertEquals(UpdateState.Available(release), repository.state.value)
        assertFalse(source.targets.single().exists())
        source.hang = false
        repository.download()
        assertEquals(UpdateState.Ready(release), repository.state.value)
        repository.cancel()
        assertEquals("nothing is left to cancel", UpdateState.Ready(release), repository.state.value)
    }

    @Test fun installHandsOverTheVerifiedFileAndFollowsAndroidsAnswer() {
        val repository = ready()
        repository.onInstallResult(InstallResult.FAILED)
        assertEquals("no install was asked for yet", UpdateState.Ready(release), repository.state.value)
        repository.install()
        assertEquals(UpdateState.Installing(release), repository.state.value)
        assertEquals(listOf(APK), installer.installed)
        repository.onInstallResult(InstallResult.CANCELLED)
        assertEquals(UpdateState.Ready(release), repository.state.value)
        repository.install()
        repository.onInstallResult(InstallResult.FAILED)
        assertEquals(UpdateState.Failed(UpdateError.INSTALL.message, release), repository.state.value)
        val succeeded = ready().apply { install() }
        succeeded.onInstallResult(InstallResult.SUCCESS)
        assertEquals(UpdateState.UpToDate, succeeded.state.value)
    }

    @Test fun aFileChangedAfterVerificationOrRefusedByAndroidIsNotInstalled() {
        val tampered = ready()
        source.targets.last().writeText("something else entirely")
        tampered.install()
        assertEquals(UpdateState.Failed(UpdateError.UNTRUSTED.message, release), tampered.state.value)
        assertFalse(source.targets.last().exists())
        installer.failure = IOException("no space")
        val refused = ready().apply { install() }
        assertEquals(UpdateState.Failed(UpdateError.INSTALL.message, release), refused.state.value)
        assertEquals(emptyList<String>(), installer.installed)
    }

    @Test fun everyStateHasWordsForThePanelAndThePrompt() {
        val states =
            listOf(
                UpdateState.Checking,
                UpdateState.UpToDate,
                UpdateState.Available(release),
                UpdateState.Downloading(release, 6),
                UpdateState.Verifying(release),
                UpdateState.Ready(release),
                UpdateState.Installing(release),
                UpdateState.Failed("Couldn't.", release),
            )
        states.forEach { assertFalse(it.toString(), updateSummary(it).isNullOrBlank()) }
        assertEquals(null, updateSummary(UpdateState.Idle))
        assertEquals(setOf(null, release), (states + UpdateState.Idle).map { it.release() }.toSet())
        assertEquals(0.5f, downloadFraction(6, 12), 0f)
        assertEquals(0f, downloadFraction(6, 0), 0f)
        assertEquals(1f, downloadFraction(13, 12), 0f)
        assertTrue(megabytes(3 * 1024 * 1024).startsWith("3"))
    }
}
