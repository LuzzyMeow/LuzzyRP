package me.rerere.rikkahub.data.model

import kotlin.uuid.Uuid

/** 删除某个角色时可以一并清理的绑定：只被这一张卡引用、删卡后就没有归属的世界书与 UI 脚本。 */
data class OrphanedBindings(
    val lorebookIds: Set<Uuid> = emptySet(),
    val uiScriptIds: Set<Uuid> = emptySet(),
) {
    val isEmpty: Boolean get() = lorebookIds.isEmpty() && uiScriptIds.isEmpty()
}

/** 是否只被单个角色绑定；用于删除角色时询问是否一并清理。 */
fun isBoundToOnly(
    bindingId: Uuid,
    target: Assistant,
    others: List<Assistant>,
    bindingsOf: (Assistant) -> Set<Uuid>,
): Boolean = bindingId in bindingsOf(target) && others.none { bindingId in bindingsOf(it) }

fun findOrphanedBindings(
    target: Assistant,
    others: List<Assistant>,
): OrphanedBindings {
    val otherLorebooks = others.flatMapTo(HashSet()) { it.lorebookIds }
    val otherScripts = others.flatMapTo(HashSet()) { it.uiScriptIds }
    return OrphanedBindings(
        lorebookIds = target.lorebookIds - otherLorebooks,
        uiScriptIds = target.uiScriptIds - otherScripts,
    )
}
