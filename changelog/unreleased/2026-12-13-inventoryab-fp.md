# 2026-12-13 - InventoryAB false-positive fix

- **Область:** inventory checks
- **Риск:** низкий; проверка остаётся включённой, но больше не считает один клик как серию закрытий и не ловит обычное закрытие через 88–149 мс
- **FP-риск:** низкий; synthetic-close от `closeInventory()` игнорируется, окно быстрого закрытия снижено до 50 мс
- **Проверка:** `.\gradlew.bat :bukkit:shadowJar -x test` — успешно

## Что исправлено

- `closeInventory()` отправляет синтетический клиентский `CLOSE_WINDOW` для мгновенного обновления состояния. Раньше этот же пакет повторно попадал в `InventoryAB`, вызывал новый флаг, снова `closeInventory()` и так далее — в логе это выглядело как `x1…x20` за одну секунду.
- Синтетическое закрытие теперь помечается флагом в `CompensatedInventory`; `InventoryAB` его пропускает.
- Один `CLICK_WINDOW` теперь может дать только один сэмпл `InventoryAB`. Повторные `CLOSE_WINDOW` в сетевом burst не накапливают буфер.
- Окно «быстрое закрытие после клика» уменьшено с `150 мс` до `50 мс`: обычное закрытие инвентаря через `88–149 мс` больше не считается нарушением.
- Обычное закрытие (или закрытие без свежего клика) полностью сбрасывает буфер, поэтому одиночное быстрое закрытие не суммируется со старыми сэмплами.
- После флага буфер сбрасывается в `0`, а `lastMovingClickAt` очищается. Для следующего флага нужны три новых независимых клик-закрытия.

## Файлы

| Файл | Что изменилось |
|---|---|
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryAB.java` | Синтетические закрытия игнорируются, окно `50 мс`, один клик = один сэмпл, сброс буфера/клика после флага. |
| `common/src/main/java/ac/grim/grimac/checks/type/InventoryCheck.java` | `closingInventory` guard, маркировка synthetic-close вокруг `receivePacket`, защита от рекурсивного `closeInventory()`. |
| `common/src/main/java/ac/grim/grimac/utils/latency/CompensatedInventory.java` | Флаг `syntheticClose` и методы `isSyntheticClose()` / `setSyntheticClose()`. |
| `changelog/unreleased/2026-12-13-inventoryab-fp.md` | Эта запись. |
