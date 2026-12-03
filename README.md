# Flashcards

A browser-based trainer for learning Serbian vocabulary from Russian. You can pick an answer, type the translation, or practise with flashcards. The app uses FSRS to schedule reviews.

![A vocabulary question in Flashcards](screenshots/quiz.png)

## Run locally

Requires JDK 21. From the repository root, run:

```sh
./gradlew bootRun
```

Open [http://localhost:8080](http://localhost:8080). The app comes with a word list in Russian and Serbian.

## Tests

```sh
./gradlew test
```

[The FSRS tests](src/test/kotlin/ru/uvarov/flashcards/service/FsrsTest.kt) include a reference sequence checked against py-fsrs.
