package com.bolbuddy

import com.bolbuddy.core.domain.ModelManifest
import com.bolbuddy.core.domain.ModelPackInfo
import com.bolbuddy.core.models.ModelPackStatus
import com.bolbuddy.core.models.ModelRepository
import com.bolbuddy.ui.setup.ModelSetupViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class ModelSetupViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `transitions from NotInstalled through download stages to Ready`() = runTest {
        val pack = ModelPackInfo(
            id = "asr-en-in-v1",
            name = "Vosk Small EN-IN",
            language = "en-IN",
            version = "0.4",
            downloadUrl = "https://example.com/model.zip",
            sha256 = "abc",
            sizeBytes = 100L,
            license = "Apache-2.0",
            noticeText = "Apache 2.0",
        )
        val fakeRepo = object : ModelRepository {
            private var status: ModelPackStatus = ModelPackStatus.NotInstalled
            override suspend fun loadManifest(preferRemote: Boolean) = ModelManifest(1, listOf(pack))
            override fun getPackStatus(pack: ModelPackInfo) = status
            override fun downloadAndInstall(pack: ModelPackInfo): Flow<ModelPackStatus> = flow {
                emit(ModelPackStatus.Downloading(50L, 100L))
                emit(ModelPackStatus.Verifying)
                val ready = ModelPackStatus.Ready(File("/tmp/asr-en-in-v1"))
                status = ready
                emit(ready)
            }
            override suspend fun deletePack(packId: String) {
                status = ModelPackStatus.NotInstalled
            }
        }

        val vm = ModelSetupViewModel(fakeRepo)
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isReady)

        vm.startDownload()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.isReady)
        assertEquals(File("/tmp/asr-en-in-v1").absolutePath, vm.uiState.value.modelDirPath)
    }

    @Test
    fun `surfaces Failed download message cleanly`() = runTest {
        val pack = ModelPackInfo("asr-en-in-v1", "Test", "en-IN", "0.4", "url", "sha", 10L, "Apache-2.0", "n")
        val fakeRepo = object : ModelRepository {
            override suspend fun loadManifest(preferRemote: Boolean) = ModelManifest(1, listOf(pack))
            override fun getPackStatus(pack: ModelPackInfo) = ModelPackStatus.NotInstalled
            override fun downloadAndInstall(pack: ModelPackInfo): Flow<ModelPackStatus> = flow {
                emit(ModelPackStatus.Failed("Offline - connect Wi-Fi"))
            }
            override suspend fun deletePack(packId: String) = Unit
        }

        val vm = ModelSetupViewModel(fakeRepo)
        advanceUntilIdle()
        vm.startDownload()
        advanceUntilIdle()

        assertFalse(vm.uiState.value.isReady)
        assertEquals("Offline - connect Wi-Fi", vm.uiState.value.errorMessage)
    }
}
