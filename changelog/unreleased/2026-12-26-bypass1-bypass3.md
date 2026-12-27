# BYPASS-1 / BYPASS-3: мастер-обход Inventory

Дата: 2026-12-26

## BYPASS-1 — `GrimPlayer.isConfirmedFakeCloseCycle` / `canResetInventoryActivity`
- Пороги `>=3 clickClose && >=2 reopen` снижены до `>=2 && >=1` (при pending container close — `>=1 && >=1`): один подтверждённый быстрый цикл уже держит подозрительный контекст, а не только 3-й подряд.
- `canResetInventoryActivity()` теперь отказывает в сбросе эпизода при `rapidInventoryClickCloseCount >= 2 || rapidInventoryReopenCount >= 2` — убрано «до 20 сбросов/мин»,permитящих обнулять `inventoryActivityStart`/`inventorySession`.

## BYPASS-3 — `InventoryCheck.slowedMovementExempt`
- Исключение при `isSlowedByUsingItem()` теперь не действует, если `inventoryCycleSuspicious(now) == true` — еда/щит не дают иммунитет при подтверждённом fake-close цикле.

## Изменённые файлы
| Файл | Изменение |
|---|---|
| `player/GrimPlayer.java` | пороги fake-close + отказ сброса при быстрых циклах |
| `checks/type/InventoryCheck.java` | slowedMovementExempt не при подозрительном цикле |

## Проверка
- `:bukkit:shadowJar -x test` — BUILD SUCCESSFUL.
