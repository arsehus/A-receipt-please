# Автоматическая проверка интерфейса (`UiSmokeCheck`)

Не JUnit: обычный запуск `src/test/java/kz/iitu/banker/UiSmokeCheck.java`. Он собирает тот же рабочий стол, что и `Main`,
но на временной базе (`/tmp/smoke-ui.db`, не `banker.db`), и настоящей мышью-роботом (`javafx.scene.robot.Robot`)
проверяет: название, открытие/закрытие окон, паузу, блокировки, возобновление, конец дня, масштабирование.
Снимки экрана складываются в `/tmp/smoke-shots`. В конце печатает PASS/FAIL и завершается кодом 0 или 1.

## Запуск на Linux (как проверялось)

```bash
sudo apt install xvfb openbox imagemagick   # openbox нужен: без оконного менеджера Robot не кликает
xvfb-run -a -s "-screen 0 1700x1000x24" bash -c 'openbox & sleep 1; \
  java -Dprism.order=sw --module-path <javafx-jars> --add-modules javafx.controls \
  -cp target/classes:target/test-classes:<sqlite-jdbc.jar> kz.iitu.banker.UiSmokeCheck'
```

## Запуск на Windows

Нужен обычный экран (не удалённая сессия без дисплея). После `mvn clean package`:
`java --module-path <папка с javafx> --add-modules javafx.controls -cp "target\classes;target\test-classes;<sqlite-jdbc.jar>" kz.iitu.banker.UiSmokeCheck`
(снимки используют команду `import` из ImageMagick; без неё проверки идут, а снимки не создаются).

Тест занимает около двух минут: он ждёт реальных клиентов и реальных тиков часов.

## Нюансы

* Запускайте из папки, где лежит `assets/` (или передайте `-Dreceipt.assets=<путь>`), иначе будут показаны встроенные иконки.
* На Linux задайте UTF-8 локаль (`LC_ALL=C.UTF-8`): иначе имена файлов с кириллицей из `assets/` не откроются, и игра покажет запасные иконки.
