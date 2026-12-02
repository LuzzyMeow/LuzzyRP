package me.rerere.rikkahub.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class NarrativePerspective {
    @SerialName("second_person")
    SECOND_PERSON,

    @SerialName("third_person")
    THIRD_PERSON,
}
