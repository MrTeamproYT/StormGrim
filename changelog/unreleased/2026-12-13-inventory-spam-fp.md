# 2026-12-13 - InventoryAB burst FP guard and sustained packet-spam window

- **Затронуто:** inventory / packet spam
- **Причина:** `InventoryAB` мог срабатывать на серию click/close пакетов, пришедших одним сетевым burst'ом (`dt=47ms`, `speed=0.214`, `buf=3.00`). `Packet (Spam)` кикал уже на первом секундном окне с `cancelled=101/s` при `threshold=100`.
- **FP-риск:** снижен; реальные детекты не отключены.
- **Проверка:** `.\gradlew.bat :common:compileJava` — успешно; целевая сборка jar проверяется отдельно.

## InventoryAB

- Порог серии поднят с `buffer > 2.0` до `buffer > 4.0`: теперь нужно больше повторных пар «клик → быстрый close» подряд.
- Добавлено требование, чтобы серия длилась хотя бы `MIN_STREAK_SPAN_MS = 200ms`, и сбрасывалась при паузе больше `MAX_STREAK_GAP_MS = 2000ms`. Это отсекает ложные срабатывания на пакеты, обработанные в одном тике/бурсте.
- В verbose добавлен `span=...ms`, чтобы было видно реальную длительность серии.
- Одиночный быстрый close по-прежнему не наказывается; синтетические/fake close, push/KB и прочие неопределённости учитываются как раньше.

## Packet (Spam)

- Добавлено устойчивое окно `PACKET_SPAM_WINDOW_MS = 2000ms`: превышение `packet-spam-threshold` должно продолжаться примерно два секундных интервала, а не один.
- Если превышение было только в одном окне (например, лаг-спайк), alert/kick не выполняется. Серия сбрасывается после `PACKET_SPAM_RESET_MS = 3000ms` без новых превышений.
- В verbose добавлен `window=2s`; имя проверки, ключи конфига и поведение `packet-spam-kick`/`packet-spam-alert` не изменены.

## Файлы

| Файл | Что изменено |
|---|---|
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryAB.java` | Увеличен порог серии, добавлено требование минимальной длительности серии и сброс по паузе; `span` в verbose. |
| `common/src/main/java/ac/grim/grimac/player/GrimPlayer.java` | `Packet (Spam)` требует sustained-окно 2с; состояние окна сбрасывается при reload; `window=2s` в verbose/логе. |
| `changelog/unreleased/2026-12-13-inventory-spam-fp.md` | Этот changelog. |
