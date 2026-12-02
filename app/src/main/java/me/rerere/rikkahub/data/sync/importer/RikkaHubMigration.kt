package me.rerere.rikkahub.data.sync.importer

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.migration.SettingsJsonMigrator
import me.rerere.rikkahub.data.datastore.normalized
import me.rerere.rikkahub.data.model.withRpCardDefaults
import me.rerere.rikkahub.utils.JsonInstant
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipInputStream
import kotlin.uuid.Uuid

object RikkaHubMigration {
    private const val MAX_SETTINGS_BYTES = 64 * 1024 * 1024

    data class Result(
        val providers: Int,
        val assistants: Int,
        val modeInjections: Int,
        val lorebooks: Int,
        val mcpServers: Int,
        val tags: Int,
    )

    suspend fun merge(
        context: Context,
        uri: Uri,
        current: Settings,
    ): Pair<Settings, Result> = withContext(Dispatchers.IO) {
        val raw = readSettingsJson(context, uri)
        val migrated = SettingsJsonMigrator.migrate(raw)
        val imported = JsonInstant.decodeFromString<Settings>(migrated)
        mergeSettings(current, imported)
    }

    internal fun mergeSettings(
        current: Settings,
        imported: Settings,
    ): Pair<Settings, Result> {
        require(!imported.init) { "backup_contains_uninitialized_settings" }

        val providers = mergeImportedProviders(current.providers, imported.providers)
        val providerCount = providers.size - current.providers.size
        val modelIds = providers.flatMap { it.models }.mapTo(HashSet()) { it.id }
        val assistants = mergeById(
            current.assistants,
            imported.assistants.map { it.withRpCardDefaults() },
        ) { it.id }.let { (merged, count) ->
            merged.map { assistant ->
                if (assistant.chatModelId != null && assistant.chatModelId !in modelIds) {
                    assistant.copy(chatModelId = null)
                } else {
                    assistant
                }
            } to count
        }
        val (modeInjections, injectionCount) = mergeById(
            current.modeInjections,
            imported.modeInjections,
        ) { it.id }
        val (lorebooks, lorebookCount) = mergeById(current.lorebooks, imported.lorebooks) { it.id }
        val (mcpServers, mcpCount) = mergeById(current.mcpServers, imported.mcpServers) { it.id }
        val (tags, tagCount) = mergeById(current.assistantTags, imported.assistantTags) { it.id }
        val (quickMessages, _) = mergeById(current.quickMessages, imported.quickMessages) { it.id }
        val (searchServices, _) = mergeById(current.searchServices, imported.searchServices) { it.id }

        val merged = current.copy(
            providers = providers,
            assistants = assistants.first,
            assistantTags = tags,
            searchServices = searchServices,
            mcpServers = mcpServers,
            modeInjections = modeInjections,
            lorebooks = lorebooks,
            quickMessages = quickMessages,
        ).normalized()

        return merged to Result(
            providers = providerCount,
            assistants = assistants.second,
            modeInjections = injectionCount,
            lorebooks = lorebookCount,
            mcpServers = mcpCount,
            tags = tagCount,
        )
    }

    private fun readSettingsJson(context: Context, uri: Uri): String {
        val input = context.contentResolver.openInputStream(uri) ?: error("cannot_open_backup")
        BufferedInputStream(input).use { stream ->
            stream.mark(4)
            val magic = ByteArray(4)
            val read = stream.read(magic)
            stream.reset()
            if (read == 4 && magic[0] == 'P'.code.toByte() && magic[1] == 'K'.code.toByte()) {
                return readFromZip(stream)
            }
            return stream.readLimitedUtf8(MAX_SETTINGS_BYTES)
        }
    }

    private fun readFromZip(stream: InputStream): String {
        ZipInputStream(stream).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory && entry.name == "settings.json") {
                    return zip.readLimitedUtf8(MAX_SETTINGS_BYTES)
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        error("settings_json_not_found")
    }

    private fun InputStream.readLimitedUtf8(maxBytes: Int): String {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (total < maxBytes) {
            val read = read(buffer, 0, minOf(buffer.size, maxBytes - total))
            if (read <= 0) break
            output.write(buffer, 0, read)
            total += read
        }
        return String(output.toByteArray(), StandardCharsets.UTF_8)
    }

    private fun <T> mergeById(
        current: List<T>,
        imported: List<T>,
        id: (T) -> Uuid,
    ): Pair<List<T>, Int> {
        val ids = current.mapTo(HashSet(), id)
        val added = imported.filter { ids.add(id(it)) }
        return (current + added) to added.size
    }
}
