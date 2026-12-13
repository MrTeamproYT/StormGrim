# unreleased

Сюда добавляется по одному `.md` на каждое изменение (шаблон — `../TEMPLATE.md`).

Имя файла: `YYYY-MM-DD-kratkoe-imya.md`.

Таблица в файле должна содержать строки вида:

```
| `путь/к/файлу.java` | Что изменилось |
```

Перед пушем: `powershell -ExecutionPolicy Bypass -File changelog/build-description.ps1`.
