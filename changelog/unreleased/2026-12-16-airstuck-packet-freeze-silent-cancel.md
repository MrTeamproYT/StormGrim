# AirStuck: тихая отмена ударов при заморозке пакетов + быстрый (packet-cancel) режим

Дата: 2026-12-16

## Причина

При заморозке исходящих flying-пакетов (в том числе на wind charge / Wind Burst и при полёте на голема) `noFlyingMs` быстро превышал `250 мс`, из-за чего `shortAnchorFreeze` отключался, а общий timeout срабатывал только через `max-ticks=40` (2000 мс). Короткая заморозка на ~1 секунду не давала ни детекта, ни отмены ударов. При этом принудительный вызов `onPacketCancel()` на каждый отменённый удар мог докидывать лагающих игроков до spam-кика.

Отдельно: чит FlowSRC имеет режим `CancelPacket` / `StormGrimCancel`, который просто **дропает исходящие movement-пакеты** (`AirStuckHook.write` на `class_2828`), пропуская один «честный» пакет примерно раз в 30 тиков (~1500 мс), чтобы таймеры `2000 мс` не срабатывали. Из-за такого 30-кратного прореживания классические `350–600 мс` пороги и `noFlying`-таймеры обходятся. Нужен детект именно этого паттерна — «в воздухе пакеты движения прорежены, а attack-пакеты продолжают идти».

## Что изменено

- **AirStuck**: `shouldCancelDamage()` возвращает `true` не только в окне `damageCancelUntil`, но и пока активна воздушная заморозка flying-пакетов (`isPacketFreeze`). Сама заморозка без ударов остаётся тихой — лагающий клиент не получает флаг.
- **AirStuck + PacketPlayerAttack**: удар во время заморозки flying-пакетов (`onAttackWhilePacketFrozen`) не только отменяется, но и флагается как `attack-freeze` с коррекцией: реальный лагающий клиент в TCP не может прислать attack без preceding flying-пакетов, а чит может. Флаг ограничен `flag-cooldown-ticks`.
- **AirStuck: быстрый packet-cancel детект (низкий порог, без FP)**. Адаптивный порог `packetFreezeThresholdMs`:
  - По умолчанию fallback = `shortFreezeMs()` (350–600 мс), как раньше.
  - Если игрок стабильно тикает (`isTickingReliablyFor(3)`), свежие транзакции (`lastTransReceived` не старше 2000 мс) и `getTransactionPing() <= 100`, то порог = **медианный интервал между flying-пакетами + margin**, где `margin = max(15 мс, 2×maxDeviation + min(25, ping/20))`. Итог ограничен сверху `shortFreezeMs()`.
  - Для чистого клиента с интервалом ~50 мс (20 TPS) это даёт порог ~65 мс, то есть заморозка уже от ~15–65 мс ловится, а лагающий/нестабильный клиент автоматически падает на безопасный `350–600 мс`.
  - Интервалы пишутся в кольцевой буфер `flyingIntervals` (20 сэмплов, минимум 8) только на нормальных flying-пакетах, сбрасываются на смене gamemode, телепорте и входе/выходе из транспорта.
- **AirStuck: `checkPacketCancel`** (вызывается из `onPacketReceive`): при airborne-контексте, `now - lastFlyingTime >= packetFreezeThresholdMs`, приходе свежей транзакции **после** последнего flying-пакета (`lastTransReceived > lastFlyingTime`, не старше 1000 мс) и отсутствии exemption — флаг `packet-cancel` с коррекцией. Это ловит `CancelPacket`-паттерн: сервер видит свежий inbound-трафик (транзакции/attack), но не видит flying-пакеты, что невозможно у честного клиента (TCP ordering).
- **AirStuck**: после возобновления flying-пакетов short-anchor сбрасывается на текущую позицию, чтобы короткая заморозка не превращалась в ложный `shortAnchorFreeze` на первом пакете после разморозки.
- **AirStuck**: `shouldCountPacketCancel()` — счётчик spam-отмены инкрементируется только для подтверждённых срабатываний AirStuck, а не для тихой отмены ударов при заморозке.
- **PacketPlayerAttack**: отмена удара через AirStuck вызывает `player.onPacketCancel()` только при `shouldCountPacketCancel()`, сохраняя саму отмену пакета.
- Долгая заморозка (больше `max-ticks`) по-прежнему проходит в общий timeout с флагом и коррекцией; если клиент игнорирует выставленный setback-телепорт, его ловит `BadPacketsN`.

## FP-защита

- Быстрый порог включается только при подтверждённой стабильности: `isTickingReliablyFor(3)`, свежие транзакции, `ping <= 100`. Иначе — fallback `350–600 мс`.
- Порог всегда `>= 15 мс` и `>= медиана + margin`, чтобы не ловить нормальный jitter клиента.
- Удар/флаг требует свежей транзакции после последнего flying-пакета — при реальном лаге inbound тоже задерживается, поэтому ложных срабатываний нет.
- Все существующие exemption (`isExempt`: vehicle, gliding, riptide, water/lava, levitation, slow-falling, ground/rideable support, hard entity nearby, stuck speed, slime/honey/ice, powder snow и т.д.) сохранены и применяются в `checkPacketCancel`.
- AirStuck остаётся `experimental=true`.

## Файлы

| Файл | Изменение |
|---|---|
| `common/src/main/java/ac/grim/grimac/checks/impl/movement/AirStuck.java` | тихая отмена урона при packet-freeze, флаг `attack-freeze` на удар в заморозке, адаптивный `packetFreezeThresholdMs` (медиана интервалов + margin, минимум 15 мс), `checkPacketCancel`, `recordFlyingInterval`, `shouldCountPacketCancel`, сброс short-anchor после разморозки |
| `common/src/main/java/ac/grim/grimac/events/packets/PacketPlayerAttack.java` | вызов `onAttackWhilePacketFrozen` перед отменой удара, spam-счётчик только для подтверждённого AirStuck-окна |
| `common/src/test/java/ac/grim/grimac/checks/impl/movement/AirStuckTest.java` | тесты тихой отмены при packet-freeze, флага на удар в заморозке, адаптивного порога (~65 мс при 20 TPS), fallback при высоком ping (500 мс) и отсутствия отмены при свежем flying |
| `changelog/unreleased/2026-12-16-airstuck-packet-freeze-silent-cancel.md` | этот changelog |

## Проверка

- `AirStuckTest` профильные тесты (6): PASS.
- `:common:compileJava :bukkit:shadowJar -x test --offline`: BUILD SUCCESSFUL.
- Live-прогон на Paper 1.8 / 1.16.5 / 1.21.11 не выполнялся; результаты требуют серверной проверки.
