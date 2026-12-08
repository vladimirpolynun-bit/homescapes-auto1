#!/bin/sh
# Проверки логики на компьютере: python не нужен, нужна только Java 17+.
# Использование: ./run_tests.sh /путь/к/папке/со/скриншотами
set -e
OUT=$(mktemp -d)
javac -d "$OUT" app/src/main/java/com/homebot/core/*.java tools/*.java
java -cp "$OUT" MoveSimTest
[ -n "$1" ] && java -cp "$OUT" VisionTest "$1" "$OUT" && java -cp "$OUT" BrainTest "$1"
