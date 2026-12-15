package me.rerere.rikkahub.data.ai

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.db.dao.MemoryDAO
import me.rerere.rikkahub.data.db.entity.MemoryFileEntity
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.AssistantMemoryMode
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.rules.Timeout
import java.io.File
import java.util.UUID

/**
 * 旧角色记忆模式迁移的集成测试：真实 SettingsStore（临时目录上的 Preferences DataStore）加假 MemoryDAO。
 * 覆盖完整设置写回、二次运行幂等、内置角色与已选角色不动、以及绝不删除 MemoryFile。
 */
class MemoryModeMigrationTest {
    @get:Rule
    val temp = TemporaryFolder()

    @get:Rule
    val timeout: Timeout = Timeout.seconds(60)

    private lateinit var scope: CoroutineScope
    private lateinit var store: SettingsStore
    private lateinit var dao: FakeMemoryDao
    private lateinit var migration: MemoryModeMigration

    @Before
    fun setUp() {
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val dataStore = PreferenceDataStoreFactory.create(scope = scope) {
            File(temp.root, "settings.preferences_pb")
        }
        store = SettingsStore(dataStore, scope)
        dao = FakeMemoryDao()
        migration = MemoryModeMigration(store, dao)
    }

    @After
    fun tearDown() {
        runBlocking { scope.coroutineContext[Job]?.cancelAndJoin() }
    }

    private fun assistant(
        id: String = UUID.randomUUID().toString(),
        mode: AssistantMemoryMode = AssistantMemoryMode.RP,
        chosen: Boolean = false,
        builtIn: Boolean = false,
        name: String = "legacy-$id",
    ) = Assistant(
        id = kotlin.uuid.Uuid.parse(id),
        name = name,
        memoryMode = mode,
        memoryModeChosen = chosen,
        isBuiltIn = builtIn,
    )

    @Test
    fun legacyRoleWithMemoryFilesIsWrittenBackAsNormal() = runBlocking {
        val legacy = assistant(mode = AssistantMemoryMode.RP, chosen = false)
        dao.files[legacy.id.toString()] = 2
        seed(legacy)

        migration.run()

        val stored = store.awaitLoaded().assistants.single()
        assertEquals(AssistantMemoryMode.NORMAL, stored.memoryMode)
        assertTrue(stored.memoryModeChosen)
        assertEquals(0, dao.deleteCalls)
    }

    @Test
    fun legacyRoleWithoutMemoryFilesStaysRpButIsMarkedChosen() = runBlocking {
        val legacy = assistant(mode = AssistantMemoryMode.RP, chosen = false)
        seed(legacy)

        migration.run()

        val stored = store.awaitLoaded().assistants.single()
        assertEquals(AssistantMemoryMode.RP, stored.memoryMode)
        assertTrue(stored.memoryModeChosen)
    }

    @Test
    fun chosenRolesAreNeverTouchedEvenWithFilesInTheOtherMode() = runBlocking {
        val chosenRp = assistant(mode = AssistantMemoryMode.RP, chosen = true)
        val chosenNormal = assistant(mode = AssistantMemoryMode.NORMAL, chosen = true)
        dao.files[chosenRp.id.toString()] = 3
        seed(chosenRp, chosenNormal)

        migration.run()

        val stored = store.awaitLoaded().assistants.associateBy { it.id }
        assertEquals(AssistantMemoryMode.RP, stored.getValue(chosenRp.id).memoryMode)
        assertEquals(AssistantMemoryMode.NORMAL, stored.getValue(chosenNormal.id).memoryMode)
        assertTrue(stored.getValue(chosenRp.id).memoryModeChosen)
    }

    @Test
    fun builtInRolesAreNotMigrated() = runBlocking {
        val builtIn = assistant(mode = AssistantMemoryMode.RP, chosen = false, builtIn = true)
        dao.files[builtIn.id.toString()] = 1
        seed(builtIn)

        migration.run()

        val stored = store.awaitLoaded().assistants.single()
        assertEquals(AssistantMemoryMode.RP, stored.memoryMode)
        assertFalse(stored.memoryModeChosen)
    }

    @Test
    fun secondRunIsNoOp() = runBlocking {
        val legacy = assistant(mode = AssistantMemoryMode.RP, chosen = false)
        dao.files[legacy.id.toString()] = 1
        seed(legacy)

        migration.run()
        val afterFirst = store.awaitLoaded()
        val lookupsAfterFirst = dao.lookupCount
        migration.run()
        val afterSecond = store.awaitLoaded()

        assertEquals(afterFirst.assistants.map { it.memoryMode }, afterSecond.assistants.map { it.memoryMode })
        assertTrue(afterSecond.assistants.single().memoryModeChosen)
        // 二次运行不应再为已迁移角色查询 MemoryFile。
        assertEquals(lookupsAfterFirst, dao.lookupCount)
    }

    @Test
    fun migrationNeverDeletesMemoryFiles() = runBlocking {
        val legacy = assistant(mode = AssistantMemoryMode.RP, chosen = false)
        dao.files[legacy.id.toString()] = 4
        seed(legacy)

        migration.run()

        assertEquals(0, dao.deleteCalls)
        assertEquals(4, dao.files.getValue(legacy.id.toString()))
    }

    private suspend fun seed(vararg assistants: Assistant) {
        store.update { it.copy(assistants = assistants.toList()) }
    }

    /** 只实现迁移用得到的查询；删除被显式计数，用来断言迁移从不删除任何 MemoryFile。 */
    private class FakeMemoryDao : MemoryDAO {
        val files = mutableMapOf<String, Int>()
        var deleteCalls = 0
        var lookupCount = 0

        private fun filesFor(assistantId: String): List<MemoryFileEntity> {
            lookupCount += 1
            return List(files[assistantId] ?: 0) { index ->
                MemoryFileEntity(assistantId = assistantId, path = "/memory-$index.md", content = "note")
            }
        }

        override fun getFilesOfAssistantFlow(assistantId: String): Flow<List<MemoryFileEntity>> =
            MutableStateFlow(filesFor(assistantId))

        override suspend fun getFilesOfAssistant(assistantId: String): List<MemoryFileEntity> = filesFor(assistantId)

        override suspend fun getFile(assistantId: String, path: String): MemoryFileEntity? =
            filesFor(assistantId).firstOrNull { it.path == path }

        override suspend fun upsertFile(file: MemoryFileEntity) = Unit

        override suspend fun upsertFiles(files: List<MemoryFileEntity>) = Unit

        override suspend fun deleteFile(assistantId: String, path: String) {
            deleteCalls += 1
        }

        override suspend fun deleteFilesOfAssistant(assistantId: String) {
            deleteCalls += 1
        }
    }
}
