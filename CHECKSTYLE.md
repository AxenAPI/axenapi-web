# Checkstyle - Проверка качества кода

## Быстрый старт

Checkstyle настроен для проверки Java кода в соответствии с Oracle Code Style.

### Команды

```bash
# Проверка основного кода
./gradlew checkstyleMain

# Проверка тестового кода
./gradlew checkstyleTest

# Полная проверка с генерацией отчетов
./gradlew checkstyleReport
```

### Отчеты

После выполнения проверки HTML отчеты доступны в:
- `build/reports/checkstyle/main.html`
- `build/reports/checkstyle/test.html`

### Основные правила

- **Отступы**: 4 пробела (табуляция запрещена)
- **Длина строки**: максимум 120 символов
- **Именование**:
  - Классы: `PascalCase`
  - Методы/переменные: `camelCase`
  - Константы: `UPPER_CASE`
- **Импорт��**: без звездочек (`import java.util.*` запрещен)
- **Фигурные скобки**: обязательны для всех блоков

### Исключения

Автоматически исключены из проверки:
- Сгенерированный код (`build/generated/`)
- OpenAPI модели и API (`**/model/**`, `**/api/**`)

### Подробная документация

См. `config/checkstyle/README.md`

### Интеграция в CI/CD

Checkstyle автоматически запускается при выполнении `./gradlew check`
