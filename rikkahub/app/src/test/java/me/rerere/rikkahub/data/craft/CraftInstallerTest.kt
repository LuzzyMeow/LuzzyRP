package me.rerere.rikkahub.data.craft

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import me.rerere.workspace.RootfsInstaller
import me.rerere.workspace.WorkspaceManager
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.GZIPOutputStream

class CraftInstallerTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private val app = CraftApp(
        id = "gridcraft",
        name = "GridCraft",
        adapter = CraftAdapter.Grid,
        scriptMode = CraftScriptMode.JsonlEq,
        cli = "gridcraft",
        archiveEntry = "gridcraft",
        version = "1.2.3",
    )

    @Test
    fun `disk estimate uses extracted bytes and falls back explicitly`() {
        val asset = CraftAsset("https://example.test/a.tar.gz", "a".repeat(64), 200L)
        val measured = estimateInstallBytes(app.copy(extractedBytes = 300L), asset)
        assertEquals(500L + 64L * 1024 * 1024, measured.requiredBytes)
        assertFalse(measured.usedFallback)
        val fallback = estimateInstallBytes(app.copy(extractedBytes = 0L), asset)
        assertEquals(500L + 64L * 1024 * 1024, fallback.requiredBytes)
        assertTrue(fallback.usedFallback)
    }

    @Test
    fun `smoke failure restores old target and leaves state unchanged`() = runTest {
        val store = store(app.version)
        val oldTarget = store.appDir(app.id, app.version)
        File(oldTarget, app.cli).apply { parentFile.mkdirs(); writeText("old cli") }
        val oldState = store.update { state ->
            state.copy(installed = state.installed + (app.id to InstalledCraft(app.version, "arm64-v8a", 1L, 7L)))
        }
        val smokeFailure = CraftInstallException("smoke failed")
        val installer = installer(store) { _, cli, _ ->
            assertEquals("new cli", cli.readText())
            assertTrue(store.appDir(app.id, "${app.version}.bak").isDirectory)
            throw smokeFailure
        }

        try {
            installer.install(app.id, null)
            fail("install should fail")
        } catch (error: CraftInstallException) {
            assertTrue(error === smokeFailure)
        }

        assertEquals("old cli", File(oldTarget, app.cli).readText())
        assertEquals(oldState, store.state.value)
        assertFalse(File(oldTarget.parentFile, "${app.version}.bak").exists())
        assertFalse(File(oldTarget.parentFile, "${app.version}.staging").exists())
        assertTrue(File(store.downloadDir(), "${app.id}-${app.version}.tar.gz").isFile)
    }

    @Test
    fun `cancellation during smoke restores old target and state`() = runTest {
        val store = store(app.version)
        val oldTarget = store.appDir(app.id, app.version)
        File(oldTarget, app.cli).apply { parentFile.mkdirs(); writeText("old cli") }
        val oldState = store.state.value
        val installer = installer(store) { _, _, _ -> throw CancellationException("cancelled") }

        try {
            installer.install(app.id, "workspace-1")
            fail("install should be cancelled")
        } catch (_: CancellationException) {
        }

        assertEquals("old cli", File(oldTarget, app.cli).readText())
        assertEquals(oldState, store.state.value)
        assertFalse(File(oldTarget.parentFile, "${app.version}.bak").exists())
    }

    @Test
    fun `successful install removes backup and only semantic old versions`() = runTest {
        val store = store()
        val appRoot = File(store.rootDir(), app.id)
        val oldTarget = store.appDir(app.id, app.version)
        File(oldTarget, app.cli).apply { parentFile.mkdirs(); writeText("old cli") }
        val oldVersion = store.appDir(app.id, "0.9.0").apply { mkdirs() }
        val prerelease = store.appDir(app.id, "1.0.0-beta.1").apply { mkdirs() }
        val staging = File(appRoot, "9.9.9.staging").apply { mkdirs() }
        val backup = File(appRoot, "9.9.9.bak").apply { mkdirs() }
        val unknown = File(appRoot, "unknown").apply { mkdirs() }
        val oldCache = File(store.cacheDir(), "${app.id}-0.9.0.json").apply { writeText("cache") }
        var invalidated: String? = null
        var smokeRan = false
        val installer = installer(
            store = store,
            smoke = { _, cli, _ ->
                smokeRan = true
                assertEquals("new cli", cli.readText())
                assertTrue(File(appRoot, "${app.version}.bak").isDirectory)
                CraftProbeResult(versionOk = true, commandCount = 1, skipped = false)
            },
            invalidateCache = { invalidated = it },
        )

        installer.install(app.id, "workspace-1")

        assertTrue(smokeRan)
        assertEquals("new cli", File(oldTarget, app.cli).readText())
        assertEquals(app.version, store.state.value.installed.getValue(app.id).version)
        assertFalse(store.state.value.installed.getValue(app.id).smokeSkipped)
        assertEquals(1, store.state.value.installed.getValue(app.id).commandCount)
        assertEquals(CraftProbeStatus.PASSED, store.state.value.installed.getValue(app.id).probe)
        assertFalse(oldCache.exists())
        assertEquals(app.id, invalidated)
        assertFalse(oldVersion.exists())
        assertFalse(prerelease.exists())
        assertFalse(File(appRoot, "${app.version}.bak").exists())
        assertTrue(staging.isDirectory)
        assertTrue(backup.isDirectory)
        assertTrue(unknown.isDirectory)
        assertFalse(File(store.downloadDir(), "${app.id}-${app.version}.tar.gz").exists())
    }

    @Test
    fun `install without READY workspace skips smoke and persists flag`() = runTest {
        val store = store()
        var smokeCalls = 0
        var preferredWorkspace: String? = "unexpected"
        val installer = installer(store) { _, _, workspaceId ->
            smokeCalls++
            preferredWorkspace = workspaceId
            CraftProbeResult(versionOk = false, commandCount = 0, skipped = true)
        }

        installer.install(app.id, null)

        assertEquals(1, smokeCalls)
        assertEquals(null, preferredWorkspace)
        assertTrue(store.state.value.installed.getValue(app.id).smokeSkipped)
        assertEquals(CraftProbeStatus.PENDING, store.state.value.installed.getValue(app.id).probe)
        assertTrue(File(store.appDir(app.id, app.version), app.cli).isFile)
    }

    @Test
    fun `partial download restarts without HTTP Range`() = runTest {
        val store = store()
        val archive = archiveBytes()
        val existing = archive.copyOfRange(0, archive.size - 32)
        val part = File(store.downloadDir(), "${app.id}-${app.version}.tar.gz.part")
        part.writeBytes(existing)
        var requestedRange: String? = null
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            requestedRange = chain.request().header("Range")
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(archive.toResponseBody("application/gzip".toMediaType()))
                .build()
        }.build()

        installer(store = store, smoke = { _, _, _ -> CraftProbeResult(true, 1, false) }, client = client).install(app.id, null)

        assertEquals(null, requestedRange)
        assertFalse(part.exists())
        assertTrue(store.state.value.isInstalled(app.id))
    }

    @Test
    fun `cancelled download removes part and leaves no installed state`() = runTest {
        val store = store()
        val started = CompletableDeferred<Unit>()
        val downloader = object : CraftDownloader {
            override suspend fun download(asset: CraftAsset, target: File, onProgress: (Long, Long?) -> Unit) {
                target.writeBytes(byteArrayOf(1, 2, 3))
                started.complete(Unit)
                awaitCancellation()
            }
        }
        val installer = installer(store, smoke = { _, _, _ -> CraftProbeResult(true, 1, false) }, downloader = downloader)
        val job = async { installer.install(app.id, null) }
        started.await()
        job.cancelAndJoin()

        assertFalse(File(store.downloadDir(), "${app.id}-${app.version}.tar.gz.part").exists())
        assertFalse(store.state.value.isInstalled(app.id))
        assertEquals(null, installer.progress.value)
    }

    @Test
    fun `different app installs share one task slot`() = runTest {
        val asset = CraftAsset("https://example.test/a.tar.gz", "a".repeat(64), 1L)
        val first = app.copy(assets = mapOf("arm64-v8a" to asset))
        val second = first.copy(
            id = CraftApps.WORDCRAFT,
            name = "WordCraft",
            adapter = CraftAdapter.Word,
            scriptMode = CraftScriptMode.JsonObject,
            cli = "wordcraft",
            archiveEntry = "wordcraft",
        )
        val store = CraftStore(temporary.newFolder(), CraftManifest(apps = listOf(first, second)), "arm64-v8a")
        val active = AtomicInteger()
        val maxActive = AtomicInteger()
        val downloader = object : CraftDownloader {
            override suspend fun download(asset: CraftAsset, target: File, onProgress: (Long, Long?) -> Unit) {
                val current = active.incrementAndGet()
                maxActive.accumulateAndGet(current) { value, update -> maxOf(value, update) }
                delay(20)
                active.decrementAndGet()
                throw CraftInstallException("stop after concurrency check")
            }
        }
        val installer = installer(store, downloader = downloader) { _, _, _ -> CraftProbeResult(true, 1, false) }

        val results = listOf(
            async { runCatching { installer.install(first.id, null) } },
            async { runCatching { installer.install(second.id, null) } },
        ).awaitAll()

        assertEquals(1, maxActive.get())
        assertTrue(results.all { it.exceptionOrNull() is CraftInstallException })
        assertEquals(null, installer.progress.value)
    }

    @Test
    fun `uninstall removes app downloads parts and cache`() = runTest {
        val store = store()
        val appRoot = File(store.rootDir(), app.id).apply { mkdirs() }
        File(appRoot, app.version).apply { mkdirs() }
        val part = File(store.downloadDir(), "${app.id}-${app.version}.tar.gz.part").apply { writeText("partial") }
        val cache = File(store.cacheDir(), "${app.id}-commands.json").apply { writeText("cache") }
        val unrelated = File(store.downloadDir(), "othercraft-1.0.0.tar.gz.part").apply { writeText("keep") }
        store.update { it.copy(installed = it.installed + (app.id to InstalledCraft(app.version, "arm64-v8a", 1L, 1L))) }
        val installer = installer(store) { _, _, _ -> CraftProbeResult(true, 1, false) }

        installer.uninstall(app.id)

        assertFalse(appRoot.exists())
        assertFalse(part.exists())
        assertFalse(cache.exists())
        assertTrue(unrelated.isFile)
        assertFalse(store.state.value.isInstalled(app.id))
    }

    @Test
    fun `install extracts cli from nested release directory`() = runTest {
        val nestedApp = app.copy(archiveEntry = "bin/gridcraft-cli")
        val archive = archiveBytes("gridcraft-1.2.3-linux-aarch64/", "bin/gridcraft-cli")
        val store = store(
            archivePrefix = "gridcraft-1.2.3-linux-aarch64/",
            cliPath = "bin/gridcraft-cli",
            target = nestedApp,
        )
        val installer = installer(
            store = store,
            client = downloadClient(archive),
            smoke = { _, cli, _ ->
                assertTrue(cli.isFile)
                CraftProbeResult(true, 1, false)
            },
        )

        installer.install(nestedApp.id, null)

        assertTrue(store.state.value.isInstalled(nestedApp.id))
        assertTrue(File(store.appDir(nestedApp.id, nestedApp.version), "bin/gridcraft-cli").isFile)
    }

    @Test
    fun `install all keeps going after one failure`() = runTest {
        val nestedApp = app.copy(archiveEntry = "bin/gridcraft-cli")
        val archive = archiveBytes("gridcraft-1.2.3-linux-aarch64/", "bin/gridcraft-cli")
        val store = store(
            archivePrefix = "gridcraft-1.2.3-linux-aarch64/",
            cliPath = "bin/gridcraft-cli",
            target = nestedApp,
        )
        val installer = installer(
            store = store,
            client = downloadClient(archive),
            smoke = { _, _, _ -> CraftProbeResult(true, 1, false) },
        )

        val result = installer.installAll(listOf("missing-app", nestedApp.id), null)

        assertEquals(1, result.installed)
        assertEquals(1, result.failed)
        assertTrue(store.state.value.isInstalled(nestedApp.id))
    }

    private suspend fun store(
        installedVersion: String? = null,
        archivePrefix: String = "gridcraft/",
        cliPath: String = app.cli,
        target: CraftApp = app,
    ): CraftStore {
        val root = temporary.newFolder()
        val archive = archiveBytes(archivePrefix, cliPath)
        val manifest = CraftManifest(apps = listOf(target.copy(assets = mapOf(
            "arm64-v8a" to CraftAsset("https://example.test/craft.tar.gz", sha256(archive), archive.size.toLong())
        ))))
        val store = CraftStore(root, manifest, "arm64-v8a")
        if (installedVersion != null) {
            store.update { state ->
                state.copy(installed = state.installed + (app.id to InstalledCraft(installedVersion, "arm64-v8a", 1L, 7L)))
            }
        }
        return store
    }

    private fun installer(
        store: CraftStore,
        client: OkHttpClient = downloadClient(),
        downloader: CraftDownloader = OkHttpCraftDownloader(client),
        invalidateCache: (String) -> Unit = {},
        smoke: suspend (CraftApp, File, String?) -> CraftProbeResult,
    ): CraftInstaller {
        val rootfsInstaller = RootfsInstaller(WorkspaceManager(temporary.newFolder()))
        val smokeRunner: suspend (CraftApp, File, String?) -> CraftProbeResult = smoke
        return CraftInstaller(
            store = store,
            httpClient = client,
            rootfsInstaller = rootfsInstaller,
            smokeRunner = smokeRunner,
            downloader = downloader,
            invalidateCache = invalidateCache,
        )
    }

    private fun downloadClient(archive: ByteArray = archiveBytes()): OkHttpClient {
        return OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(archive.toResponseBody("application/gzip".toMediaType()))
                .build()
        }.build()
    }

    private fun archiveBytes(prefix: String = "gridcraft/", cliPath: String = app.cli): ByteArray {
        val bytes = "new cli".toByteArray()
        val entry = tarHeader("$prefix$cliPath", bytes.size) + bytes + ByteArray(512 - bytes.size % 512)
        return ByteArrayOutputStream().also { output ->
            GZIPOutputStream(output).use { it.write(entry + ByteArray(1024)) }
        }.toByteArray()
    }

    private fun tarHeader(name: String, size: Int): ByteArray = ByteArray(512).also { header ->
        name.toByteArray().copyInto(header)
        header[100] = '0'.code.toByte()
        header[108] = '0'.code.toByte()
        header[116] = '0'.code.toByte()
        header[124] = '0'.code.toByte()
        header[156] = '0'.code.toByte()
        size.toString().padStart(11, '0').toByteArray().copyInto(header, 124)
        header[136] = '0'.code.toByte()
        header[148] = ' '.code.toByte()
        "ustar".toByteArray().copyInto(header, 257)
        header[263] = '0'.code.toByte()
        val checksum = header.sumOf { it.toInt() and 0xff }.toString(8).padStart(6, '0') + "\u0000 "
        checksum.toByteArray().copyInto(header, 148)
    }

    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(bytes).joinToString("") { "%02x".format(it) }
}
