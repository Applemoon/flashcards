package ru.uvarov.flashcards.controller

import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.model
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.view
import ru.uvarov.flashcards.model.Answer
import ru.uvarov.flashcards.model.DictionaryLine
import ru.uvarov.flashcards.model.Question
import ru.uvarov.flashcards.service.AnswerChecker
import ru.uvarov.flashcards.service.FileService
import ru.uvarov.flashcards.service.QuizService

@WebMvcTest(controllers = [QuizController::class, GlobalExceptionHandler::class])
class QuizControllerTest {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @MockitoBean
    private lateinit var quizService: QuizService

    @MockitoBean
    private lateinit var fileService: FileService

    @Test
    fun `GET quiz - returns quiz view with question in model`() {
        val question = Question("утром", listOf(Answer("ујутру", "утром", correct = true)))
        whenever(quizService.getQuestion()).thenReturn(question)

        mockMvc.perform(get("/quiz"))
            .andExpect(status().isOk)
            .andExpect(view().name("quiz"))
            .andExpect(model().attribute("question", question))
            .andExpect(model().attribute("mode", "quiz"))
    }

    @Test
    fun `GET root - returns quiz view without separate menu`() {
        val question = Question("утром", listOf(Answer("ујутру", "утром", correct = true)))
        whenever(quizService.getQuestion()).thenReturn(question)

        mockMvc.perform(get("/"))
            .andExpect(status().isOk)
            .andExpect(view().name("quiz"))
            .andExpect(model().attribute("question", question))
    }

    @Test
    fun `GET type - returns quiz view with type mode`() {
        val question = Question("утром", listOf(Answer("ујутру", "утром", correct = true)))
        whenever(quizService.getQuestion()).thenReturn(question)

        mockMvc.perform(get("/type"))
            .andExpect(status().isOk)
            .andExpect(view().name("quiz"))
            .andExpect(model().attribute("mode", "type"))
            .andExpect(model().attribute("question", question))
    }

    @Test
    fun `GET unknown trainer mode - returns 404`() {
        mockMvc.perform(get("/typing"))
            .andExpect(status().isNotFound)
    }

    @Test
    fun `GET question - returns question as json`() {
        val question = Question("утром", listOf(Answer("ујутру", "утром", correct = true)), retry = true)
        whenever(quizService.getQuestion()).thenReturn(question)

        mockMvc.perform(get("/question"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.word").value("утром"))
            .andExpect(jsonPath("$.retry").value(true))
            .andExpect(jsonPath("$.answersList[0].word").value("ујутру"))
            .andExpect(jsonPath("$.answersList[0].translate").value("утром"))
            .andExpect(jsonPath("$.answersList[0].correct").value(true))
    }

    @Test
    fun `GET words - returns words view with dictionary lines and count`() {
        val lines = listOf(
            DictionaryLine.Heading("Категория"),
            DictionaryLine.Word("утром", "ујутру", 0),
        )
        whenever(quizService.getDictionaryLines()).thenReturn(lines)
        whenever(fileService.wordPairs).thenReturn(mapOf("утром" to "ујутру"))

        mockMvc.perform(get("/words"))
            .andExpect(status().isOk)
            .andExpect(view().name("words"))
            .andExpect(model().attribute("dictionaryLines", lines))
            .andExpect(model().attribute("wordCount", 1))
    }

    @Test
    fun `DELETE word - calls service and returns 204`() {
        mockMvc.perform(delete("/word").param("word", "утром"))
            .andExpect(status().isNoContent)

        verify(fileService).deleteWord("утром")
    }

    @Test
    fun `PUT word - calls service with all params and returns 204`() {
        mockMvc.perform(
            put("/word")
                .param("oldRu", "утром")
                .param("newRu", "утречко")
                .param("newSrb", "ујутру")
        ).andExpect(status().isNoContent)

        verify(fileService).updateWord("утром", "утречко", "ујутру")
    }

    @Test
    fun `POST word - calls service and returns 204`() {
        mockMvc.perform(
            post("/word")
                .param("newRu", "новое")
                .param("newSrb", "ново")
        ).andExpect(status().isNoContent)

        verify(fileService).addWord("новое", "ново")
    }

    @Test
    fun `POST answer - correct flag is parsed and forwarded to service`() {
        mockMvc.perform(
            post("/answer")
                .param("word", "утром")
                .param("correct", "true")
        ).andExpect(status().isNoContent)

        verify(quizService).recordAnswer("утром", true, false)
    }

    @Test
    fun `POST answer - correct false - forwarded as false`() {
        mockMvc.perform(
            post("/answer")
                .param("word", "утром")
                .param("correct", "false")
        ).andExpect(status().isNoContent)

        verify(quizService).recordAnswer("утром", false, false)
    }

    @Test
    fun `POST typed - forwards input and returns verdict as json`() {
        whenever(quizService.checkTyped("черепаха", "kornjaca")).thenReturn(AnswerChecker.Verdict.ACCENT)

        mockMvc.perform(
            post("/typed")
                .param("word", "черепаха")
                .param("input", "kornjaca")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$").value("ACCENT"))
    }

    @Test
    fun `POST typed - no input param - checked as blank`() {
        whenever(quizService.checkTyped("черепаха", "")).thenReturn(AnswerChecker.Verdict.WRONG)

        mockMvc.perform(post("/typed").param("word", "черепаха"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$").value("WRONG"))
    }

    @Test
    fun `POST answer - recall flag - forwarded to service`() {
        mockMvc.perform(
            post("/answer")
                .param("word", "утром")
                .param("correct", "true")
                .param("recall", "true")
        ).andExpect(status().isNoContent)

        verify(quizService).recordAnswer("утром", true, true)
    }

    @Test
    fun `DELETE word - service throws IllegalArgumentException - returns 400 with message`() {
        whenever(fileService.deleteWord(any())).thenThrow(IllegalArgumentException("Unknown word: foo"))

        mockMvc.perform(delete("/word").param("word", "foo"))
            .andExpect(status().isBadRequest)
            .andExpect(content().string("Unknown word: foo"))
    }

    @Test
    fun `POST word - duplicate key from service - returns 400`() {
        whenever(fileService.addWord(eq("утром"), any()))
            .thenThrow(IllegalArgumentException("Duplicate Russian key: утром"))

        mockMvc.perform(
            post("/word").param("newRu", "утром").param("newSrb", "x")
        )
            .andExpect(status().isBadRequest)
            .andExpect(content().string("Duplicate Russian key: утром"))
    }
}
