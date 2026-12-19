#!/bin/bash
# Сборка и запуск приложения одним процессом; его вызывает launchd-агент `flashcards`.
# Пути в application.yaml относительные, поэтому cwd — корень репо.
# Запускается копия jar: перезапись работающего jar (ручной bootJar) ломала бы подгрузку классов.
cd "$(dirname "$0")" || exit 1
export JAVA_HOME="$HOME/.sdkman/candidates/java/current"
./gradlew bootJar --no-daemon -q || exit 1
cp build/libs/flashcards-0.0.1-SNAPSHOT.jar build/flashcards-run.jar || exit 1
exec "$JAVA_HOME/bin/java" -jar build/flashcards-run.jar
