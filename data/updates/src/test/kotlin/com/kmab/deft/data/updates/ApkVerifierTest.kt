package com.kmab.deft.data.updates

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

internal val installedDeft = ApkIdentity(DEFT_PACKAGE, 1_010_001, setOf("release-key"))
internal val newerDeft = installedDeft.copy(versionCode = 1_020_001)

internal class FakeInspector(
    var archive: ApkIdentity? = newerDeft,
    var installed: ApkIdentity = installedDeft,
) : ApkInspector {
    val inspected = mutableListOf<File>()

    override fun installed() = installed

    override fun archive(file: File): ApkIdentity? {
        inspected += file
        return archive
    }
}

class ApkVerifierTest {
    @get:Rule val temp = TemporaryFolder()

    private val abc = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"

    private fun apk(): File = temp.newFile("deft.apk").apply { writeText("abc") }

    @Test fun hashesTheWholeFile() {
        assertEquals(abc, sha256(apk()))
    }

    @Test fun aNewerDeftWithTheSameSignerAndDigestPasses() {
        val file = apk()
        assertNull(checkDownload(file, ReleaseAsset("deft.apk", "", 3, abc), FakeInspector()))
        assertNull(checkDownload(file, ReleaseAsset("deft.apk", "", 3, null), FakeInspector()))
    }

    @Test fun aWrongSizeOrDigestIsRejectedBeforeAndroidReadsTheFile() {
        val inspector = FakeInspector()
        val file = apk()
        val asset = ReleaseAsset("deft.apk", "", 3, abc)
        assertEquals(ApkRejection.SIZE, checkDownload(file, asset.copy(size = 4), inspector))
        assertEquals(ApkRejection.DIGEST, checkDownload(file, asset.copy(sha256 = abc.reversed()), inspector))
        assertEquals(ApkRejection.SIZE, checkDownload(File(temp.root, "gone.apk"), asset, inspector))
        assertEquals(emptyList<File>(), inspector.inspected)
    }

    @Test fun anotherPackageAnOlderVersionOrAnotherSignerIsRejected() {
        assertEquals(ApkRejection.UNREADABLE, checkIdentity(installedDeft, null))
        val impostor = newerDeft.copy(packageName = "com.kmab.deft.evil")
        assertEquals(ApkRejection.PACKAGE, checkIdentity(installedDeft, impostor))
        val benchmark = installedDeft.copy(packageName = "com.kmab.deft.benchmark")
        assertEquals(ApkRejection.PACKAGE, checkIdentity(benchmark, benchmark.copy(versionCode = 1_020_001)))
        assertEquals(ApkRejection.PACKAGE, checkIdentity(benchmark, newerDeft))
        assertEquals(ApkRejection.VERSION, checkIdentity(installedDeft, installedDeft))
        assertEquals(ApkRejection.VERSION, checkIdentity(installedDeft, installedDeft.copy(versionCode = 1_000_009)))
        listOf(setOf("other-key"), setOf("release-key", "extra"), emptySet()).forEach {
            assertEquals(ApkRejection.SIGNATURE, checkIdentity(installedDeft, newerDeft.copy(signers = it)))
        }
        val unsigned = installedDeft.copy(signers = emptySet())
        assertEquals(ApkRejection.SIGNATURE, checkIdentity(unsigned, newerDeft.copy(signers = emptySet())))
        assertNull(checkIdentity(installedDeft, newerDeft))
    }
}
