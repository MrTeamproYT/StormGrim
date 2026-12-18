# 2026-12-13 - BadPacketsAF (dig sequence)

- **Область:** packet checks
- **Риск:** низкий (новая проверка только читает dig-пакеты, ничего не отменяет)
- **FP-риск:** низкий; проверка помечена `experimental = true`, есть буфер и сброс на смерть/смену мира
- **Проверка:** `.\gradlew.bat :common:compileJava -x test` — успешно

## Что добавлено

`BadPacketsAF` ловит невозможную последовательность пакетов копания:

- повторный `START_DIGGING` по тому же блоку без `FINISHED_DIGGING`/`CANCELLED_DIGGING`;
- `FINISHED_DIGGING` без активного `START_DIGGING`.

Чтобы не ловить нормальные клиенты:

- 1.7 и ниже пропускаются;
- creative/spectator пропускаются;
- смерть и смена мира сбрасывают состояние;
- смена блока при копании разрешена (это нормальный retarget);
- нужен буфер `> 3.0`, затем сброс до `1.5`, поэтому одиночный странный пакет не даёт алерт;
- пакеты не отменяются, чтобы не ломать копание.

## Файлы

| Файл | Что изменилось |
|---|---|
| `common/src/main/java/ac/grim/grimac/checks/impl/badpackets/BadPacketsAF.java` | Новый packet-check: отслеживает `START`/`FINISHED`/`CANCELLED` по позиции блока, флагует повторный `START` того же блока и `FINISHED` без активного копания. |
| `common/src/main/java/ac/grim/grimac/manager/CheckManager.java` | Регистрация `BadPacketsAF` в списке packet-проверок. |
| `common/src/main/java/ac/grim/grimac/events/packets/PacketPlayerRespawn.java` | Сброс состояния `BadPacketsAF` при смене мира вместе с `BadPacketsH`. |
| `common/src/main/resources/checks/en.yml` | Добавлен `BadPacketsAF` (`enabled: true`, experimental). |
| `common/src/main/resources/checks/ru.yml` | Добавлен `BadPacketsAF` (`enabled: true`, experimental). |
| `common/src/main/resources/checks/de.yml` | Добавлен `BadPacketsAF` (`enabled: true`, experimental). |
| `common/src/main/resources/checks/es.yml` | Добавлен `BadPacketsAF` (`enabled: true`, experimental). |
| `common/src/main/resources/checks/fr.yml` | Добавлен `BadPacketsAF` (`enabled: true`, experimental). |
| `common/src/main/resources/checks/it.yml` | Добавлен `BadPacketsAF` (`enabled: true`, experimental). |
| `common/src/main/resources/checks/ja.yml` | Добавлен `BadPacketsAF` (`enabled: true`, experimental). |
| `common/src/main/resources/checks/nl.yml` | Добавлен `BadPacketsAF` (`enabled: true`, experimental). |
| `common/src/main/resources/checks/pl.yml` | Добавлен `BadPacketsAF` (`enabled: true`, experimental). |
| `common/src/main/resources/checks/pt.yml` | Добавлен `BadPacketsAF` (`enabled: true`, experimental). |
| `common/src/main/resources/checks/ro.yml` | Добавлен `BadPacketsAF` (`enabled: true`, experimental). |
| `common/src/main/resources/checks/tr.yml` | Добавлен `BadPacketsAF` (`enabled: true`, experimental). |
| `common/src/main/resources/checks/zh.yml` | Добавлен `BadPacketsAF` (`enabled: true`, experimental). |
| `changelog/unreleased/2026-12-13-badpackets-af-dig-sequence.md` | Эта запись. |
