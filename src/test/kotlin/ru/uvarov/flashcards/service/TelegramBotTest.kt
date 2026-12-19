package ru.uvarov.flashcards.service

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.atLeast
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import ru.uvarov.flashcards.model.Answer
import ru.uvarov.flashcards.model.Question

private const val OWNER = 42L

class TelegramBotTest {

    private val telegram = mock<TelegramClient>()
    private val quizService = mock<QuizService>()
    private val bot = TelegramBot("token", OWNER, telegram, quizService)

    private val question = Question(
        "утром",
        listOf(
            Answer("вече", "вечер", correct = false),
            Answer("ујутру", "утром", correct = true),
        ),
        dueCount = 7,
    )

    private fun message(chat: Long = OWNER) = mapOf("update_id" to 1, "message" to mapOf("chat" to mapOf("id" to chat)))

    private fun callback(data: String, from: Long = OWNER) = mapOf(
        "update_id" to 2,
        "callback_query" to mapOf(
            "id" to "cb1",
            "from" to mapOf("id" to from),
            "data" to data,
            "message" to mapOf("message_id" to 99),
        ),
    )

    private fun sentCards(): List<Map<String, Any?>> {
        val params = argumentCaptor<Map<String, Any?>>()
        verify(telegram, atLeast(0)).call(eq("sendMessage"), params.capture())
        return params.allValues
    }

    // Просит карточку и возвращает префикс «a:<номер>:» кнопок последней выданной.
    private fun askCard(): String {
        whenever(quizService.getQuestion()).thenReturn(question)
        bot.onUpdate(message())
        val keyboard = (sentCards().last()["reply_markup"] as Map<*, *>)["inline_keyboard"] as List<*>
        val data = (((keyboard.first() as List<*>).single()) as Map<*, *>)["callback_data"] as String
        return data.substringBeforeLast(":") + ":"
    }

    @Test
    fun `onUpdate - message from owner - sends a card with srb buttons and a don't-remember button`() {
        whenever(quizService.getQuestion()).thenReturn(question)

        bot.onUpdate(message())

        val card = sentCards().single()
        assertEquals("🆕  к повторению: 7\n\n<b>утром</b>", card["text"])
        val rows = (card["reply_markup"] as Map<*, *>)["inline_keyboard"] as List<*>
        val texts = rows.map { ((it as List<*>).single() as Map<*, *>)["text"] }
        assertEquals(listOf("вече", "ујутру", "Не помню"), texts)
    }

    @Test
    fun `onUpdate - message from a stranger - does nothing`() {
        bot.onUpdate(message(chat = 7))

        verify(quizService, never()).getQuestion()
        verify(telegram, never()).call(any(), any())
    }

    @Test
    fun `onUpdate - correct button - records a correct answer and asks the next card`() {
        val card = askCard()

        bot.onUpdate(callback(card + "1"))

        verify(quizService).recordAnswer("утром", correct = true, recall = false)
        val params = argumentCaptor<Map<String, Any?>>()
        verify(telegram).call(eq("editMessageText"), params.capture())
        assertEquals("✅ <b>утром</b> = ујутру", params.firstValue["text"])
        assertEquals(99L, params.firstValue["message_id"])
        assertEquals(2, sentCards().size)
    }

    @Test
    fun `onUpdate - wrong button - records a wrong answer and shows the pick`() {
        val card = askCard()

        bot.onUpdate(callback(card + "0"))

        verify(quizService).recordAnswer("утром", correct = false, recall = false)
        val params = argumentCaptor<Map<String, Any?>>()
        verify(telegram).call(eq("editMessageText"), params.capture())
        assertEquals("❌ <b>утром</b> = ујутру\n(ты выбрал: вече)", params.firstValue["text"])
    }

    @Test
    fun `onUpdate - don't-remember button - records a wrong answer`() {
        val card = askCard()

        bot.onUpdate(callback(card + "x"))

        verify(quizService).recordAnswer("утром", correct = false, recall = false)
        val params = argumentCaptor<Map<String, Any?>>()
        verify(telegram).call(eq("editMessageText"), params.capture())
        assertEquals("❓ <b>утром</b> = ујутру", params.firstValue["text"])
    }

    @Test
    fun `onUpdate - second tap on the same card - counts only the first and asks nothing new`() {
        val card = askCard()
        bot.onUpdate(callback(card + "1"))

        bot.onUpdate(callback(card + "0"))

        verify(quizService, times(1)).recordAnswer(any(), any(), any())
        val params = argumentCaptor<Map<String, Any?>>()
        verify(telegram, times(2)).call(eq("answerCallbackQuery"), params.capture())
        assertEquals("Уже отвечено", params.secondValue["text"])
        assertEquals(2, sentCards().size)
    }

    @Test
    fun `onUpdate - tap on a card of a previous run - strips its buttons and sends a fresh card without recording`() {
        whenever(quizService.getQuestion()).thenReturn(question)

        bot.onUpdate(callback("a:1:1"))

        verify(quizService, never()).recordAnswer(any(), any(), any())
        val answer = argumentCaptor<Map<String, Any?>>()
        verify(telegram).call(eq("answerCallbackQuery"), answer.capture())
        assertEquals("Карточка устарела, держи новую", answer.firstValue["text"])
        val strip = argumentCaptor<Map<String, Any?>>()
        verify(telegram).call(eq("editMessageReplyMarkup"), strip.capture())
        assertEquals(99L, strip.firstValue["message_id"])
        assertEquals(1, sentCards().size)
    }

    @Test
    fun `onUpdate - callback from a stranger - does nothing`() {
        bot.onUpdate(callback("a:1:1", from = 7))

        verify(quizService, never()).recordAnswer(any(), any(), any())
        verify(telegram, never()).call(any(), any())
    }

    @Test
    fun `onUpdate - word with markup characters - is escaped in the card`() {
        whenever(quizService.getQuestion()).thenReturn(question.copy(word = "a<b & c"))

        bot.onUpdate(message())

        assertTrue((sentCards().single()["text"] as String).contains("<b>a&lt;b &amp; c</b>"))
    }
}
