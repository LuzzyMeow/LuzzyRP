package me.rerere.ai.provider

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import me.rerere.ai.core.TokenUsage
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import me.rerere.common.http.await
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.max
import kotlin.uuid.Uuid

@Serializable
data class ProviderKeyUsage(
    val spentUsd: Double = 0.0,
    val requests: Long = 0,
    val promptTokens: Long = 0,
    val completionTokens: Long = 0,
)

/**
 * 多密钥轮换的并发与消费运行时。
 *
 * - 请求按密钥列表顺序轮换，选中的密钥会独占一个并发槽直到流结束；
 * - 消费金额按站点 `/api/status` 与 `/api/pricing` 的公开倍率估算，仅用于本机停用密钥；
 * - 运行数据独立持久化，不写入设置，也不与 LuzzyRP 同步。
 */
class ProviderKeyRuntime(
    context: Context,
    private val client: OkHttpClient,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val file = File(context.filesDir, "provider-key-runtime.json")
    private val mutex = Mutex()
    private val cursors = ConcurrentHashMap<String, AtomicInteger>()
    private val slots = ConcurrentHashMap<String, KeySlot>()
    private val pricingCache = ConcurrentHashMap<String, CachedPricing>()
    private val _usage = MutableStateFlow(loadUsage())

    val usage: StateFlow<Map<String, ProviderKeyUsage>> = _usage.asStateFlow()

    fun usageOf(providerId: Uuid, keyId: Uuid): ProviderKeyUsage =
        _usage.value[runtimeKey(providerId, keyId)] ?: ProviderKeyUsage()

    suspend fun acquire(providerId: Uuid, entries: List<ProviderKeyEntry>): Lease {
        val usable = entries.filter { it.enabled && it.key.isNotBlank() }
        require(usable.isNotEmpty()) { "No enabled API keys" }
        val cursor = cursors.getOrPut(providerId.toString()) { AtomicInteger(0) }
        // 并发请求同时进入时也各自拿到不同的起点，避免都挤在同一个密钥上。
        val start = cursor.getAndUpdate { current ->
            if (current >= usable.lastIndex) 0 else current + 1
        }.coerceIn(0, usable.lastIndex)
        val deadline = System.currentTimeMillis() + ACQUIRE_TIMEOUT_MS
        while (true) {
            var budgetBlocked = true
            for (offset in usable.indices) {
                val index = (start + offset) % usable.size
                val entry = usable[index]
                if (isOverBudget(providerId, entry)) continue
                budgetBlocked = false
                val semaphore = semaphoreFor(providerId, entry)
                if (semaphore == null || semaphore.tryAcquire()) {
                    cursor.set((index + 1) % usable.size)
                    return Lease(providerId, entry, semaphore)
                }
            }
            if (budgetBlocked) {
                error("All API keys reached the configured spend limit")
            }
            if (System.currentTimeMillis() >= deadline) {
                error("All API keys are busy; try again later")
            }
            delay(ACQUIRE_POLL_MS)
        }
    }

    suspend fun record(
        providerId: Uuid,
        entry: ProviderKeyEntry,
        baseUrl: String,
        modelId: String,
        usage: TokenUsage,
    ) {
        if (usage.promptTokens <= 0 && usage.completionTokens <= 0) return
        val cost = if (entry.spendLimit > 0.0) {
            runCatching { estimateCost(baseUrl, entry.key, modelId, usage) }.getOrDefault(0.0)
        } else {
            0.0
        }
        mutex.withLock {
            val key = runtimeKey(providerId, entry.id)
            val current = _usage.value[key] ?: ProviderKeyUsage()
            val next = current.copy(
                spentUsd = current.spentUsd + cost,
                requests = current.requests + 1,
                promptTokens = current.promptTokens + usage.promptTokens,
                completionTokens = current.completionTokens + usage.completionTokens,
            )
            val updated = _usage.value + (key to next)
            _usage.value = updated
            withContext(Dispatchers.IO) { persist(updated) }
        }
    }

    suspend fun reset(providerId: Uuid, keyId: Uuid? = null) = mutex.withLock {
        val prefix = "${providerId}/"
        val updated = _usage.value.filterNot { (key, _) ->
            if (keyId == null) key.startsWith(prefix) else key == runtimeKey(providerId, keyId)
        }
        _usage.value = updated
        withContext(Dispatchers.IO) { persist(updated) }
    }

    private fun isOverBudget(providerId: Uuid, entry: ProviderKeyEntry): Boolean {
        if (entry.spendLimit <= 0.0) return false
        val spent = _usage.value[runtimeKey(providerId, entry.id)]?.spentUsd ?: 0.0
        return spent >= entry.spendLimit
    }

    private fun semaphoreFor(providerId: Uuid, entry: ProviderKeyEntry): Semaphore? {
        if (entry.maxConcurrency <= 0) return null
        val key = "${providerId}/${entry.id}"
        val slot = slots.compute(key) { _, existing ->
            if (existing?.limit == entry.maxConcurrency) existing
            else KeySlot(entry.maxConcurrency, Semaphore(entry.maxConcurrency))
        } ?: return null
        return slot.semaphore
    }

    private suspend fun estimateCost(
        baseUrl: String,
        apiKey: String,
        modelId: String,
        usage: TokenUsage,
    ): Double {
        val origin = baseUrl.toHttpUrlOrNull()?.let { url ->
            url.newBuilder().encodedPath("/").query(null).fragment(null).build().toString().trimEnd('/')
        } ?: return 0.0
        val cached = pricingCache[origin]
        val pricing = if (cached != null && System.currentTimeMillis() - cached.loadedAt < PRICING_TTL_MS) {
            cached.pricing
        } else {
            fetchPricing(origin, apiKey).also { pricingCache[origin] = CachedPricing(it) }
        }
        val model = pricing.modelFor(modelId) ?: return 0.0
        if (model.fixedPriceUsd > 0.0) return model.fixedPriceUsd
        val inputTokens = max(0, usage.promptTokens - usage.cachedTokens)
        val cachedTokens = usage.cachedTokens.coerceAtLeast(0)
        return inputTokens * model.inputPerTokenUsd +
            cachedTokens * model.cachedPerTokenUsd +
            usage.completionTokens * model.outputPerTokenUsd
    }

    private suspend fun fetchPricing(origin: String, apiKey: String): PricingSnapshot =
        withContext(Dispatchers.IO) {
            val quotaPerUnit = runCatching { fetchQuotaPerUnit(origin, apiKey) }.getOrDefault(500_000.0)
            val request = Request.Builder()
                .url("$origin/api/pricing")
                .header("Authorization", "Bearer $apiKey")
                .get()
                .build()
            val body = client.newCall(request).await().use { response ->
                if (!response.isSuccessful) return@withContext PricingSnapshot(emptyMap())
                response.body?.string().orEmpty()
            }
            val data = runCatching {
                json.parseToJsonElement(body).jsonObject["data"]?.jsonArray
            }.getOrNull() ?: return@withContext PricingSnapshot(emptyMap())
            val models = data.mapNotNull { element ->
                val objectValue = runCatching { element.jsonObject }.getOrNull() ?: return@mapNotNull null
                val name = objectValue.string("model_name")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val quotaType = objectValue.long("quota_type") ?: 0L
                val modelRatio = objectValue.double("model_ratio") ?: 0.0
                val completionRatio = objectValue.double("completion_ratio") ?: 1.0
                val cacheRatio = objectValue.double("cache_ratio") ?: 0.0
                val fixedPrice = objectValue.double("model_price") ?: 0.0
                val inputPerToken = if (modelRatio > 0.0) modelRatio / quotaPerUnit else 0.0
                val model = ModelPricing(
                    name = name,
                    inputPerTokenUsd = inputPerToken,
                    outputPerTokenUsd = inputPerToken * completionRatio,
                    cachedPerTokenUsd = inputPerToken * cacheRatio,
                    fixedPriceUsd = if (quotaType == 1L) fixedPrice else 0.0,
                )
                name to model
            }.toMap()
            PricingSnapshot(models)
        }

    private suspend fun fetchQuotaPerUnit(origin: String, apiKey: String): Double =
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url("$origin/api/status")
                .header("Authorization", "Bearer $apiKey")
                .get()
                .build()
            client.newCall(request).await().use { response ->
                if (!response.isSuccessful) return@withContext 500_000.0
                val body = response.body?.string().orEmpty()
                val data = runCatching {
                    json.parseToJsonElement(body).jsonObject["data"]?.jsonObject
                }.getOrNull()
                data?.double("quota_per_unit")?.takeIf { it > 0.0 } ?: 500_000.0
            }
        }

    private fun loadUsage(): Map<String, ProviderKeyUsage> = runCatching {
        if (!file.isFile) return emptyMap()
        json.decodeFromString<Map<String, ProviderKeyUsage>>(file.readText())
    }.getOrDefault(emptyMap())

    private fun persist(usage: Map<String, ProviderKeyUsage>) {
        runCatching {
            file.parentFile?.mkdirs()
            val staging = File(file.parentFile, "${file.name}.tmp")
            staging.writeText(json.encodeToString(usage))
            if (!staging.renameTo(file)) {
                staging.copyTo(file, overwrite = true)
                staging.delete()
            }
        }
    }

    inner class Lease internal constructor(
        private val providerId: Uuid,
        val entry: ProviderKeyEntry,
        private val semaphore: Semaphore?,
    ) : AutoCloseable {
        private val closed = AtomicBoolean(false)

        override fun close() {
            if (closed.compareAndSet(false, true)) semaphore?.release()
        }
    }

    private data class KeySlot(val limit: Int, val semaphore: Semaphore)

    private data class CachedPricing(val pricing: PricingSnapshot, val loadedAt: Long = System.currentTimeMillis())

    private data class PricingSnapshot(val models: Map<String, ModelPricing>) {
        fun modelFor(modelId: String): ModelPricing? {
            models[modelId]?.let { return it }
            val lower = modelId.lowercase()
            return models.values
                .filter { it.name.lowercase().endsWith(lower) || lower.endsWith(it.name.lowercase()) }
                .maxByOrNull { it.name.length }
        }
    }

    private data class ModelPricing(
        val name: String,
        val inputPerTokenUsd: Double,
        val outputPerTokenUsd: Double,
        val cachedPerTokenUsd: Double,
        val fixedPriceUsd: Double,
    )

    private fun runtimeKey(providerId: Uuid, keyId: Uuid): String = "$providerId/$keyId"

    private fun JsonObject.string(name: String): String? =
        runCatching { this[name]?.jsonPrimitive?.contentOrNull }.getOrNull()

    private fun JsonObject.double(name: String): Double? =
        runCatching { this[name]?.jsonPrimitive?.doubleOrNull }.getOrNull()

    private fun JsonObject.long(name: String): Long? =
        runCatching { this[name]?.jsonPrimitive?.longOrNull }.getOrNull()

    private companion object {
        const val ACQUIRE_TIMEOUT_MS = 30_000L
        const val ACQUIRE_POLL_MS = 80L
        const val PRICING_TTL_MS = 10 * 60 * 1000L
    }
}
