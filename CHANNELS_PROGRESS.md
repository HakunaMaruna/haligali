# Voice Redesign Progress

## Stage 1
- Tap-to-record flow, preview, cleanup.
- Patch for ChatKitChatActivity and MessageAdapter uploaded.
- Workflow applies patch before build.

## Stage 2
- Fixed missing `ic_stop` drawable and AAPT dimension units.
- GitHub Actions build #538 completed successfully.
- APK (alice): https://github.com/HakunaMaruna/haligali/releases/download/apk-latest/app-alice-debug.apk
- APK (bob): https://github.com/HakunaMaruna/haligali/releases/download/apk-latest/app-bob-debug.apk

## 2026-12-09 — Визуальный редактор форматирования (Rich text)

- Старые кнопки вставки HTML-тегов удалены (`insertFormatTag`, `wireCaptionFormat`, `bindFormatBar`, панели `formatBar` в трёх layout).
- Добавлены `ui/RichText.java`, `ui/RichEditText.java`, `ui/RichTextPanel.java` и общая панель `composer_format_panel.xml`.
- Поле ввода заменино на `RichEditText`; отправка, подпись и описание канала сериализуются в безопасный HTML (`RichText.toHtml`), черновики хранят HTML.
- `MessageAdapter` показывает спойлер и раскрывает его по нажатию; превью чатов и ответов используют `RichText.toPlain`.
- Локальная сборка `./gradlew :app:assembleDebug` — BUILD SUCCESSFUL.

## 2026-12-09 — Меню выделения и память выделения

- `RichEditText` теперь хранит последнее непустое выделение (`savedStart`/`savedEnd`).
- В системное меню выделения добавлены пункты стилей: Ж, К, Ч, З, моно, код, спойлер, цитата, ссылка, сброс.
- Пункт меню и кнопка панели применяют стиль к сохранённому диапазону, даже если фокус ушёл из поля.
- `RichText.toggle`, `applyLink`, `clearFormatting` принимают диапазон явно.
- Пункты меню выделения подписаны словами: «Жирный», «Курсив», «Подчёркнутый», «Зачёркнутый», «Моно», «Код», «Спойлер», «Цитата», «Ссылка», «Сброс».

## 2026-12-09 — Кнопки панели без фокуса

- Все кнопки `composer_format_panel.xml` (`formatToggle`, `fmtBold`…`fmtPlain`) получили `android:focusable="false"`.
- Нажатие на стиль больше не забирает фокус у поля ввода: выделение остаётся видимым, стиль применяется к нему.

## 2026-12-09 — Вид блока «Цитата»

- `RichText.Quote` теперь рисует серую скруглённую подложку внутри пузыря и разноцветную полосу слева (мятный → синий → фиолетовый) вместо синей полосы Android.
- Подложка полупрозрачная, поэтому читается и в светлой, и в тёмной теме, и в своих, и в чужих пузырях.
- `MessageAdapter.formatBody` заменяет стандартный `QuoteSpan` на `RichText.Quote`, поэтому все цитаты в сообщениях выглядят одинаково.
- Описание канала в шапке чата показывает цитаты через `RichText.fromHtml`, тем же видом.

## 2026-12-09 — Полосы под ссылкой внутри цитаты

- Соседние строки цитаты больше не перекрываются: подложка рисуется по одной строке встык, скругляются только внешние углы.
- Полупрозрачная подложка больше не даёт тёмных полос на стыках строк (было видно как «слои» под ссылкой).
- Цветная полоса слева рисуется тем же путём и остаётся непрерывной.

## 2026-12-09 — Пульс вместо синего выделения

- Синяя обводка играющего голосового пузыря (`bg_active_stroke`) удалена, файл drawable удалён.
- Играющий голосовой пузырь теперь пульсирует: масштаб 1 → 1.015 и прозрачность 1 → 0.7, цикл 700 мс.
- Выбранные сообщения (одиночный и множественный выбор) тоже пульсируют; синяя заливка строки `0x226C5CE7` убрана.
- Пульс отменяется при переиспользовании строки, чтобы анимация не оставалась на чужих сообщениях.
