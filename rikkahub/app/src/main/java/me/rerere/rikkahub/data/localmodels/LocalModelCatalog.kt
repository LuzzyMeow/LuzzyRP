package me.rerere.rikkahub.data.localmodels

/** 本地模型目录：数据逐项取自已固定的 Operit2 commit 46f252e3（LocalChatCatalog.rs 的 GgufChatModel 与 LocalModelCatalog.rs 的清单）。 */
enum class LocalModelKind { CHAT, EMBEDDING }

/** 本地推理引擎。没有对应引擎时条目只能展示元数据，不能视为可推理模型。 */
enum class LocalModelEngine { LLAMA_CPP }

/** 按目录安装的多文件模型的单个文件。 */
data class LocalModelFile(
    val relativePath: String,
    val sha256: String,
    val byteSize: Long,
)

data class LocalModelEntry(
    val id: String,
    val displayName: String,
    val description: String,
    val repository: String,
    val revision: String,
    val fileName: String,
    val sha256: String,
    val byteSize: Long,
    val license: String,
    val languages: List<String>,
    val tags: List<String>,
    val kind: LocalModelKind = LocalModelKind.CHAT,
    /** false 表示官方来源/哈希尚未核实，列表仅展示，不提供下载。 */
    val verified: Boolean = true,
    val engine: LocalModelEngine = LocalModelEngine.LLAMA_CPP,
    /**
     * ModelScope 的仓库路径与 revision 必须与 HuggingFace 分开建模：ModelScope 不认 HF 的 commit SHA，
     * 用 HF revision 拼出的 resolve URL 实测返回 404。null 表示该条目在 ModelScope 没有对应仓库。
     */
    val modelScopeRepository: String? = null,
    val modelScopeRevision: String = "master",
    /** HF and hf-mirror can use a branch different from the ModelScope branch. */
    val huggingFaceRevision: String? = null,
    /** 多文件条目的文件清单；单文件条目留空，由 fileName/sha256/byteSize 描述。 */
    val files: List<LocalModelFile> = emptyList(),
)

object LocalModelCatalog {
    /**
     * 已核实的 llama.cpp 模型，包含聊天模型与 Qwen3 Embedding 0.6B。
     * license 逐条取自上表 license 字段，不从模型家族推定。
     * modelScopeRepository 仅在实测存在对应镜像仓库时给出（ModelScope 文件 API 200 且 sha256 与 HF 一致）。
     */
    val models: List<LocalModelEntry> = listOf(
        LocalModelEntry(id = "qwen3.5-0.8b-gguf", displayName = "Qwen3.5 0.8B", description = "Qwen3.5 0.8B multilingual chat and reasoning model, Q4_K_M; text-only local inference.", repository = "unsloth/Qwen3.5-0.8B-GGUF", revision = "6ab461498e2023f6e3c1baea90a8f0fe38ab64d0", fileName = "Qwen3.5-0.8B-Q4_K_M.gguf", sha256 = "bd258782e35f7f458f8aced1adc053e6e92e89bc735ba3be89d38a06121dc517", byteSize = 532517120L, license = "apache-2.0", languages = listOf("zh", "en"), tags = listOf(), kind = LocalModelKind.CHAT, modelScopeRepository = "unsloth/Qwen3.5-0.8B-GGUF"),
        LocalModelEntry(id = "qwen3.5-2b-gguf", displayName = "Qwen3.5 2B", description = "Qwen3.5 2B multilingual chat and reasoning model, Q4_K_M; text-only local inference.", repository = "unsloth/Qwen3.5-2B-GGUF", revision = "f6d5376be1edb4d416d56da11e5397a961aca8ae", fileName = "Qwen3.5-2B-Q4_K_M.gguf", sha256 = "aaf42c8b7c3cab2bf3d69c355048d4a0ee9973d48f16c731c0520ee914699223", byteSize = 1280835840L, license = "apache-2.0", languages = listOf("zh", "en"), tags = listOf(), kind = LocalModelKind.CHAT, modelScopeRepository = "unsloth/Qwen3.5-2B-GGUF"),
        LocalModelEntry(id = "qwen3.5-4b-gguf", displayName = "Qwen3.5 4B", description = "Qwen3.5 4B multilingual chat and reasoning model, Q4_K_M; text-only local inference.", repository = "unsloth/Qwen3.5-4B-GGUF", revision = "e87f176479d0855a907a41277aca2f8ee7a09523", fileName = "Qwen3.5-4B-Q4_K_M.gguf", sha256 = "00fe7986ff5f6b463e62455821146049db6f9313603938a70800d1fb69ef11a4", byteSize = 2740937888L, license = "apache-2.0", languages = listOf("zh", "en"), tags = listOf(), kind = LocalModelKind.CHAT, modelScopeRepository = "unsloth/Qwen3.5-4B-GGUF"),
        LocalModelEntry(id = "qwen3-1.7b-gguf", displayName = "Qwen3 1.7B", description = "Qwen3 1.7B multilingual chat and reasoning model, Q4_K_M.", repository = "unsloth/Qwen3-1.7B-GGUF", revision = "d7f544eead698dbd1f15126ef60b45a1e1933222", fileName = "Qwen3-1.7B-Q4_K_M.gguf", sha256 = "b139949c5bd74937ad8ed8c8cf3d9ffb1e99c866c823204dc42c0d91fa181897", byteSize = 1107409472L, license = "apache-2.0", languages = listOf("zh", "en"), tags = listOf(), kind = LocalModelKind.CHAT, modelScopeRepository = "unsloth/Qwen3-1.7B-GGUF"),
        LocalModelEntry(id = "qwen3-4b-gguf", displayName = "Qwen3 4B", description = "Qwen3 4B multilingual chat and reasoning model, Q4_K_M.", repository = "Qwen/Qwen3-4B-GGUF", revision = "bc640142c66e1fdd12af0bd68f40445458f3869b", fileName = "Qwen3-4B-Q4_K_M.gguf", sha256 = "7485fe6f11af29433bc51cab58009521f205840f5b4ae3a32fa7f92e8534fdf5", byteSize = 2497280256L, license = "apache-2.0", languages = listOf("zh", "en"), tags = listOf(), kind = LocalModelKind.CHAT, modelScopeRepository = "Qwen/Qwen3-4B-GGUF"),
        LocalModelEntry(id = "qwen3-8b-gguf", displayName = "Qwen3 8B", description = "Qwen3 8B multilingual chat and reasoning model, Q4_K_M.", repository = "Qwen/Qwen3-8B-GGUF", revision = "7c41481f57cb95916b40956ab2f0b139b296d974", fileName = "Qwen3-8B-Q4_K_M.gguf", sha256 = "d98cdcbd03e17ce47681435b5150e34c1417f50b5c0019dd560e4882c5745785", byteSize = 5027783488L, license = "apache-2.0", languages = listOf("zh", "en"), tags = listOf(), kind = LocalModelKind.CHAT, modelScopeRepository = "Qwen/Qwen3-8B-GGUF"),
        LocalModelEntry(id = "qwen2.5-0.5b-instruct-gguf", displayName = "Qwen2.5 0.5B Instruct", description = "Qwen2.5 0.5B instruction model for Chinese and English chat, Q4_K_M.", repository = "Qwen/Qwen2.5-0.5B-Instruct-GGUF", revision = "9217f5db79a29953eb74d5343926648285ec7e67", fileName = "qwen2.5-0.5b-instruct-q4_k_m.gguf", sha256 = "74a4da8c9fdbcd15bd1f6d01d621410d31c6fc00986f5eb687824e7b93d7a9db", byteSize = 491400032L, license = "apache-2.0", languages = listOf("zh", "en"), tags = listOf(), kind = LocalModelKind.CHAT, modelScopeRepository = "Qwen/Qwen2.5-0.5B-Instruct-GGUF"),
        LocalModelEntry(id = "qwen2.5-1.5b-instruct-gguf", displayName = "Qwen2.5 1.5B Instruct", description = "Qwen2.5 1.5B instruction model for Chinese and English chat, Q4_K_M.", repository = "Qwen/Qwen2.5-1.5B-Instruct-GGUF", revision = "91cad51170dc346986eccefdc2dd33a9da36ead9", fileName = "qwen2.5-1.5b-instruct-q4_k_m.gguf", sha256 = "6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e", byteSize = 1117320736L, license = "apache-2.0", languages = listOf("zh", "en"), tags = listOf(), kind = LocalModelKind.CHAT, modelScopeRepository = "Qwen/Qwen2.5-1.5B-Instruct-GGUF"),
        LocalModelEntry(id = "qwen2.5-3b-instruct-gguf", displayName = "Qwen2.5 3B Instruct", description = "Qwen2.5 3B instruction model for Chinese and English chat, Q4_K_M.", repository = "Qwen/Qwen2.5-3B-Instruct-GGUF", revision = "7dabda4d13d513e3e842b20f0d435c732f172cbe", fileName = "qwen2.5-3b-instruct-q4_k_m.gguf", sha256 = "626b4a6678b86442240e33df819e00132d3ba7dddfe1cdc4fbb18e0a9615c62d", byteSize = 2104932768L, license = "qwen-research", languages = listOf("zh", "en"), tags = listOf(), kind = LocalModelKind.CHAT, modelScopeRepository = "Qwen/Qwen2.5-3B-Instruct-GGUF"),
        LocalModelEntry(id = "qwen2.5-coder-0.5b-instruct-gguf", displayName = "Qwen2.5-Coder 0.5B Instruct", description = "Qwen2.5-Coder 0.5B instruction model for coding and code completion, Q4_K_M.", repository = "Qwen/Qwen2.5-Coder-0.5B-Instruct-GGUF", revision = "ebb2015119c907b064c512bf053e945850b5875f", fileName = "qwen2.5-coder-0.5b-instruct-q4_k_m.gguf", sha256 = "1d9614638d18024d0fbb36575a15f1302a3adf044df10345688ec4f6e1c4ff32", byteSize = 491400064L, license = "apache-2.0", languages = listOf("zh", "en"), tags = listOf(), kind = LocalModelKind.CHAT, modelScopeRepository = "Qwen/Qwen2.5-Coder-0.5B-Instruct-GGUF"),
        LocalModelEntry(id = "qwen2.5-coder-1.5b-instruct-gguf", displayName = "Qwen2.5-Coder 1.5B Instruct", description = "Qwen2.5-Coder 1.5B instruction model for coding and code completion, Q4_K_M.", repository = "Qwen/Qwen2.5-Coder-1.5B-Instruct-GGUF", revision = "f86cb2c1fa58255f8052cc32aeede1b7482d4361", fileName = "qwen2.5-coder-1.5b-instruct-q4_k_m.gguf", sha256 = "cc324af070c2ecbfd324a30884d2f951a7ff756aba85cb811a6ec436933bb046", byteSize = 1117320768L, license = "apache-2.0", languages = listOf("zh", "en"), tags = listOf(), kind = LocalModelKind.CHAT, modelScopeRepository = "Qwen/Qwen2.5-Coder-1.5B-Instruct-GGUF"),
        LocalModelEntry(id = "qwen2.5-coder-3b-instruct-gguf", displayName = "Qwen2.5-Coder 3B Instruct", description = "Qwen2.5-Coder 3B instruction model for coding and code completion, Q4_K_M.", repository = "Qwen/Qwen2.5-Coder-3B-Instruct-GGUF", revision = "f74adce6aa16316c625447af059dbebe4983757c", fileName = "qwen2.5-coder-3b-instruct-q4_k_m.gguf", sha256 = "724fb256bec1ff062b2f65e4569e871ad2e95ab2a3989723d1769c54294730b7", byteSize = 2104932800L, license = "qwen-research", languages = listOf("zh", "en"), tags = listOf(), kind = LocalModelKind.CHAT, modelScopeRepository = "Qwen/Qwen2.5-Coder-3B-Instruct-GGUF"),
        LocalModelEntry(id = "spark-x2.6-1.7b-gguf", displayName = "讯飞 Spark X2.6 1.7B", description = "iFlytek Spark X2.6 1.7B on-device chat and reasoning model, Q4_K_M.", repository = "XHToken/Spark-X2.6-1.7B-GGUF", revision = "cdc3d8893fba4ce0687f1b49ce1e18b29cae96d0", fileName = "Spark-X2.6-1.7B-Q4_K_M.gguf", sha256 = "7abd9859c10924be3c583945456fa9b25d0569484876105a7b7376f7938fffb7", byteSize = 1768720512L, license = "apache-2.0", languages = listOf("zh", "en"), tags = listOf(), kind = LocalModelKind.CHAT, modelScopeRepository = "XHToken/Spark-X2.6-1.7B-GGUF"),
        LocalModelEntry(id = "spark-x2.6-4b-gguf", displayName = "讯飞 Spark X2.6 4B", description = "iFlytek Spark X2.6 4B on-device chat and reasoning model, Q4_K_M.", repository = "XHToken/Spark-X2.6-4B-GGUF", revision = "0e8aa39a34063946ce07bbaaff392093b11b6829", fileName = "Spark-X2.6-4B-Q4_K_M.gguf", sha256 = "91cb2811aebb47ac916aa619d27d4cdd7f4143106b7917accb8ead4cd7f5cbd9", byteSize = 3543441312L, license = "apache-2.0", languages = listOf("zh", "en"), tags = listOf(), kind = LocalModelKind.CHAT, modelScopeRepository = "XHToken/Spark-X2.6-4B-GGUF"),
        LocalModelEntry(id = "smollm2-135m-instruct-gguf", displayName = "SmolLM2 135M Instruct", description = "SmolLM2 135M compact English chat model, Q4_K_M.", repository = "bartowski/SmolLM2-135M-Instruct-GGUF", revision = "09816acd5d99df7be770d85ea30822623dab342c", fileName = "SmolLM2-135M-Instruct-Q4_K_M.gguf", sha256 = "2e8040ceae7815abe0dcb3540b9995eaa1fa0d2ca9e797d0a635ae4433c68c2d", byteSize = 105454432L, license = "apache-2.0", languages = listOf("zh", "en"), tags = listOf(), kind = LocalModelKind.CHAT, modelScopeRepository = "bartowski/SmolLM2-135M-Instruct-GGUF"),
        LocalModelEntry(id = "smollm2-360m-instruct-gguf", displayName = "SmolLM2 360M Instruct", description = "SmolLM2 360M compact English chat model, Q4_K_M.", repository = "bartowski/SmolLM2-360M-Instruct-GGUF", revision = "7be6f65f1db715fe5dc5a4634c0d459b4eed42ec", fileName = "SmolLM2-360M-Instruct-Q4_K_M.gguf", sha256 = "2fa3f013dcdd7b99f9b237717fa0b12d75bbb89984cc1274be1471a465bac9c2", byteSize = 270590880L, license = "apache-2.0", languages = listOf("zh", "en"), tags = listOf(), kind = LocalModelKind.CHAT, modelScopeRepository = "bartowski/SmolLM2-360M-Instruct-GGUF"),
        LocalModelEntry(id = "smollm2-1.7b-instruct-gguf", displayName = "SmolLM2 1.7B Instruct", description = "SmolLM2 1.7B compact English chat model, Q4_K_M.", repository = "bartowski/SmolLM2-1.7B-Instruct-GGUF", revision = "1f03464768bfcc0319fc50da8ff5fb20b6417ba2", fileName = "SmolLM2-1.7B-Instruct-Q4_K_M.gguf", sha256 = "77665ea4815999596525c636fbeb56ba8b080b46ae85efef4f0d986a139834d7", byteSize = 1055609824L, license = "apache-2.0", languages = listOf("zh", "en"), tags = listOf(), kind = LocalModelKind.CHAT, modelScopeRepository = "bartowski/SmolLM2-1.7B-Instruct-GGUF"),
        LocalModelEntry(id = "smollm3-3b-gguf", displayName = "SmolLM3 3B", description = "SmolLM3 3B multilingual chat and reasoning model, Q4_K_M.", repository = "ggml-org/SmolLM3-3B-GGUF", revision = "4965cb60b150737b68a0408c36aeefb65078f894", fileName = "SmolLM3-Q4_K_M.gguf", sha256 = "8334b850b7bd46238c16b0c550df2138f0889bf433809008cc17a8b05761863e", byteSize = 1915305312L, license = "apache-2.0", languages = listOf("zh", "en"), tags = listOf(), kind = LocalModelKind.CHAT, modelScopeRepository = "ggml-org/SmolLM3-3B-GGUF"),
        // ModelScope 未镜像 mradermacher 的 GGUF 仓库（实测 404；OpenBMB 官方仓库只有 safetensors），因此没有 ModelScope 源。
        LocalModelEntry(id = "minicpm4-0.5b-gguf", displayName = "MiniCPM4 0.5B", description = "MiniCPM4 0.5B lightweight Chinese and English chat model, Q4_K_M.", repository = "mradermacher/MiniCPM4-0.5B-GGUF", revision = "232b2c20f1350b2dc667684f88c0737d7a070c2f", fileName = "MiniCPM4-0.5B.Q4_K_M.gguf", sha256 = "c77c0e149683e2d29c5537128b7679fa7e3c6205c91021dc11f465b9424ac231", byteSize = 278689216L, license = "apache-2.0", languages = listOf("zh", "en"), tags = listOf(), kind = LocalModelKind.CHAT),
        LocalModelEntry(id = "llama-3.2-1b-instruct-gguf", displayName = "Llama 3.2 1B Instruct", description = "Llama 3.2 1B multilingual instruction model, Q4_K_M.", repository = "bartowski/Llama-3.2-1B-Instruct-GGUF", revision = "067b946cf014b7c697f3654f621d577a3e3afd1c", fileName = "Llama-3.2-1B-Instruct-Q4_K_M.gguf", sha256 = "6f85a640a97cf2bf5b8e764087b1e83da0fdb51d7c9fab7d0fece9385611df83", byteSize = 807694464L, license = "llama3.2", languages = listOf("zh", "en"), tags = listOf(), kind = LocalModelKind.CHAT, modelScopeRepository = "bartowski/Llama-3.2-1B-Instruct-GGUF"),
        LocalModelEntry(id = "llama-3.2-3b-instruct-gguf", displayName = "Llama 3.2 3B Instruct", description = "Llama 3.2 3B multilingual instruction model, Q4_K_M.", repository = "bartowski/Llama-3.2-3B-Instruct-GGUF", revision = "5ab33fa94d1d04e903623ae72c95d1696f09f9e8", fileName = "Llama-3.2-3B-Instruct-Q4_K_M.gguf", sha256 = "6c1a2b41161032677be168d354123594c0e6e67d2b9227c84f296ad037c728ff", byteSize = 2019377696L, license = "llama3.2", languages = listOf("zh", "en"), tags = listOf(), kind = LocalModelKind.CHAT, modelScopeRepository = "bartowski/Llama-3.2-3B-Instruct-GGUF"),
        LocalModelEntry(id = "lfm2.5-1.2b-instruct-gguf", displayName = "LFM2.5 1.2B Instruct", description = "LiquidAI LFM2.5 1.2B compact multilingual instruction model, Q4_K_M.", repository = "LiquidAI/LFM2.5-1.2B-Instruct-GGUF", revision = "8ed288026e23958ad9dfa92d53ed773a8eee7125", fileName = "LFM2.5-1.2B-Instruct-Q4_K_M.gguf", sha256 = "b1b3de114215d9507409a662a501a631095a479a419584e8a2ded6304b19b4f5", byteSize = 730895168L, license = "lfm1.0", languages = listOf("zh", "en"), tags = listOf(), kind = LocalModelKind.CHAT, modelScopeRepository = "LiquidAI/LFM2.5-1.2B-Instruct-GGUF"),
        LocalModelEntry(id = "gemma-3-1b-it-gguf", displayName = "Gemma 3 1B IT", description = "Gemma 3 1B instruction model, Q4_K_M; text-only local inference.", repository = "ggml-org/gemma-3-1b-it-GGUF", revision = "f9c28bcd85737ffc5aef028638d3341d49869c27", fileName = "gemma-3-1b-it-Q4_K_M.gguf", sha256 = "8ccc5cd1f1b3602548715ae25a66ed73fd5dc68a210412eea643eb20eb75a135", byteSize = 806058240L, license = "gemma", languages = listOf("zh", "en"), tags = listOf(), kind = LocalModelKind.CHAT, modelScopeRepository = "ggml-org/gemma-3-1b-it-GGUF"),
        LocalModelEntry(id = "phi-4-mini-instruct-gguf", displayName = "Phi 4 Mini 3.8B Instruct", description = "Microsoft Phi 4 Mini 3.8B multilingual instruction model, Q4_K_M.", repository = "unsloth/Phi-4-mini-instruct-GGUF", revision = "78eb92a46fc37e6b524df991ed9aca9bc6aa7b80", fileName = "Phi-4-mini-instruct-Q4_K_M.gguf", sha256 = "88c00229914083cd112853aab84ed51b87bdf6b9ce42f532d8c85c7c63b1730a", byteSize = 2491874272L, license = "mit", languages = listOf("zh", "en"), tags = listOf(), kind = LocalModelKind.CHAT, modelScopeRepository = "unsloth/Phi-4-mini-instruct-GGUF"),
        LocalModelEntry(id = "qwen3-embedding-0.6b-gguf", displayName = "Qwen3 Embedding 0.6B (llama.cpp)", description = "Qwen3 Embedding 0.6B local embedding model. Qwen3 Embedding 0.6B 本地嵌入模型，使用官方源顺序 hf-mirror → HuggingFace → ModelScope。", repository = "Qwen/Qwen3-Embedding-0.6B-GGUF", revision = "master", fileName = "Qwen3-Embedding-0.6B-Q8_0.gguf", sha256 = "06507c7b42688469c4e7298b0a1e16deff06caf291cf0a5b278c308249c3e439", byteSize = 639150592L, license = "apache-2.0", languages = listOf("zh", "en"), tags = listOf("embedding"), kind = LocalModelKind.EMBEDDING, verified = true, modelScopeRepository = "Qwen/Qwen3-Embedding-0.6B-GGUF", huggingFaceRevision = "main"),
        LocalModelEntry(id = "qwen3.8-27b-gguf", displayName = "Qwen3.8 27B", description = "Qwen3.8 27B reasoning model, UD-Q4_K_M; text-only. Downloads 16.46 GB of weights and needs additional runtime memory; intended for high-memory devices.", repository = "unsloth/Qwen3.8-27B-GGUF", revision = "4ca720788d1e01f1bff70c033e0d0028fd02e502", fileName = "Qwen3.8-27B-UD-Q4_K_M.gguf", sha256 = "322e194ff79741c7baa497c240f677f54b201b0efab44ca8e50f122b39123482", byteSize = 16464440224L, license = "apache-2.0", languages = listOf("zh", "en"), tags = listOf(), kind = LocalModelKind.CHAT, modelScopeRepository = "unsloth/Qwen3.8-27B-GGUF"),
        LocalModelEntry(id = "qwen3-0.6b-gguf", displayName = "Qwen3 0.6B (llama.cpp)", description = "Qwen3 0.6B local chat model; weights remain on this device.", repository = "Qwen/Qwen3-0.6B-GGUF", revision = "23749fefcc72300e3a2ad315e1317431b06b590a", fileName = "Qwen3-0.6B-Q8_0.gguf", sha256 = "9465e63a22add5354d9bb4b99e90117043c7124007664907259bd16d043bb031", byteSize = 639446688L, license = "apache-2.0", languages = listOf("zh", "en"), tags = listOf("llm", "offline"), kind = LocalModelKind.CHAT, modelScopeRepository = "Qwen/Qwen3-0.6B-GGUF"),
    )

    /** 已全部迁移到 [models] 的嵌入模型占位，保留该属性兼容目录页与旧调用方。 */
    val pendingEmbeddingModels: List<LocalModelEntry> = emptyList()

    /** 可下载的本地模型（已核实）。 */
    val downloadable: List<LocalModelEntry> get() = models.filter { it.verified }

    /** 仅展示、不可下载的条目。 */
    val pending: List<LocalModelEntry> get() = pendingEmbeddingModels

    fun find(id: String): LocalModelEntry? = (models + pending).firstOrNull { it.id == id }
}

/** 条目的总安装体积：多文件条目按文件清单累加，单文件条目就是 byteSize。 */
fun LocalModelEntry.totalByteSize(): Long =
    if (files.isEmpty()) byteSize else files.sumOf { it.byteSize }

/** HuggingFace 官方源；无可核实 HF revision 时不提供该源。 */
fun LocalModelEntry.huggingFaceUrl(): String? =
    huggingFaceRevision?.takeIf { it.isNotBlank() }?.let { revision ->
        "https://huggingface.co/$repository/resolve/$revision/$fileName"
    } ?: revision.takeIf { it.length >= 32 }?.let { pinned ->
        "https://huggingface.co/$repository/resolve/$pinned/$fileName"
    }

/** hf-mirror 镜像源，与 HuggingFace 使用同一 HF revision。 */
fun LocalModelEntry.hfMirrorUrl(): String? =
    huggingFaceRevision?.takeIf { it.isNotBlank() }?.let { revision ->
        "https://hf-mirror.com/$repository/resolve/$revision/$fileName"
    } ?: revision.takeIf { it.length >= 32 }?.let { pinned ->
        "https://hf-mirror.com/$repository/resolve/$pinned/$fileName"
    }

/** 魔塔（ModelScope）官方源；仓库与 revision 都用 ModelScope 自己的值，不能用 HF 的 commit SHA。 */
fun LocalModelEntry.modelScopeUrl(): String? {
    val repo = modelScopeRepository ?: return null
    if (modelScopeRevision.isBlank()) return null
    return "https://modelscope.cn/models/$repo/resolve/$modelScopeRevision/$fileName"
}
