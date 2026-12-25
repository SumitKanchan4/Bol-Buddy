package com.bolbuddy.core.domain

/**
 * What a planned lesson is about, and in the same words what was practised: a times table, or a chapter.
 */
data class PlanTarget(
    val topicId: Long? = null,
    /** The name of a [StudyQuestionType] or [POEM], to do only that in the chapter. `null` means everything. */
    val kind: String? = null,
    val tableNumber: Int? = null,
) {
    /** One practice is enough: the plan is there to start the child, not to judge how much was done. */
    fun isDoneBy(practised: PlanTarget): Boolean =
        topicId == practised.topicId && tableNumber == practised.tableNumber && (kind == null || kind == practised.kind)

    companion object {
        const val POEM = "POEM"
    }
}
