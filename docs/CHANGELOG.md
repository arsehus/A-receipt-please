# CHANGELOG — A receipt, please

Записываются только фактические изменения.

## 2026-12-17 — Этап 1 (подготовка)

### Git
* Создана ветка `feature/a-receipt-please` от `main` (`5ad5f6f`); создан локальный тег `original-v0.1`.

### Добавлено
* `CLAUDE.md` — постоянные правила работы над проектом.
* `docs/MASTER_SPEC.md` — копия спецификации из файлов проекта.
* `docs/IMPLEMENTATION_STATUS.md` — таблица этапов, результаты базовых проверок, аудит `pom.xml` и кода, расхождения с MASTER_SPEC, ограничения.
* `docs/DB_MIGRATIONS.md` — предложение версионированных миграций SQLite (не реализовано).
* `docs/CHANGELOG.md` — этот файл.

### Не изменялось
* Исходный код (`src/`), `pom.xml`, `README.md`, `.gitignore`, `banker.db`, ресурсы.

### Результаты проверок (без изменений кода)
* `mvn clean package` — BUILD FAILURE: нет доступа к `repo.maven.apache.org` в среде проверки.
* `javac --release 17 -Xlint:all` — успешно (JavaFX 11, sqlite-jdbc 3.44.1.0; не версии из `pom.xml`), 3 предупреждения `[this-escape]`.
* Тестов в проекте нет. GUI и JAR не запускались.

## 2026-12-17 — Этап 2 (рабочий стол, окна, «О игре», пауза)

### Изменено
* Название «A receipt, please»: `Main` (заголовок окна), приветствие, «О игре», `pom.xml` (`<name>`, `artifactId`), заголовок `README.md`.
* `style.css` полностью переписан: тема Frutiger Aero (светлая и ночная), читаемый основной шрифт, Press Start 2P только для заголовков, глянцевые кнопки, заголовки окон, панель задач, прокрутка.
* `DesktopView`: слои (рабочий стол → окна → затемнение паузы → панель задач → «Пуск» → системные окна → подсказки → диалоги), иконки с источником анимации, иконка «Статистика» с замком, меню «Пуск» (Настройки, О игре, Пауза/Продолжить, Новая игра, Выход), новая пауза, фильтр клавиш на паузе, «Отмена» в «Новой игре» возвращает прежнее состояние.
* `PixelWindow`: окно не перехватывает клики во время закрытия, анимации короче; кнопка закрытия «×».
* `DialogOverlay`: защита от двойного срабатывания, необязательная шапка (заставка).
* `AboutWindow`: переписан (одна область прокрутки, читаемый текст, длительность дня берётся из `GameEngine.DAY_SECONDS`).
* `GameEngine`: свойство `completedDays` (сбрасывается в «Новой игре»), метод `isClockRunning()`. Расчёты и баланс не менялись.
* `PixelArt`: иконки `STATS` и `LOCK`. Размеры inline-шрифтов в `KeysWindow`, `MessengerWindow`, `RequestsWindow` подогнаны под новый шрифт.
* `README.md`: строка про паузу. `docs/screenshots/*.png` пересняты.

### Добавлено
* `ui/Assets.java` (необязательные PNG из `assets/`), `ui/ControlIcons.java` (Pause/Play без текста), `ui/StatsWindow.java` (заготовка).
* `assets/assets.properties` (шаблон), `docs/ASSETS_INVENTORY.md`, `docs/UI_SMOKE_CHECK.md`.
* `src/test/java/kz/iitu/banker/UiSmokeCheck.java` — ручная автоматическая проверка интерфейса (60 проверок).

### Удалено
* Модальное окно паузы по центру (кнопки «Продолжить»/«Настройки») и текстовая кнопка «ПАУЗА».

### Результаты проверок
* `javac --release 17 -Xlint:all`: успешно (JavaFX 11, sqlite-jdbc 3.44.1).
* `UiSmokeCheck` под Xvfb + openbox: 60 из 60 PASS.
* Не выполнялось: `mvn clean package`, сборка на JavaFX 21, запуск на Windows, подключение реальных PNG пользователя.

## 2026-12-18 — Этап 2 (продолжение): присланные иконки и заставка

### Git
* Влит `origin/main` (пользователь добавил `icon.png`, `images for banker/`, `wallpaper/`, `.vscode/settings.json`); код Этапа 2 в нём совпадал с веткой, конфликтов не было.

### Изменено
* Файлы перенесены через `git mv` с прежними именами: `icon.png` -> `assets/icon.png`; `images for banker/*` -> `assets/icons/*`. Папка `wallpaper/` не трогалась.
* `assets/assets.properties`: прописаны `splash`, `icon.requests`, `icon.stats`, `icon.messenger`, `icon.controls`, `icon.start`.
* `ui/Assets.java`: при показе иконки обрезаются пустые поля (одиночные пиксели игнорируются), у непрозрачных иконок светлый фон по краям делается прозрачным (файл не меняется), неподдерживаемое системой имя файла не роняет игру.
* `DesktopView`: иконка «ПУСК» 24 px, заставка в приветствии до 540×280 с сохранением пропорций.
* `docs/ASSETS_INVENTORY.md` переписан по реальным файлам; `docs/UI_SMOKE_CHECK.md` дополнен.

### Результаты проверок
* `UiSmokeCheck` (Xvfb + openbox, JavaFX 11, `LC_ALL=C.UTF-8`, с папкой `assets/`): 60 из 60 PASS; снимок: заставка и пять иконок отображаются корректно.
* Загрузчик в локали `C` (без UTF-8): имя с кириллицей отклоняется с предупреждением, исключения нет (иконка возвращается как отсутствующая).
* Проверка воспроизведения музыки через JavaFX `Media`: **не удалась** — в песочнице нет аудиоподсистемы (плеер не создаётся даже для MP3). Не выполнялось: `mvn clean package`, Windows.

## 2026-12-18 — Этап 3 (поток заявок)

Проект и формулы зафиксированы до внедрения: `docs/STAGE3_DESIGN.md`.

### Изменено
* `GameEngine`: очередь, выбор клиента и таймер появления заменены одной активной заявкой (`activeProperty`); следующая заявка генерируется после решения (just-in-time) параллельно анимации штампа; фоновый поток `db-writer` для работы с SQLite; ожидающие кредиты в памяти; архивация незавершённой заявки в конце дня; события репутации пишутся в БД; `flush()`/`shutdown()`; обработчик ошибок БД.
* День: `DAY_SECONDS` 600 -> 360, тик 1 с -> 600 мс (1 тик = 1 игровая минута), всё в `GameConfig`.
* `ClientGenerator`: скрытая правда клиента (`ClientTruth`) при генерации; существующий кредит клиента (платёж виден в выписке); суммарная нагрузка «чистых» клиентов ≤ 45 % дохода.
* `RuleBook`: `violationsDetailed` (номера нарушенных приказов).
* `Database`: версионированные миграции, `transaction()`, `schemaVersion()`, `resetGame` чистит новые таблицы; все DAO потокобезопасны (замок на `Database`), `ClientDao`/`LoanDao`/`ParamDao`/`SettingsDao` переписаны под замок и транзакции.
* UI: `RequestsWindow` без панели очереди, номер заявки, штамп «ОДОБРЕНО/ОТКАЗАНО», затухание карточки; `DesktopView` (активная заявка, итоги дня, сообщение об ошибке БД); `AboutWindow` и приветствие (длительность дня и «без очереди»); `Main` (понятное сообщение при ошибке открытия БД, дождаться записи при выходе); `style.css` (штампы, без стилей очереди).
* `ChatScript`: событие `QUEUE_LEFT` -> `UNFINISHED`, убраны упоминания «очереди» в репликах. `KeyAction`: удалено `NEXT`. `Difficulty`: удалено `spawnInterval`. `DaySummary.notServed` -> `unfinished`.
* `README.md`, `docs/DB_MIGRATIONS.md`, `docs/IMPLEMENTATION_STATUS.md`, `UiSmokeCheck` (под новый поток заявок).

### Добавлено
* `logic/GameConfig`, `ReputationRules`, `RiskModel`, `Violation`, `DecisionEvent`; `model/ClientTruth`, `RiskCategory`; `db/Migrations`, `ApplicationDao`.
* Таблицы `schema_migrations`, `application`, `reputation_event`, столбец `loan.application_id` (миграция v2; перед миграцией создаётся `banker.db.bak-v1`).
* `src/test/java/kz/iitu/banker/Stage3Checks.java`, `docs/STAGE3_DESIGN.md`, `docs/STAGE3_CHECKS.md`.

### Удалено
* Очередь клиентов (`queue`, `QUEUE_MAX`, `selected`, карточки очереди), клавиша «Следующий клиент», случайные интервалы появления клиентов.
* Удаление данных завершённой заявки без архива: теперь снимок сохраняется в `application`.

### Результаты проверок
* `javac -Xlint:all`: успешно, предупреждения прежние.
* `Stage3Checks`: 68 из 68 PASS. `UiSmokeCheck`: 62 из 62 PASS.
* Не выполнялось: `mvn clean package`, сборка на JavaFX 21, запуск на Windows.

## 2026-12-20 — Этап 4 (первый день: обучение)

Ветка `feature/stage4` (от `main`). Подробности — `docs/STAGE4_DESIGN.md`.

### Добавлено
* `ui/Tutorial`: интерактивное обучение (8 шагов, рамка-подсветка, стрелка, затемнение, подпись, «Пропустить обучение»); статус `tutorial.done` в `setting`.
* Окно «Добро пожаловать» (только первый запуск, флаг `welcome.seen`); короткая заставка «НАЧАТЬ СМЕНУ» при следующих запусках.
* Пункт «Обучение» в меню «ПУСК» (повторное прохождение, с подтверждением).
* `GameEngine.holdClock/isClockHeld`: остановка часов на время обучения без паузы интерфейса.
* `RequestsWindow`: блокировка кнопок решения на время чтения подсказок, якоря для подсветки, закрытая кнопка «Выписка (со 2-го дня)», строки «Доход (со слов клиента)» и «Платёж = N% дохода» на дне 1.
* `ClientGenerator.generate(day, stops, forceBad)`, `Difficulty.isTutorialDay/declaredIncomeShown/TUTORIAL_*`: понятные заявки дня 1 (первая надёжная, вторая опасная, платёж ≤33% / ≥55% дохода, без «закредитованных» состояний).
* `DaySummary.dangerApproved/goodDenied`; итоги смены: верные решения, ошибки по видам, что открылось, что будет завтра; подсказка «Открыта «Статистика»».
* `DialogOverlay`: подзаголовки (строка, начинающаяся с «# »); стили обучения в `style.css`.
* `src/test/java/kz/iitu/banker/Stage4Checks.java`, `docs/STAGE4_DESIGN.md`, `docs/STAGE4_CHECKS.md`.

### Изменено
* `DocumentKind.STATEMENT`: открытие с 1-го дня перенесено на 2-й (MASTER_SPEC). Текст приказа №1: «40% дохода клиента» (без слов «по выписке»); расчёт верного решения не менялся.
* `UiSmokeCheck`: заранее отмечает приветствие и обучение пройденными.
* `README.md`, `docs/IMPLEMENTATION_STATUS.md`.

### Результаты проверок
* `Stage4Checks`: 60 из 60 PASS. `Stage3Checks`: 68 из 68 PASS. `UiSmokeCheck`: 62 из 62 PASS (headless, JavaFX 11).
* Не выполнялось: `mvn clean package` (нет доступа к Maven Central), сборка на JavaFX 21, JAR, запуск на Windows.
