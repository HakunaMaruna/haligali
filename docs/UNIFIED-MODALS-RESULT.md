# Unified Modals — результат

## Основной экран: контекстное меню сообщения
- `msg_context_menu.xml`: переработано в Telegram-стиль: информационный заголовок (`menuStatusLine`) со статусом и временем, тонкий разделитель, основная карточка действий, отдельная нижняя карточка быстрых действий (`quickReply/quickCopy/quickForward/quickDelete`).
- `ChatKitChatActivity.showMessageActions(Msg, View)`: меню теперь открывается рядом с сообщением (через `ModalUi.showAnchored`), с flip вверх при нехватке места, scrim ~45%, haptic, анимация scale+fade. Проводка всех действий сохранена; добавлены быстрые действия.
- `MessageAdapter`: передаёт anchor-view в `onMessageAction`.
- Статус-строка формируется через `ModalUi.statusLine` (исходящие: прочитано/доставлено/отправлено; входящие: получено).

## Общие компоненты и токены
- `ui/modal/ModalUi.java`: `dp`, `menuWidthPx` (60–65% ширины), `styleCard`, `showAnchored`, `showCentered`, `dimBehind`, `haptic`, `statusLine`.
- `ui/modal/AppDialogs.java`: единый builder для AlertDialog.
- Токены: `hg_menu_radius`, `hg_menu_row_h`, `hg_menu_icon`, `hg_menu_pad_h`, `hg_menu_icon_gap`, `hg_menu_elevation`, `hg_scrim`.
- Drawables: `bg_app_modal`, `bg_app_bottom_sheet`, `bg_bottom_sheet_handle`; анимации `hg_popup_enter/exit`.

## Мигрированные окна
- `delete_msg_menu.xml` + `confirmDeleteMessage`: единый стиль карточки, danger-цвет для удаления для всех.
- `attach_menu.xml`, `dialog_send_photo.xml`, `dialog_list_menu.xml`, `chat_context_menu.xml`, `new_chat_menu.xml`: токены отступов/радиусов/высот строк/иконок.
- AlertDialog-ы (`SettingsActivity`, `PetSettingsActivity`, `ChannelSettingsActivity`, `ShareActivity`, `ChatKitChatActivity`): `AppDialogs.builder`.
- `PetCardDialog`: bottom sheet с верхними скруглениями, фон/обводка/ручка.

## Поведение
- Закрытие по тапу вне, Back, анимация scale 0.9→1 + fade 150–200 мс.
- Ripple/подсветка на пунктах, haptic при открытии.
- Проверка тёмной/светлой темы через существующие `values`/`values-night` токены; фирменные цвета и обводки сохранены.

## Примечания
- Скриншоты в среде не генерировались; проверка через GitHub Actions `build-apk`.
- Реакции/плагины не добавлялись (Вариант A).