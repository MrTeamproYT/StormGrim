# 2026-12-15 - AirStuck mitigation + KeepSprint cooldown bypass fix

- **Затронуто:** movement / AirStuck, combat attack handling, attack cooldown
- **Причина:** запрос на усиление реакции AirStuck (отмена урона + плавная коррекция вниз) и фикс KeepSprint bypass через slot change.
- **FP-риск:** низкий/средний (AirStuck уже experimental; отмена урона только короткое окно после детекта AirStuck; cooldown fix по условию стабильного ticking).
- **Проверка:** `:common:compileJava :bukkit:shadowJar -x test`.

## Изменения

- `AirStuck`: при детекте выставляется короткое окно отмены урона (`shouldCancelDamage()`), атаки игрока отменяются в `PacketPlayerAttack`.
- `AirStuck`: коррекция падения заменена с одного телепорта на плавные микро-ТП шаги вниз до landing (с проверками safety/блоков/позиции на каждом шаге).
- `AttackCooldownHandler`: не сбрасывать attack cooldown на non-tick slot update для клиентов с надёжным ticking (фикс KeepSprint slot-switch bypass, Grim #2849/#2930).

## Файлы

| Файл | Что изменено |
|---|---|
| `common/src/main/java/ac/grim/grimac/checks/impl/movement/AirStuck.java` | Окно отмены урона после детекта + плавная микро-ТП коррекция вниз. |
| `common/src/main/java/ac/grim/grimac/events/packets/PacketPlayerAttack.java` | Отмена атаки при активном AirStuck damage-cancel окне. |
| `common/src/main/java/ac/grim/grimac/manager/AttackCooldownHandler.java` | Фикс KeepSprint slot-switch bypass (`isTickingReliablyFor(3)`). |
| `changelog/unreleased/2026-12-15-airstuck-keepsprint-fixes.md` | Этот changelog. |
