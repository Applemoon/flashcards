package ru.uvarov.flashcards.service

import org.springframework.beans.factory.annotation.Value
import org.springframework.core.ParameterizedTypeReference
import org.springframework.http.client.SimpleClientHttpRequestFactory
import org.springframework.stereotype.Service
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import java.time.Duration

class TelegramException(message: String) : RuntimeException(message)

// Один вызов Bot API. Токен сидит в URL, а сообщения исключений RestClient этот URL повторяют,
// поэтому токен вырезается здесь, до того как ошибка попадёт в лог или в чат.
// Повторов нет: отправка, не получившая ответа, могла дойти, а второй вызов её задвоил бы.
@Service
class TelegramClient(
    @Value("\${telegram.bot-token}") private val token: String,
    @Value("\${telegram.api-url}") apiUrl: String,
) {

    private val http = RestClient.builder()
        .baseUrl("$apiUrl/bot$token/")
        .requestFactory(
            SimpleClientHttpRequestFactory().apply {
                setConnectTimeout(CONNECT_TIMEOUT)
                setReadTimeout(READ_TIMEOUT)
            },
        )
        .build()

    // Возвращает поле result ответа; null-значения в параметрах не уходят.
    fun call(method: String, params: Map<String, Any?> = emptyMap()): Any? {
        val response = try {
            http.post()
                .uri(method)
                .body(params.filterValues { it != null })
                .retrieve()
                .body(object : ParameterizedTypeReference<Map<String, Any?>>() {})
        } catch (e: RestClientException) {
            throw TelegramException("$method: ${e.message?.replace(token, "<token>")}")
        }
        if (response?.get("ok") != true) {
            throw TelegramException("$method: ${response?.get("description") ?: "no answer"}")
        }
        return response["result"]
    }

    private companion object {
        // Больше, чем long poll `getUpdates` (30 с), иначе пустой опрос оборвётся таймаутом.
        val CONNECT_TIMEOUT: Duration = Duration.ofSeconds(10)
        val READ_TIMEOUT: Duration = Duration.ofSeconds(45)
    }
}
