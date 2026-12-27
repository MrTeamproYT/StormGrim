# LagAbuse: lag + wind-charge boost abuse и setback вниз

Дата: 2026-12-21

## Что добавлено

LagAbuse теперь ловит чита-паттерн «лагаю → кидаю 3 заряда ветра под себя → меня strongly подбрасывает вверх»:

- трек `USE_ITEM` с `WIND_CHARGE` и Nearly-вертикальным вниз прицелом (`pitch >= 80°`, как в клиентском chite `FtHelper.useWindCharge`: pitch≈86.8°);
- счётчик зарядов в окне (по умолчанию 3 за 800 мс);
-Improved детект требует **одновременно**: lag pulse (flying gap 200–1500 мс, тот же сигнал, что и основной LagAbuse) + 3+ заряда + аномальный upward motion (`motionY > 1.2`, ванильный wind charge даёт меньше) + не на земле;
- при срабатывании: `flagAndAlert` + `executeViolationSetback()` (теп вниз на последнюю валидную позицию), с cooldown 3 с;
- все проверки做的是 в已经有шихся исключениях (vehicle, teleport, water, dead, creative/spectator, unloaded chunk, spawn, join-grace).

## FP-защита

- Ванильный wind charge (обычный прыжок, mace-комбо) не имеет искусственного lag gap и не даёт motionY выше порога → не флагается.
- Требование `pitch >= 80°` отсекает обычное использование wind charge вперёд/вверх.
- Cooldown 3 с и общий window-reset защищают отповторных срабатываний.
- Пороги вынесены в конфиг (новые ключи, старые не тронуты): `LagAbuse.wind-charge-boost-threshold`, `LagAbuse.wind-charge-burst-window-ms`, `LagAbuse.wind-charge-boost-window-ms`, `LagAbuse.wind-charges-needed`.

## Изменённые файлы

| Файл | Изменение |
|---|---|
| `common/src/main/java/ac/grim/grimac/checks/impl/movement/LagAbuse.java` | wind-charge burst tracking, boost-детект, setback вниз, config-пороги |

## Проверка

- `:common:compileJava --offline` — BUILD SUCCESSFUL.
- `:common:test --offline --tests "movement.*"` — 47 тестов, 5 прежних падений AirStuck (не регрессии).
- Живой тест на Paper с читом-паттерном не проводился.
