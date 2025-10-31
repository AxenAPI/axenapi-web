# Checkstyle Configuration - Oracle Code Style

Этот проект использует Checkstyle для проверки качества кода в соответствии с Oracle Java Code Conventions.

## Описание

Checkstyle - это инструмент статического анализа кода, который помогает разработчикам писать Java код, соответствующий стандартам кодирования. Конфигурация основана на официальных Oracle Java Code Conventions.

## Основные правила

### Именование
- **Классы**: PascalCase (например, `MyClass`)
- **Методы**: camelCase (например, `myMethod`)
- **Переменные**: camelCase (например, `myVariable`)
- **Константы**: UPPER_CASE (например, `MY_CONSTANT`)
- **Пакеты**: lowercase (например, `com.example.project`)

### Форматирование
- **Отступы**: 4 пробела (табуляция запрещена)
- **Максимальная длина строки**: 120 символов
- **Максимальная длина метода**: 150 строк
- **Максимальное количество параметров**: 7

### Стиль кода
- Обязательные фигурные скобки для всех блоков (if, for, while и т.д.)
- Пробелы вокруг операторов
- Правильный порядок модификаторов
- Избегание star imports (import java.util.*)
- Удаление неиспользуемых импортов

## Использование

### Запуск проверки

Для проверки основного кода:
```bash
./gradlew checkstyleMain
```

Для проверки тестового кода:
```bash
./gradlew checkstyleTest
```

Для проверки всего кода:
```bash
./gradlew checkstyle
```

### Отчеты

После выполнения проверки отчеты будут доступны в:
- **HTML отчет**: `build/reports/checkstyle/main.html` или `build/reports/checkstyle/test.html`
- **XML отчет**: `build/reports/checkstyle/main.xml` или `build/reports/checkstyle/test.xml`

### Интеграция с build

Checkstyle автоматически запускается при выполнении:
```bash
./gradlew check
```

## Конфигурация

### Основные файлы

- `config/checkstyle/checkstyle.xml` - основная конфигурация правил
- `config/checkstyle/suppressions.xml` - исключения для определенных файлов/пакетов
- `config/checkstyle/checkstyle-simple.xsl` - стили для HTML отчетов

### Исключения

Следующие файлы/пакеты исключены из проверки:
- Сгенерированный код (`build/generated/`)
- Модели и API, сгенерированные OpenAPI (`**/model/**`, `**/api/**`)
- Некоторые проверки для тестовых файлов (MagicNumber, Javadoc)

### Настройка в IDE

#### IntelliJ IDEA
1. Установите плагин "CheckStyle-IDEA"
2. Settings → Tools → Checkstyle
3. Добавьте конфигурационный файл: `config/checkstyle/checkstyle.xml`
4. Активируйте конфигурацию

#### Eclipse
1. Установите плагин "Checkstyle Plug-in"
2. Window → Preferences → Checkstyle
3. New → External Configuration File
4. Укажите путь к `config/checkstyle/checkstyle.xml`

## Уровни серьезности

- **error** - критические нарушения, сборка будет прервана
- **warning** - предупреждения (например, отсутствие Javadoc)
- **info** - информационные сообщения

## Отключение проверок

Если необходимо временно отключить проверку для конкретного участка кода:

```java
// CHECKSTYLE:OFF
public void myMethod() {
    // код без проверки
}
// CHECKSTYLE:ON
```

Или для конкретного правила:

```java
// CHECKSTYLE.OFF: MagicNumber
int value = 42;
// CHECKSTYLE.ON: MagicNumber
```

## Полезные ссылки

- [Checkstyle Documentation](https://checkstyle.org/)
- [Oracle Java Code Conventions](https://www.oracle.com/java/technologies/javase/codeconventions-contents.html)
- [Checkstyle Checks](https://checkstyle.org/checks.html)

## Поддержка

При возникновении вопросов или проблем с конфигурацией Checkstyle, обратитесь к команде разработки.
