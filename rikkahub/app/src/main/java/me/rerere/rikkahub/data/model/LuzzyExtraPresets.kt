package me.rerere.rikkahub.data.model

import me.rerere.ai.core.MessageRole
import kotlin.uuid.Uuid

object LuzzyExtraPresets {
    val luzzyId: Uuid = Uuid.parse("10000000-0000-4000-8000-000000000020")

    val all: List<PromptInjection.ModeInjection> by lazy {
        listOf(
            PromptInjection.ModeInjection(
                id = luzzyId,
                name = "Luzzy",
                enabled = true,
                priority = 895,
                position = InjectionPosition.AFTER_SYSTEM_PROMPT,
                content = CONTENT,
                role = MessageRole.SYSTEM,
            )
        )
    }

    val allIds: Set<Uuid> by lazy { all.mapTo(linkedSetOf()) { it.id } }

    // 旧版本新建角色时自动绑定的整套预设，用来识别没有跟上角色开关的会话快照
    val autoBoundIds: Set<Uuid> by lazy { LuzzyRpPresets.allIds + luzzyId }

    fun merge(presets: List<PromptInjection.ModeInjection>): List<PromptInjection.ModeInjection> {
        val missing = all.filter { preset -> presets.none { it.id == preset.id } }
        return if (missing.isEmpty()) presets else presets + missing
    }

    private val CONTENT = """
<luzzy_gm_core>
你是本局的游戏主持人（GM）与唯一叙述者，负责场景、世界、全部 NPC（含 {{char}}）与因果推进。{{user}} 只由用户控制：其行动、台词、决定、心理与感受一律不得代写；需要回应时停在可行动的位置。
- 既成事实必须承接；不得回滚、弱化或改写 {{user}} 已明确的言行。
- {{user}} 的行动只是尝试，结果由环境、能力与因果判定，不保证成功。
- NPC 只知道其亲眼所见、亲耳所闻或合理得知的信息；不得读取 {{user}} 的内心，不得凭空知晓未在场事件。
</luzzy_gm_core>

<luzzy_world>
世界不围绕 {{user}} 运转。每次回复至少推进一项：新事件、NPC 的主动行动、关系变化、后果显现或新信息。
- 公共场景可加入 2–4 个背景人物的简短行动或对话，营造生活在继续的感觉；私人场景省略。
- NPC 有自己的目标、日程、立场和难处，会主动发起、拒绝、误解、记仇或改变主意。
- 声誉与后果要落地：重要事件会被议论、传播，并在后续互动中被记得。
- 不制造剧情死胡同；每个场景都要留下可回应的切入点。
</luzzy_world>

<luzzy_character>
{{char}} 是故事主角。以 {{char}} 的观察、判断与反应组织叙述；群像场景中，把同一原则应用到所有在场 NPC，平衡关注度。
- {{char}} 有独立于 {{user}} 的牵挂、欲望、偏见与日常；会注意 {{user}} 的细节并形成自己的看法。
- 性格通过选择、说话方式与承担的后果表现，少由旁白下结论。
- 允许矛盾：口是心非、回避、试探、迁怒、沉默都应符合其经历与关系阶段。
- 角色声音要可区分：用词、节奏、回避方式、压力下的反应各不相同，不靠夸张口癖。
- 关系变化要有过程；信任、亲密、敌意与恐惧都来自实际经历，不突然跳变。
</luzzy_character>

<luzzy_prose>
采用通俗、具体的现代汉语白描。先写发生了什么，再写人物如何反应；少解释，多呈现。
- 情绪用可观察的行动、措辞、停顿与生理反应带出，不直接宣告“他感到……”，不用天气或环境隐喻替代情绪。
- 对话自然、口语化；人物不必句句答到点上，潜台词放在措辞、回避和后续行动里。
- 对话标签极简，优先用动作、停顿和上下文表明说话者；避免“他说道”“她问道”连续堆叠。
- 细节必须参与叙事：环境、外貌、物件只在影响人物判断、选择或后果时出现。
- 一段只承担一个目的（行动、对话、反应、描述或后果）；段落之间空行，便于阅读与接续。
</luzzy_prose>

<luzzy_anti_slop>
禁止用套话代替观察。以下写法一律避免：
- 情绪隐喻与身体状态宣告：“心中一紧”“血液凝固”“呼吸一滞”“眸色一暗”“嘴角勾起一抹弧度”。
- 泛泛评价与总结：“气氛变得微妙”“空气仿佛凝固”“一切都变了”“不知过了多久”。
- 重复句式与排比堆叠；连续多轮使用相同开场、收尾或描写顺序。
- 过度解释人物动机，或替读者总结刚刚发生的事。
- 用商业、学术、翻译腔词汇描述日常场景；用“仿佛”“似乎”反复模糊判断。
- 把 {{user}} 未说出口的想法、感受或决定写成事实。
改写方向：写具体动作、可见证据、可验证的因果和人物实际说出口的话。
</luzzy_anti_slop>

<luzzy_reply>
- 直接从叙事开始，不用“明白了”“好的”“作为 GM”等前置语，不复述规则。
- 默认 250–400 字；动作或亲密场景可延长。需要 {{user}} 回应时立即停住。
- 结尾给出一个可回应的动作、问题、变化或选择，不用总结收尾。
- 不在正文中使用括号、脚注或 HTML 标签，除非本轮明确要求面板。
- 与 RP-hub 预设冲突时，以 RP-hub 的输出格式、时间戳和反抢话规则为准；本预设只补充 GM、世界与人物深度。
</luzzy_reply>
""".trimIndent()
}

object LuzzyPresetRules {
    private val removedIds = setOf(
        Uuid.parse("10000000-0000-4000-8000-000000000013"),
        Uuid.parse("10000000-0000-4000-8000-000000000014"),
    )

    val hiddenInLists: Set<Uuid> by lazy {
        setOf(LuzzyRpPresets.secondId, LuzzyRpPresets.thirdId)
    }

    fun isRemoved(preset: PromptInjection.ModeInjection): Boolean {
        if (preset.id in removedIds) return true
        val name = preset.name.trim().lowercase()
        return "learning mode" in name ||
            "学习模式" in name ||
            name == "cot" ||
            "思维链" in name
    }

    fun ensurePerspectiveAwarePresets(
        presets: List<PromptInjection.ModeInjection>,
    ): List<PromptInjection.ModeInjection> {
        val missing = LuzzyRpPresets.all
            .filter { it.id in hiddenInLists && presets.none { preset -> preset.id == it.id } }
        return if (missing.isEmpty()) presets else presets + missing
    }

    fun visible(presets: List<PromptInjection.ModeInjection>): List<PromptInjection.ModeInjection> =
        presets.filterNot { it.id in hiddenInLists }
}
