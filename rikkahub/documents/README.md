# documents

本目录保存 LuzzyRP 的上游参考与测试资料，不参与 APK 构建。

## 内容

- `rikkahub/`：`https://github.com/rikkahub/rikkahub` 在 `c08d720036857445038249220a9168009e3160a0` 的完整克隆，作为只读上游基线。该目录被根 `.gitignore` 忽略，不提交。
- `Milian.png`：酒馆 v3 PNG 角色卡回归样本。包含 `ccv3` 数据、角色头像、描述、初始消息，以及 `세계관`、`어머니 필모그래피` 两项世界书条目（插入顺序 100、始终激活）。

## 恢复上游克隆

    git clone https://github.com/rikkahub/rikkahub.git documents/rikkahub
    git -C documents/rikkahub checkout c08d720036857445038249220a9168009e3160a0

不要在 `documents/rikkahub` 中开发或提交 LuzzyRP 改动；根工程才是 `rikkahub` 分支的工作副本。
