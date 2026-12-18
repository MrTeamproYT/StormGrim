# 2026-12-14 - Spoof AntiKillaura: fake players

- **Затронуто:** spoof/antikillaura (fake players behind walls), команда `/grim spoof`
- **Причина:** spoof antikillaura (fake-players bait) мог работать ненадёжно/не включаться командой.
- **FP-риск:** низкий (клиентские fake-сущности, не влияют на реального игрока).
- **Проверка:** `:common:compileJava :bukkit:shadowJar -x test` — успешно.

## Изменения

- `/grim spoof`: при включении включает все spoof-фичи (в т.ч. hide players/items/chests behind walls, fake-players bait, anti-killaura gamemode=creative/ping/staff-team, fake-staff, vanished-team-entries, spectator/entity gamemode spoof).
- `anti-killaura-invisible` из команды/включения убран (не используется).
- `SpoofVisibilityManager`: fake-players деспавн использует `revealRadius()` (вместо фиксированных 5 блоков), быстрее респавн (8s/2s retry), корректный gamemode в legacy PlayerInfo, нейтральные metadata флаги.

## Файлы

| Файл | Что изменено |
|---|---|
| `common/src/main/java/ac/grim/grimac/command/commands/GrimSpoof.java` | Включение безопасных AntiKillaura spoof опций командой. |
| `common/src/main/java/ac/grim/grimac/utils/spoof/SpoofVisibilityManager.java` | Надёжность fake-player bait (радиус/респавн/metadata/info). |
| `changelog/unreleased/2026-12-14-spoof-antikillaura-fake-players.md` | Этот changelog. |
