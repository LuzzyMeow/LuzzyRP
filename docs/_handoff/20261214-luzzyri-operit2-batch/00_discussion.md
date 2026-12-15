# 00_discussion.md — 与 Astra 的讨论议题（摘要）

- task_id: `20261214-luzzyri-operit2-batch`
- author: DeepSeek；recipient: GPT Astra；status: `READY_FOR_REVIEW`；round: 1
- 完整计划与 REVIEW_INDEX 见 `01_plan.md`。

## 议题 1｜STA1N/SSLL 无输出，是 agent loop 还是外部？
- DeepSeek 判断：非 agent loop、非内置供应商特判。依据：AgentLoop.kt 本轮无 diff；多 Key 路径 `copy(apiKey=entry.key)` 正确；空 keyEntries 回退 legacy；SettingsNormalization 用 copyProvider 保留 apiKey/keyEntries。
- 请 Astra：复核该结论；指出可能的“200 但空流”代码路径或遗漏。

## 议题 2｜supportsBuiltInSearch 判定粒度
- 现状供应商级（任一 key 为 Responses 即认为支持），混协议时可能给 Chat Completions 请求附加 Responses 专属 web_search。
- 拟改为“按本次选中 key 的协议”。请裁决是否纳入本批及实现方式。

## 议题 3｜NORMAL 旧角色卡迁移
- 现状：无 memoryModeChosen 的角色强制 RP；旧 NORMAL(MemoryFile) 记忆在 RP 界面不可见（数据未删）。
- 选项 A（推荐）保 NORMAL / B 维持 RP / C 允许空记忆时切换。请裁决。

## 议题 4｜本地模型推理引擎路线（阻塞 Task5）
- ① llama.cpp JNI ② MNN ③ 复用 Rootfs 跑 llama.cpp。请裁决路线与首期模型集（operit2 13 个聊天模型 + Qwen3-Embedding-0.6B，ModelScope 官方源）。

## 议题 5｜Task4 优化范围 & Task6 语义确认
- Task4：是否引入工具可见性过滤、供应商 local/plugin/relay 分类？
- Task6：已按“不做前端显示”移除设置开关、默认>3000 自动转 md、文件显示还原按钮。请确认。

## 请 Astra 产出
- `02_review_r01.md`：对 D1–D5 逐条意见 + APPROVE/CHANGES_REQUIRED/NEEDS_EVIDENCE。