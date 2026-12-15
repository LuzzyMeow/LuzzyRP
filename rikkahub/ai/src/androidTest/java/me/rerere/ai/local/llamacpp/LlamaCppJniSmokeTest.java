package me.rerere.ai.local.llamacpp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.os.Build;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Arrays;
import java.nio.charset.StandardCharsets;

/**
 * JNI 冒烟：证明本地库能在真实设备/模拟器上加载、跨 JNI 调用能返回编译期 ABI 名；
 * 验证版本、后端初始化和非法模型路径，不依赖模型下载。
 */
@RunWith(AndroidJUnit4.class)
public class LlamaCppJniSmokeTest {
    private static final String TAG = "LlamaCppJniSmokeTest";

    @Test
    public void nativeLibraryLoadsAndReportsBuildAbi() {
        String[] abis = Build.SUPPORTED_ABIS;
        assertNotNull("设备必须报告支持的 ABI", abis);
        assertFalse("设备必须至少支持一个 ABI", abis.length == 0);

        String jniAbi = LlamaCppNative.nativeBuildInfo();
        Log.i(TAG, "device abis=" + Arrays.toString(abis) + " jniBuildAbi=" + jniAbi);

        assertNotNull("JNI 必须返回编译时 ABI 名", jniAbi);
        assertEquals("JNI 库返回的 ABI 必须与设备主 ABI 一致", abis[0], jniAbi);
    }

    @Test
    public void nativeVersionAndBackendInitialize() {
        assertTrue(LlamaCppNative.nativeLlamaVersion().startsWith("1.1.1"));
        LlamaCppNative.nativeInitBackend();
        LlamaCppNative.nativeInitBackend();
    }

    @Test
    public void missingModelReturnsReadableErrorCode() {
        try {
            LlamaCppNative.nativeLoadModel(
                    "/nonexistent/llamacpp-smoke.gguf".getBytes(StandardCharsets.UTF_8), 128, 1, 0);
            fail("Missing model must fail");
        } catch (LlamaCppNative.NativeFailure error) {
            assertEquals(4, error.code);
            assertTrue(error.getMessage().contains("GGUF"));
        }
        LlamaCppNative.nativeCancel(0);
        LlamaCppNative.nativeFreeModel(0);
        LlamaCppNative.nativeFreeModel(0);
    }
}
