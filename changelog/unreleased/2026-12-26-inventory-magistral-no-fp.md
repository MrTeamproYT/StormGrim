# Inventory: точечное закрытие магистральных дыр без FP

Дата: 2026-12-26

## Закрыто без изменения легит-порогов

1. **🅰 PONG-блок всех `CLICK_WINDOW`:** `closeTransaction` перенесён из полей ~37 чеков в единый `player.inventoryCloseTransaction` (`InventoryCheck.activeCloseTransaction()`), блокировка теперь прерывает обработку (`return`) до логики чека, а не только отменяет пакет; `closePacketsToSkip` общий.
2. **🅱 сброс `buffer` клиентским `CLOSE_WINDOW`:** `InventoryD` больше не обнуляет `buffer`/`openMoveTicks`/`wasInventoryOpen` при обычномfake-close — только при отсутствии `inventoryCycleSuspicious(now)`.
3. **🅲 инверсия порядка listener'ов:** `PacketPlayerWindow` поднят с `LOWEST` до `LOW` и зарегистрирован до `CheckManagerListener` — чеки видят актуальное состояние окна в том же пакете.

## FP-безопасность
- Пороги `isConfirmedFakeCloseCycle` (>=3 clickClose + >=2 reopen), `canResetInventoryActivity`, `slowedMovementExempt`, `MultiActionsC` (1200 мс / `!onGround || !lastOnGround`) **откачены к исходным** — легит-амнистии не ослаблены.
- Таймаут принудительного снятия `inventoryCloseTransaction` не вводился (FP при пинге >3 с).

## Изменённые файлы
| Файл | Изменение |
|---|---|
| `player/GrimPlayer.java` | `inventoryCloseTransaction` + `inventoryCloseTransactionSentAt` |
| `checks/type/InventoryCheck.java` | `activeCloseTransaction()`, единый close-гейт с `return` |
| `checks/impl/inventory/InventoryD.java` | не сбрасывать buffer при подозрительном close-цикле |
| 8 `*Chek` / `MultiActions*` | `closeTransaction` → `activeCloseTransaction()` |
| `events/packets/PacketPlayerWindow.java` | `LOWEST` → `LOW` |

## Проверка
- `:bukkit:shadowJar -x test` — BUILD SUCCESSFUL.
