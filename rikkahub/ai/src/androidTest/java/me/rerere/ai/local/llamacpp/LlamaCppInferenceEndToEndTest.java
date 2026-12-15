package me.rerere.ai.local.llamacpp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/** Real GGUF tests. Supply -e modelPath /absolute/model.gguf to override the default. */
@RunWith(AndroidJUnit4.class)
public class LlamaCppInferenceEndToEndTest {
    private static final String TAG = "LlamaCppInferenceE2E";
    private static final String FILE_NAME = "Qwen3-0.6B-Q8_0.gguf";
    private static final int MAX_TOKENS = 1;
    private static final int STOP = 2;
    private static final int CANCELLED = 3;

    @Test
    public void chineseChatStreamsRealTokens() throws Exception {
        File model = modelFile();
        long started = SystemClock.elapsedRealtimeNanos();
        long handle = load(model);
        long loaded = SystemClock.elapsedRealtimeNanos();
        try {
            Generation result = generate(handle, 32, false);
            report("chineseChatStreamsRealTokens", result, started, loaded);
            assertFalse("Expected non-empty generated text. " + result.status(), result.text.toString().trim().isEmpty());
            assertTrue(result.status(), result.reason == STOP || result.reason == MAX_TOKENS);
            assertEquals(result.status(), 0, result.errorCode);
            assertEquals("Exactly one finish callback", 1, result.finishCount);
            assertTrue("Expected token callbacks", result.tokenCallbacks > 0);
        } finally {
            LlamaCppNative.nativeFreeModel(handle);
        }
    }

    @Test
    public void cancelAfterFirstTokenAndFreeSafely() throws Exception {
        File model = modelFile();
        long started = SystemClock.elapsedRealtimeNanos();
        long handle = load(model);
        long loaded = SystemClock.elapsedRealtimeNanos();
        try {
            Generation result = generate(handle, 512, true);
            report("cancelAfterFirstTokenAndFreeSafely", result, started, loaded);
            assertEquals(result.status(), CANCELLED, result.reason);
            assertEquals(result.status(), 0, result.errorCode);
            assertEquals(1, result.finishCount);
            assertEquals("No more text callbacks after cancellation", 1, result.tokenCallbacks);
            assertTrue("At least one token must have been generated", result.generatedTokens >= 1);
        } finally {
            LlamaCppNative.nativeFreeModel(handle);
            LlamaCppNative.nativeFreeModel(handle);
        }
    }

    @Test
    public void modelCanBeLoadedAgainAfterFree() throws Exception {
        File model = modelFile();
        for (int attempt = 1; attempt <= 2; attempt++) {
            long started = SystemClock.elapsedRealtimeNanos();
            long handle = load(model);
            try {
                log("case=modelCanBeLoadedAgainAfterFree attempt=" + attempt
                        + " loadMs=" + milliseconds(SystemClock.elapsedRealtimeNanos() - started)
                        + " handle=" + handle);
            } finally {
                LlamaCppNative.nativeFreeModel(handle);
            }
        }
    }

    @Test
    public void qwenEmbeddingPoolsAndNormalizesChineseText() throws Exception {
        File model = modelFile("Qwen3-Embedding-0.6B-Q8_0.gguf");
        long started = SystemClock.elapsedRealtimeNanos();
        LlamaCppNative.EmbeddingResult first = LlamaCppNative.nativeEmbed(
                utf8(model.getAbsolutePath()), utf8("学生电子档案袋支持按学期检索。"), 2048, 4);
        long firstEnded = SystemClock.elapsedRealtimeNanos();
        LlamaCppNative.EmbeddingResult second = LlamaCppNative.nativeEmbed(
                utf8(model.getAbsolutePath()), utf8("学生电子档案袋支持按学期检索。"), 2048, 4);
        long ended = SystemClock.elapsedRealtimeNanos();
        assertEquals("Qwen3-Embedding-0.6B output dimension", 1024, first.dimension);
        assertEquals(1024, first.vector.length);
        assertTrue("Pooling metadata must be resolved by llama.cpp", first.poolingType > 0);
        assertEquals(first.dimension, second.dimension);
        assertEquals(first.poolingType, second.poolingType);
        double norm = 0.0;
        double dot = 0.0;
        double normSecond = 0.0;
        boolean nonZero = false;
        for (int i = 0; i < first.vector.length; i++) {
            double a = first.vector[i];
            double b = second.vector[i];
            norm += a * a;
            normSecond += b * b;
            dot += a * b;
            nonZero |= a != 0.0;
        }
        double cosine = dot / Math.sqrt(norm * normSecond);
        log("case=qwenEmbeddingPoolsAndNormalizesChineseText dimension=" + first.dimension
                + " pooling=" + first.poolingType + " nonZero=" + nonZero
                + " norm=" + norm + " cosine=" + cosine
                + " firstMs=" + milliseconds(firstEnded - started)
                + " totalMs=" + milliseconds(ended - started));
        assertTrue("Embedding must not be all zero", nonZero);
        assertEquals("L2-normalized embedding", 1.0, norm, 0.02);
        assertEquals("Repeated text cosine similarity", 1.0, cosine, 0.002);
    }

    private File modelFile() {
        return modelFile(FILE_NAME);
    }

    private File modelFile(String defaultName) {
        String modelPath = InstrumentationRegistry.getArguments().getString("modelPath");
        File file;
        if (modelPath != null && !modelPath.trim().isEmpty()) {
            file = new File(modelPath);
        } else {
            Context context = InstrumentationRegistry.getInstrumentation().getContext();
            File external = context.getExternalFilesDir(null);
            Assume.assumeTrue("External files directory unavailable", external != null);
            file = new File(external, defaultName);
        }
        Assume.assumeTrue("GGUF model missing: " + file, file.isFile());
        assertTrue("Model path must be absolute", file.isAbsolute());
        log("modelPath=" + file.getAbsolutePath() + " bytes=" + file.length());
        return file;
    }

    private long load(File model) throws LlamaCppNative.NativeFailure {
        long handle = LlamaCppNative.nativeLoadModel(utf8(model.getAbsolutePath()), 512, 4, 0);
        assertNotEquals("Expected an opaque nonzero model handle", 0L, handle);
        return handle;
    }

    private Generation generate(long handle, int maxTokens, boolean cancelAfterFirstToken) throws Exception {
        Generation result = new Generation(handle, cancelAfterFirstToken);
        ExecutorService worker = Executors.newSingleThreadExecutor();
        try {
            result.started = SystemClock.elapsedRealtimeNanos();
            Future<?> generation = worker.submit(() -> LlamaCppNative.nativeGenerate(
                    handle, utf8(""), true, maxTokens, 0.2f, 40, 0.95f, 42,
                    cancelAfterFirstToken ? new byte[0][] : new byte[][]{utf8("！")}, result,
                    new byte[][]{utf8("system"), utf8("user")},
                    new byte[][]{
                            utf8("你是一个中文助手。请直接、简短地回答，不要解释思考过程。/no_think"),
                            utf8("请用中文说一句你好。/no_think")
                    }));
            generation.get(180, TimeUnit.SECONDS);
            result.ended = SystemClock.elapsedRealtimeNanos();
            return result;
        } finally {
            LlamaCppNative.nativeCancel(handle);
            worker.shutdown();
            if (!worker.awaitTermination(30, TimeUnit.SECONDS)) worker.shutdownNow();
            if (result.ended == 0) {
                log("generationIncomplete " + result.status() + " text=" + result.text);
            }
        }
    }

    private void report(String name, Generation result, long started, long loaded) {
        String text = result.text.toString();
        log("case=" + name + " " + result.status()
                + " loadMs=" + milliseconds(loaded - started)
                + " firstTokenMs=" + (result.firstToken == 0 ? -1 : milliseconds(result.firstToken - result.started))
                + " totalMs=" + milliseconds(result.ended - started)
                + " generationMs=" + milliseconds(result.ended - result.started)
                + " text=" + text.substring(0, Math.min(120, text.length())).replace("\n", "\\n"));
    }

    private static long milliseconds(long nanos) { return TimeUnit.NANOSECONDS.toMillis(nanos); }

    private static byte[] utf8(String text) { return text.getBytes(StandardCharsets.UTF_8); }

    private static void log(String message) {
        Log.i(TAG, message);
        System.out.println(TAG + " " + message);
    }

    private static final class Generation implements LlamaCppNative.Callback {
        final long handle;
        final boolean cancelAfterFirstToken;
        final StringBuilder text = new StringBuilder();
        long started;
        long firstToken;
        long ended;
        int tokenCallbacks;
        int generatedTokens;
        int finishCount;
        int reason = -1;
        int errorCode = -1;
        String message = "";

        Generation(long handle, boolean cancelAfterFirstToken) {
            this.handle = handle;
            this.cancelAfterFirstToken = cancelAfterFirstToken;
        }

        @Override
        public boolean onToken(byte[] utf8) {
            if (firstToken == 0) firstToken = SystemClock.elapsedRealtimeNanos();
            tokenCallbacks++;
            text.append(new String(utf8, StandardCharsets.UTF_8));
            if (cancelAfterFirstToken) LlamaCppNative.nativeCancel(handle);
            return true;
        }

        @Override
        public void onFinished(int reason, int generatedTokens, int errorCode, String message) {
            this.finishCount++;
            this.reason = reason;
            this.generatedTokens = generatedTokens;
            this.errorCode = errorCode;
            this.message = message;
        }

        String status() {
            return "reason=" + reason + " tokens=" + generatedTokens + " callbacks=" + tokenCallbacks
                    + " errorCode=" + errorCode + " message=" + message;
        }
    }
}
