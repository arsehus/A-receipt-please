# STAGE4_CHECKS — как проверить Этап 4

`src/test/java/kz/iitu/banker/Stage4Checks.java` (не JUnit): одна программа, четыре сценария, использует временные базы в `/tmp/stage4`,
файл `banker.db` не трогает. Нужны Xvfb, оконный менеджер (openbox) и ImageMagick (`import`) для снимков.

```bash
# сборка (JavaFX 11 и sqlite-jdbc из apt; на машине с Maven можно взять jar-ы из ~/.m2)
javac -encoding UTF-8 --release 17 -cp "$FX/javafx.base.jar:$FX/javafx.graphics.jar:$FX/javafx.controls.jar:sqlite-jdbc.jar" -d out/main $(find src/main -name '*.java')
cp -r src/main/resources/* out/main/
javac -encoding UTF-8 --release 17 -cp "<то же>:out/main" -d out/test $(find src/test -name '*.java')

# запуск (из корня репозитория, чтобы нашлась папка assets/)
xvfb-run -a -s "-screen 0 1700x1000x24" bash -c 'openbox & sleep 1; java -Dprism.order=sw -Dstage4.dir=/tmp/stage4 \
  --module-path "$FX/javafx.base.jar:$FX/javafx.graphics.jar:$FX/javafx.controls.jar" --add-modules javafx.controls \
  -cp out/main:out/test:sqlite-jdbc.jar:slf4j-api.jar kz.iitu.banker.Stage4Checks'
```
Код выхода 0 — все проверки пройдены. Снимки шагов — `/tmp/stage4/shots`.

## Что проверяется (60 пунктов)

| Группа | Пункты |
|--------|--------|
| A. Генератор дня 1 (300 клиентов) | принудительно надёжный/опасный; платёж ≤33% / ≥55% дохода; нет «закредитованных» состояний; только приказ №1; выписка с 2-го дня; текст разбора учебного решения (верные и ошибочные) |
| B. Первый запуск и весь день 1 | приветствие и его размер; кнопки; статистика закрыта; часы остановлены на время обучения (это не пауза); все 8 шагов настоящими кликами; блокировка решений до шага 4; закрытая «Выписка»; нет лупы; разбор решений; пауза во время обучения; завершение и сохранение `tutorial.done`; часы и решения после обучения; итоги дня 1 и их размер; открытие статистики; день 2; выписка активна; записи в таблице `application` |
| C. Повторный запуск (новая сессия на той же БД) | заставка вместо приветствия; обучения нет; настройки сохранились; «Пуск → Обучение»: отмена и повторный запуск; пропуск |
| D. Пропуск при первом запуске | пропуск на шаге 2; решения доступны сразу; повторный запуск без обучения |

## Что не проверялось

Maven (`mvn clean package`), JavaFX 21, JAR, запуск на Windows, реальная игра руками (проверена мышью-роботом под Xvfb).
