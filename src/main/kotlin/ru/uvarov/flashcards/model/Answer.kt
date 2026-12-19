package ru.uvarov.flashcards.model

import java.util.Objects

data class Answer(
    val srb: String,
    val ru: String,
    val correct: Boolean,
) {
    // equals/hashCode игнорируют correct: дедупликация в QuizService.fill
    // должна считать «правильный» и «случайно совпавший» одним и тем же ответом.
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Answer) return false
        return srb == other.srb && ru == other.ru
    }

    override fun hashCode(): Int = Objects.hash(srb, ru)
}
