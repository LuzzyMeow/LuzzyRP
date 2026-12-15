package me.rerere.rikkahub.data.localmodels

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.buffer
import okio.source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class LocalModelDownloadManagerResumeTest {
    @get:Rule val temp = TemporaryFolder()

    private fun entry(id: String, bytes: ByteArray) = LocalModelEntry(
        id = id, displayName = id, description = "", repository = "Acme/$id", revision = "main",
        fileName = "$id.gguf", sha256 = sha(bytes), byteSize = bytes.size.toLong(), license = "apache-2.0",
        languages = emptyList(), tags = emptyList(), modelScopeRepository = null, huggingFaceRevision = "main",
    )

    private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun response(request: Request, code: Int, bytes: ByteArray): Response = Response.Builder()
        .request(request).protocol(Protocol.HTTP_1_1).code(code).message("fixture")
        .body(bytes.toResponseBody("application/octet-stream".toMediaType())).build()

    @Test
    fun pausePreservesPartAndResumeAppendsRange206() = runBlocking {
        val payload = ByteArray(256 * 1024) { (it % 251).toByte() }
        val target = entry("pause-resume", payload)
        val requests = mutableListOf<Request>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            requests += request
            assertEquals("bytes=16-", request.header("Range"))
            response(request, 206, payload.copyOfRange(16, payload.size))
        }.build()
        val manager = LocalModelDownloadManager(temp.root, client, minFreeSpaceBytes = 0L)
        val part = File(manager.dirOf(target).apply { mkdirs() }, "pause-resume.gguf.part")
        part.writeBytes(payload.copyOfRange(0, 16))
        assertTrue(manager.pause(target))
        assertEquals(16L, part.length())
        assertEquals(LocalModelDownloadManager.Phase.PAUSED, manager.states.value.getValue(target.id).phase)
        val result = manager.download(target)
        assertTrue(result.toString(), result.isSuccess)
        assertEquals(1, requests.size)
        assertEquals("bytes=16-", requests[0].header("Range"))
        assertEquals(payload.toList(), manager.fileOf(target).readBytes().toList())
        assertEquals(sha(payload), sha(manager.fileOf(target).readBytes()))
        assertEquals(LocalModelDownloadManager.Phase.INSTALLED, manager.states.value.getValue(target.id).phase)
    }

    @Test
    fun pausingActiveCallKeepsWrittenBytesForRangeResume() = runBlocking {
        val payload = ByteArray(64 * 1024) { (it % 251).toByte() }
        val target = entry("active-pause", payload)
        val partWritten = CountDownLatch(1)
        val continueRead = CountDownLatch(1)
        val requests = mutableListOf<Request>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            requests += request
            if (requests.size == 1) {
                val stream = object : InputStream() {
                    var offset = 0
                    override fun read(): Int {
                        if (offset >= 16) {
                            partWritten.countDown()
                            continueRead.await(5, TimeUnit.SECONDS)
                            throw java.io.IOException("request paused")
                        }
                        return payload[offset++].toInt() and 0xff
                    }
                    override fun read(buffer: ByteArray, start: Int, length: Int): Int {
                        if (offset >= 16) {
                            partWritten.countDown()
                            continueRead.await(5, TimeUnit.SECONDS)
                            throw java.io.IOException("request paused")
                        }
                        val count = minOf(length, 16 - offset)
                        for (index in 0 until count) buffer[start + index] = payload[offset++]
                        return count
                    }
                }
                val body = object : ResponseBody() {
                    override fun contentType() = "application/octet-stream".toMediaType()
                    override fun contentLength() = payload.size.toLong()
                    override fun source() = stream.source().buffer()
                }
                Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK").body(body).build()
            } else {
                assertEquals("bytes=16-", request.header("Range"))
                response(request, 206, payload.copyOfRange(16, payload.size))
            }
        }.build()
        val manager = LocalModelDownloadManager(temp.root, client, minFreeSpaceBytes = 0L)
        val firstDownload = async { manager.download(target) }
        assertTrue(withTimeout(5_000) { withContext(Dispatchers.IO) { partWritten.await(5, TimeUnit.SECONDS) } })
        assertTrue(manager.pause(target))
        continueRead.countDown()
        assertTrue(firstDownload.await().isSuccess)

        val part = File(manager.dirOf(target), "${target.fileName}.part")
        assertEquals(16L, part.length())
        assertEquals(LocalModelDownloadManager.Phase.PAUSED, manager.states.value.getValue(target.id).phase)
        assertTrue(manager.download(target).isSuccess)
        assertEquals(2, requests.size)
        assertEquals("bytes=16-", requests[1].header("Range"))
        assertEquals(payload.toList(), manager.fileOf(target).readBytes().toList())
    }

    @Test
    fun rangeIgnoredWith200RestartsFromBeginning() = runBlocking {
        val payload = "complete payload".toByteArray()
        val target = entry("range-ignored", payload)
        val requests = mutableListOf<Request>()
        val client = OkHttpClient.Builder().addInterceptor { chain -> requests += chain.request(); response(chain.request(), 200, payload) }.build()
        val manager = LocalModelDownloadManager(temp.root, client, minFreeSpaceBytes = 0L)
        val part = File(manager.dirOf(target).apply { mkdirs() }, "${target.fileName}.part")
        part.writeBytes("old".toByteArray())
        val result = manager.download(target)
        assertTrue(result.toString(), result.isSuccess)
        assertEquals("bytes=3-", requests.single().header("Range"))
        assertEquals(payload.toList(), manager.fileOf(target).readBytes().toList())
    }

    @Test
    fun range416RetriesFromZeroAfterDiscardingInvalidPartial() = runBlocking {
        val payload = "fresh payload".toByteArray()
        val target = entry("range-416", payload)
        val requests = mutableListOf<Request>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            requests += chain.request()
            if (requests.size == 1) response(chain.request(), 416, byteArrayOf()) else response(chain.request(), 200, payload)
        }.build()
        val manager = LocalModelDownloadManager(temp.root, client, minFreeSpaceBytes = 0L)
        val part = File(manager.dirOf(target).apply { mkdirs() }, "${target.fileName}.part")
        part.writeBytes("partial".toByteArray())
        val result = manager.download(target)
        assertTrue(result.toString(), result.isSuccess)
        assertEquals("bytes=7-", requests[0].header("Range"))
        assertEquals(null, requests[1].header("Range"))
        assertEquals(payload.toList(), manager.fileOf(target).readBytes().toList())
    }

    @Test
    fun deleteAfterPauseRemovesPartialAndState() = runBlocking {
        val target = entry("delete-paused", "partial".toByteArray())
        val manager = LocalModelDownloadManager(temp.root, OkHttpClient(), minFreeSpaceBytes = 0L)
        val part = File(manager.dirOf(target).apply { mkdirs() }, "${target.fileName}.part")
        part.writeBytes(byteArrayOf(1, 2))
        assertTrue(manager.pause(target))
        assertEquals(LocalModelDownloadManager.Phase.PAUSED, manager.states.value.getValue(target.id).phase)
        manager.delete(target)
        assertFalse(part.exists())
        assertFalse(manager.states.value.containsKey(target.id))
    }
}
