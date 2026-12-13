package me.rerere.rikkahub.data.craft

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class CraftDownloaderTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun `retries primary then uses mirror without range`() = runBlocking {
        val primaryRequests = AtomicInteger()
        val mirrorRequests = AtomicInteger()
        val ranges = CopyOnWriteArrayList<String?>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/primary") { exchange ->
            primaryRequests.incrementAndGet()
            ranges += exchange.requestHeaders.getFirst("Range")
            exchange.sendResponseHeaders(500, -1)
            exchange.close()
        }
        server.createContext("/mirror") { exchange ->
            mirrorRequests.incrementAndGet()
            ranges += exchange.requestHeaders.getFirst("Range")
            val body = "archive".toByteArray()
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            val asset = CraftAsset("$base/primary", "", 7L, mirrorUrls = listOf("$base/mirror"))
            val target = temporary.newFile()
            var progressCalls = 0
            withTimeout(5_000) {
                OkHttpCraftDownloader(OkHttpClient()).download(asset, target) { _, _ -> progressCalls++ }
            }
            assertEquals("archive", target.readText())
            assertEquals(2, primaryRequests.get())
            assertEquals(1, mirrorRequests.get())
            assertTrue(ranges.all { it == null })
            assertTrue(progressCalls > 0)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `checksum mismatch falls through to the next mirror`() = runBlocking {
        val badRequests = AtomicInteger()
        val goodRequests = AtomicInteger()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/bad") { exchange ->
            badRequests.incrementAndGet()
            val body = "bad".toByteArray()
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.createContext("/good") { exchange ->
            goodRequests.incrementAndGet()
            val body = "good".toByteArray()
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            val asset = CraftAsset(
                "$base/bad",
                sha256("good"),
                4L,
                mirrorUrls = listOf("$base/good"),
            )
            val target = temporary.newFile()
            withTimeout(5_000) {
                OkHttpCraftDownloader(OkHttpClient()).download(asset, target) { _, _ -> }
            }
            assertEquals("good", target.readText())
            assertEquals(1, badRequests.get())
            assertEquals(1, goodRequests.get())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `china mirrors exclude the parked proxy domain`() {
        val urls = OkHttpCraftDownloader.resolveDownloadUrls(
            CraftAsset("https://github.com/storytold/soundcraft/releases/download/v1/x.tar.gz", "", 0L)
        )
        assertTrue(urls.any { it.startsWith("https://gh.nxnow.top/") })
        assertTrue(urls.any { it.startsWith("https://cdn.gh-proxy.com/") })
        assertTrue(urls.any { it.startsWith("https://gh-proxy.com/") })
        assertTrue(urls.any { it.startsWith("https://edgeone.gh-proxy.com/") })
        assertFalse(urls.any { it.contains("gh-proxy.net") })
        assertEquals("https://github.com/storytold/soundcraft/releases/download/v1/x.tar.gz", urls.last())
    }

    private fun sha256(text: String): String =
        java.security.MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray())
            .joinToString("") { "%02x".format(it) }

    @Test
    fun `cancellation cancels call deletes part and does not report progress`() = runBlocking {
        val firstByte = CountDownLatch(1)
        val release = CountDownLatch(1)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/slow") { exchange ->
            exchange.sendResponseHeaders(200, 1024 * 1024)
            val body = exchange.responseBody
            body.write("partial".toByteArray())
            body.flush()
            firstByte.countDown()
            release.await(5, TimeUnit.SECONDS)
            body.close()
        }
        server.start()
        try {
            val asset = CraftAsset(
                "http://127.0.0.1:${server.address.port}/slow",
                "a".repeat(64),
                1024 * 1024L,
            )
            val target = temporary.newFile()
            val progressCalls = AtomicInteger()
            val job = async(Dispatchers.IO) {
                OkHttpCraftDownloader(OkHttpClient()).download(asset, target) { _, _ -> progressCalls.incrementAndGet() }
            }
            assertTrue(firstByte.await(5, TimeUnit.SECONDS))
            job.cancelAndJoin()
            assertEquals(0, progressCalls.get())
            // Windows 上取消时 OkHttp 线程仍短暂持有文件句柄，删除在其退出后才落盘
            withTimeout(3_000) {
                while (target.exists()) kotlinx.coroutines.delay(20)
            }
            assertFalse(target.exists())
        } finally {
            release.countDown()
            server.stop(0)
        }
    }
}
