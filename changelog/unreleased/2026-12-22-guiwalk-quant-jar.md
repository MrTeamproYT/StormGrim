# GuiWalk v2: новые режимы Quant-Other / Quant-HolyWorld / JAR

Дата: 2026-12-22

## Что нового в чите

`GuiWalk.java` обновлён (22.12 01:05): добавлены режимы `Quant-Other`, `Quant-HolyWorld`, `JAR` помимо старых SpookyTime/Funtime/Spacetime/Advanced/ReallyWorld.

- **Quant-Other**: буфер до 24 `ClickSlotC2SPacket` (`QUANT_MAX_QUEUED_CLICKS`), при этом **глушатся server-side пакеты**: `InventoryS2CPacket`, `ScreenHandlerSlotUpdateS2CPacket`, `OpenScreenS2CPacket`. Клиент не получает подтверждения открытия окна, но продолжает слать movement + пачку кликов.
- **Quant-HolyWorld**: `quantHolyMoveBypass` — движение через move keys при открытом GUI.
- **JAR**: ring-буфер 8 (`JAR_RING_SIZE`), replay по одному с `JAR_HOLD_LIMIT=4` тика и `JAR_CLOSE_DELAY=2`; перехват `ClickSlotC2SPacket` и подавление server-side `ScreenHandlerSlotUpdate`/`OpenScreen`.

## Что исправлено

`InventoryS` (closed-gui-burst) — две дыры, из-за которых Quant/JAR не детектились:
1. Убрано требование `isKnownWindow(windowId)`: Quant подавляет `OpenScreen`/`SlotUpdate`, поэтому window id может быть ненулевым, но сервером не зарегистрированным. Теперь принимается любой `windowId >= 0` при закрытом GUI.
2. `guiClosed` больше не требует `openWindowID == 0` (client-side). Используются только server-authoritative признаки: `!hasInventoryOpen && serverOpenWindowID == 0`. Client-side `openWindowID` при подавленных пакетах недостоверен.

## FP-защита

- Пачка 3+ кликов при закрытом сервером GUI по-прежнему обязательна.
- `moved-before-close` усиливает сигнал, но не заменяет порог.
- QUICK_CRAFT drag по-прежнему исключён.

## Изменённые файлы

| Файл | Изменение |
|---|---|
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryS.java` | guiClosed по server-authoritative state; любой windowId>=0 в burst |

## Проверка

- `:common:compileJava --offline` — BUILD SUCCESSFUL.
- Живой тест с Quant/JAR режимами не проводился.
