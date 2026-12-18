# 2026-12-13 - Inventory window hardening + BadPacketsAG

- **Область:** inventory/packet checks
- **Риск:** низкий; существующие проверки не ослабляются, новые обращения к окнам только отсекают заведомо чужие/закрытые окна
- **FP-риск:** низкий; для только что закрытых контейнеров есть ping-зависимое окно 1–5 секунд, для 1.7/Bedrock/spectator/смерти/телепорта — исключения
- **Проверка:** `.\gradlew.bat :common:compileJava :bukkit:shadowJar -x test` — успешно

## Что изменено

- `CompensatedInventory` теперь сразу запоминает `serverOpenWindowID` из `OPEN_WINDOW`/`OPEN_HORSE_WINDOW` и очищает его при серверном `CLOSE_WINDOW`. Это позволяет проверкам распознавать клик по только что открытому окну, даже если транзакция ещё не подтверждена.
- Добавлены общие `isContainerWindow`, `isPlayerInventoryWindow`, `isKnownWindow`, `isRecentlyClosedWindow`, `isFakeClose`. Клик по недавно закрытому контейнеру принимается 1–5 секунд в зависимости от ping, чтобы не ловить пакет, отправленный до получения `CLOSE_WINDOW`.
- Фейковое закрытие чужого окна больше не сбрасывает состояние инвентаря. Закрытие собственного инвентаря (`window 0`) остаётся допустимым, в том числе после серверного закрытия.
- Все затронутые inventory-проверки переведены на общие хелперы. Для movement-проверок порог поднят до `0.05`, где это было безопасно, и учитывается известный ввод клиента.
- `InventoryS` больше не исключает `SWAP`/`PICKUP_ALL`; `QUICK_CRAFT` по-прежнему исключён.
- `InventoryAB` ищет быстрый close в окне до 150 мс вместо 15 мс, чтобы не требовать нереальной точности и при этом не терять паттерн.
- `BadPacketsAG` — новая experimental-проверка клика по окну, которое сервер не открывал. Она не отменяет пакеты, имеет буфер `> 2.0`, сбрасывается на смерть/join/телепорт и исключает 1.7, spectator и Bedrock.

## Файлы

| Файл | Что изменилось |
|---|---|
| `common/src/main/java/ac/grim/grimac/checks/impl/badpackets/BadPacketsAG.java` | Новый packet-check: валидирует `CLICK_WINDOW` по известным/недавно закрытым окнам, буфер `> 2.0`, без отмены пакетов. |
| `common/src/main/java/ac/grim/grimac/utils/latency/CompensatedInventory.java` | `serverOpenWindowID`, `lastClosedWindowID`, ping-зависимое окно недавнего закрытия, `isFakeClose`, публичный `closeActiveInventory()`. |
| `common/src/main/java/ac/grim/grimac/checks/type/InventoryCheck.java` | Общие хелперы `isContainerWindow`, `isPlayerInventoryWindow`, `isKnownWindow`, `isRealClose`. |
| `common/src/main/java/ac/grim/grimac/events/packets/PacketPlayerWindow.java` | Фейковые закрытия отбрасываются через `isFakeClose`; реальное закрытие сбрасывает состояние инвентаря. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/ChestStealer.java` | Считает только клики по реально открытому контейнеру, фейковые закрытия игнорируются. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryAA.java` | Клик по известному окну, общий recent-interaction, movement-порог `0.05`. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryAB.java` | Клик по известному окну, реальное закрытие, movement-порог `0.05`, окно быстрого close до 150 мс. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryD.java` | Фейковые закрытия не завершают окно инвентаря. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryH.java` | Клик во сне проверяется только для известного окна. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryN.java` | Фейковые закрытия не сбрасывают состояние прыжка с инвентарём. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryP.java` | Разделение player/container окон через общие хелперы; состояние сбрасывается только реальным закрытием. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryPatternA.java` | Клики по неизвестным окнам не попадают в паттерн, общий recent-interaction. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryS.java` | Клик по известному окну; `SWAP`/`PICKUP_ALL` учитываются, `QUICK_CRAFT` исключён. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryT.java` | Реальное закрытие и общая классификация player/container окон. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryU.java` | Реальное закрытие, известное окно, movement-порог `0.05` и учёт известного ввода. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryV.java` | Реальное закрытие, известное окно, movement-порог `0.05` и учёт известного ввода. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryY.java` | Клик по известному окну, закрытие только реального окна. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryZ.java` | Клик после атаки считается только для реально открытого контейнера. |
| `common/src/main/java/ac/grim/grimac/checks/impl/multiactions/MultiActionsC.java` | Клик в движении проверяется только для известного окна. |
| `common/src/main/java/ac/grim/grimac/checks/impl/multiactions/MultiActionsD.java` | Закрытие в движении проверяется только для реального окна. |
| `common/src/main/java/ac/grim/grimac/manager/CheckManager.java` | Регистрация `BadPacketsAG`. |
| `common/src/main/resources/checks/en.yml` | Добавлен `BadPacketsAG` (`enabled: true`, experimental). |
| `common/src/main/resources/checks/ru.yml` | Добавлен `BadPacketsAG` (`enabled: true`, experimental). |
| `common/src/main/resources/checks/de.yml` | Добавлен `BadPacketsAG` (`enabled: true`, experimental). |
| `common/src/main/resources/checks/es.yml` | Добавлен `BadPacketsAG` (`enabled: true`, experimental). |
| `common/src/main/resources/checks/fr.yml` | Добавлен `BadPacketsAG` (`enabled: true`, experimental). |
| `common/src/main/resources/checks/it.yml` | Добавлен `BadPacketsAG` (`enabled: true`, experimental). |
| `common/src/main/resources/checks/ja.yml` | Добавлен `BadPacketsAG` (`enabled: true`, experimental). |
| `common/src/main/resources/checks/nl.yml` | Добавлен `BadPacketsAG` (`enabled: true`, experimental). |
| `common/src/main/resources/checks/pl.yml` | Добавлен `BadPacketsAG` (`enabled: true`, experimental). |
| `common/src/main/resources/checks/pt.yml` | Добавлен `BadPacketsAG` (`enabled: true`, experimental). |
| `common/src/main/resources/checks/ro.yml` | Добавлен `BadPacketsAG` (`enabled: true`, experimental). |
| `common/src/main/resources/checks/tr.yml` | Добавлен `BadPacketsAG` (`enabled: true`, experimental). |
| `common/src/main/resources/checks/zh.yml` | Добавлен `BadPacketsAG` (`enabled: true`, experimental). |
| `changelog/unreleased/2026-12-13-inventory-window-hardening.md` | Эта запись. |
