package ru.uvarov.flashcards

import org.junit.jupiter.api.Test
import org.springframework.boot.test.context.SpringBootTest

// Токен бота перекрыт пустым: иначе тест, найдя настоящий telegram/.env, опрашивал бы живой Telegram.
@SpringBootTest(properties = ["telegram.bot-token="])
class FlashcardsApplicationTests {

    @Test
    fun contextLoads() {
    }
}
