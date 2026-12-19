package ru.uvarov.flashcards

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication
import org.springframework.context.annotation.Bean
import java.time.Clock

@SpringBootApplication
class FlashcardsApplication {

    // «Сегодня» для расписания показов; в тестах подменяется фиксированными часами.
    @Bean
    fun clock(): Clock = Clock.systemDefaultZone()
}

fun main(args: Array<String>) {
    runApplication<FlashcardsApplication>(*args)
}
