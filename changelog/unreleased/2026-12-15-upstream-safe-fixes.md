# 2026-12-15 - Safe upstream bug/FP fixes (StormGrim)

- **Затронуто:** packets / PacketOrder / spoof/connection
- **Причина:** Сверка последних коммитов Grim/LightningGrim показала безопасные багфиксы, применимые к StormGrim.
- **FP-риск:** низкий (фикс утечки буфера + FP guard в PacketOrderP + guard на некорректный spectator packet).
- **Проверка:** `:common:compileJava :bukkit:shadowJar -x test` (после правок).

## Изменения

- `ConnectionUtils`: убран лишний `retain()` в `sendPacketPreVia` пути (фикс утечки буфера, как в Grim #3042).
- `PacketOrderP`: перенос проверки late keepalive на следующий tick packet (FP fix при drag/resize окна, как в Grim #3039/#3040).
- `PacketPlayerAttack`: игнор `SPECTATE_ENTITY` без `entityId` (guard от некорректного пакета).

## Файлы

| Файл | Что изменено |
|---|---|
| `common/src/main/java/ac/grim/grimac/utils/connection/ConnectionUtils.java` | Убран лишний retain перед pre-via send/read (memory leak fix). |
| `common/src/main/java/ac/grim/grimac/checks/impl/packetorder/PacketOrderP.java` | Late keepalive помечается и флагится на следующем tick packet (меньше FP). |
| `common/src/main/java/ac/grim/grimac/events/packets/PacketPlayerAttack.java` | Guard для `SPECTATE_ENTITY` без entityId. |
| `changelog/unreleased/2026-12-15-upstream-safe-fixes.md` | Этот changelog. |
