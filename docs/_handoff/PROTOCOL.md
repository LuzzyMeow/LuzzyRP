# 模型交接协议（docs/_handoff/PROTOCOL.md）

本目录是 DeepSeek（Lead Engineer）与 GPT Astra（Technical Architect）之间的机器可读交接区。

## 规则
- 唯一交接目录：`docs/_handoff/<TASK_ID>/`。TASK_ID 形如 `YYYYMMDD-<short-task>`。
- 轮次文件：
  - `01_plan.md`（DeepSeek）：计划 + 讨论议题 + REVIEW_INDEX。
  - `02_review_rNN.md`（Astra）：审查意见。
  - `03_response_rNN.md`（DeepSeek）：逐条回应。
  - `04_decision.md`（双方结论，DeepSeek 整理、Astra 确认）。
  - `05_execution.md`（DeepSeek）：真实执行记录。
  - `06_acceptance.md`（Astra）：独立验收。
- 状态枚举：DRAFT / READY_FOR_REVIEW / CHANGES_REQUIRED / NEEDS_EVIDENCE / APPROVED / IN_PROGRESS / EXECUTION_COMPLETE / ACCEPTED / BLOCKED / REJECTED / SUPERSEDED。
- 每份文件须含：task_id、author、recipient、status、round、project_revision、updated_at。
- 不覆盖历史轮次；每次实质变更新增版本。
- 用户（HUMAN OPERATOR）负责在 DeepSeek 与 Astra 之间人工路由文件；模型之间不假设自动送达。

## 路由方式（给用户）
生成 `01_plan.md` 后，请将该任务目录或文件交给 Astra，要求其“按 REVIEW_INDEX 做架构审查并输出 02_review_r01.md”。