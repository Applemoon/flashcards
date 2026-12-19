package ru.uvarov.flashcards.service

import jakarta.annotation.PreDestroy
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Service
import ru.uvarov.flashcards.model.Question

// Квиз с вариантами в Telegram: тот же QuizService, что у веба, без HTTP-прыжка. Обслуживает только
// ownerChat. Любое сообщение от владельца (в том числе /start) просит следующую карточку.
// Без токена или чата владельца бот не стартует.
@Service
class TelegramBot(
    @Value("\${telegram.bot-token}") private val token: String,
    @Value("\${telegram.owner-chat}") private val ownerChat: Long,
    private val telegram: TelegramClient,
    private val quizService: QuizService,
) {

    // Вопросы без ответа: первый клик по карточке — единственный, что засчитывается. Трогает только поток опроса.
    private val open = LinkedHashMap<Int, Question>()

    // Номера карточек стартуют со времени запуска: после рестарта кнопки карточек прошлого процесса
    // не совпадут с номерами новых и не засчитаются на чужое слово.
    private val startId = (System.currentTimeMillis() / 1000).toInt()
    private var nextId = startId

    @Volatile
    private var running = true

    @EventListener(ApplicationReadyEvent::class)
    fun start() {
        if (token.isBlank() || ownerChat == 0L) {
            log.info("Telegram bot is off: no token or owner chat")
            return
        }
        Thread(::poll, "telegram-bot").apply { isDaemon = true }.start()
    }

    @PreDestroy
    fun stop() {
        running = false
    }

    fun onUpdate(update: Map<*, *>) {
        val callback = update["callback_query"] as? Map<*, *>
        if (callback != null) {
            if (callback.child("from")?.long("id") == ownerChat) onCallback(callback)
            return
        }
        val message = update["message"] as? Map<*, *>
        if (message?.child("chat")?.long("id") == ownerChat) ask()
    }

    private fun poll() {
        var offset: Long? = null
        while (running) {
            val updates = try {
                telegram.call(
                    "getUpdates",
                    mapOf("offset" to offset, "timeout" to POLL_TIMEOUT, "allowed_updates" to listOf("message", "callback_query")),
                ) as? List<*> ?: emptyList<Any?>()
            } catch (e: TelegramException) {
                log.warn("Telegram: {}", e.message)
                Thread.sleep(RETRY_DELAY)
                continue
            }
            for (update in updates.filterIsInstance<Map<*, *>>()) {
                offset = update.long("update_id")?.plus(1)
                try {
                    onUpdate(update)
                } catch (e: Exception) { // приложение лежит или карточка сломалась: сказать и продолжить опрос
                    log.warn("Telegram update failed", e)
                    tell("⚠️ ${escape(e.message ?: e.javaClass.simpleName)}")
                }
            }
        }
    }

    private fun ask() {
        val question = quizService.getQuestion()
        val id = nextId++
        open[id] = question
        while (open.size > MAX_OPEN) open.remove(open.keys.first())
        val head = if (question.retry) "🔁 Повтор" else "🆕"
        tell(
            "$head  к повторению: ${question.dueCount}\n\n<b>${escape(question.word)}</b>",
            keyboard(id, question),
        )
    }

    private fun onCallback(callback: Map<*, *>) {
        val (_, id, choice) = (callback["data"] as String).split(":")
        val callbackId = callback["id"]
        val messageId = callback.child("message")?.long("message_id")
        val question = open.remove(id.toInt())
        if (question == null) {
            // Карточка из прошлого запуска: убрать мёртвые кнопки и сразу выдать новую, чтобы не упереться в тупик.
            // Иначе это повторный тап по уже отвеченной.
            val stale = id.toInt() < startId
            val notice = if (stale) "Карточка устарела, держи новую" else "Уже отвечено"
            telegram.call("answerCallbackQuery", mapOf("callback_query_id" to callbackId, "text" to notice))
            if (stale) {
                telegram.call(
                    "editMessageReplyMarkup",
                    mapOf("chat_id" to ownerChat, "message_id" to messageId, "reply_markup" to NO_KEYBOARD),
                )
                ask()
            }
            return
        }
        val (correct, text) = verdict(question, choice)
        quizService.recordAnswer(question.word, correct, recall = false)
        telegram.call("answerCallbackQuery", mapOf("callback_query_id" to callbackId))
        telegram.call(
            "editMessageText",
            mapOf(
                "chat_id" to ownerChat,
                "message_id" to messageId,
                "text" to text,
                "parse_mode" to "HTML",
                "reply_markup" to NO_KEYBOARD,
            ),
        )
        ask()
    }

    private fun tell(text: String, keyboard: List<List<Map<String, String>>>? = null) {
        try {
            telegram.call(
                "sendMessage",
                mapOf(
                    "chat_id" to ownerChat,
                    "text" to text,
                    "parse_mode" to "HTML",
                    "reply_markup" to keyboard?.let { mapOf("inline_keyboard" to it) },
                ),
            )
        } catch (e: TelegramException) {
            log.warn("Telegram: {}", e.message)
        }
    }

    private fun keyboard(id: Int, question: Question): List<List<Map<String, String>>> =
        question.answersList.mapIndexed { i, answer -> listOf(button(answer.srb, "a:$id:$i")) } +
            listOf(listOf(button("Не помню", "a:$id:x")))

    private fun button(text: String, data: String) = mapOf("text" to text, "callback_data" to data)

    private fun verdict(question: Question, choice: String): Pair<Boolean, String> {
        val word = escape(question.word)
        val right = escape(question.answersList.first { it.correct }.srb)
        if (choice == "x") return false to "❓ <b>$word</b> = $right"
        val picked = question.answersList[choice.toInt()]
        return if (picked.correct) {
            true to "✅ <b>$word</b> = $right"
        } else {
            false to "❌ <b>$word</b> = $right\n(ты выбрал: ${escape(picked.srb)})"
        }
    }

    private fun escape(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    private fun Map<*, *>.child(key: String) = this[key] as? Map<*, *>

    private fun Map<*, *>.long(key: String) = (this[key] as? Number)?.toLong()

    private companion object {
        val log = LoggerFactory.getLogger(TelegramBot::class.java)
        const val MAX_OPEN = 20 // вопросов без ответа держим в памяти
        const val POLL_TIMEOUT = 30 // секунд, long poll у Telegram
        const val RETRY_DELAY = 5_000L // мс до нового опроса после сбоя
        val NO_KEYBOARD = mapOf("inline_keyboard" to emptyList<Any>())
    }
}
