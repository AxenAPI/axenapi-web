# Обфускация и прод-сборка исполняемого JAR (ProGuard + Gradle)

Инструкция по получению и запуску обфусцированного Spring Boot JAR в прод-режиме. Команды приведены для Windows PowerShell и выполняются по очереди (без `&&`). Сборка выполняется без тестов, чтобы экономить время.

## Важно
- Обфускация выполняется только для прод-сборки. Задача `obfuscateJar` требует обязательного флага `-Pprod` и завершится ошибкой без него.
- Для ускорения сборки используйте `-x test`, чтобы пропустить запуск тестов.

## Требования
- Windows + PowerShell
- JDK 21+ (переменная окружения `JAVA_HOME` указывает на каталог JDK)
- Доступ к репозиторию зависимостей, где доступен `com.guardsquare:proguard-base`. Если ваш зеркальный репозиторий его не содержит, включите `mavenCentral()` или добавьте подходящий источник зависимостей.

## Что уже настроено в проекте
В `build.gradle` добавлены задачи:
- `unpackBootJar` — распаковка результата `bootJar` в промежуточную директорию.
- `proguardObfuscate` — запуск ProGuard над содержимым `BOOT-INF/classes` с подключением всех JAR из `BOOT-INF/lib` как библиотек.
- `replaceObfuscatedClasses` — перезапись только `.class` файлов обфусцированными версиями (ресурсы остаются нетронутыми).
- `repackageObfuscatedBootJar` — перепаковка в новый исполняемый Spring Boot JAR.
- `obfuscateJar` — обёртка, запускающая весь процесс. Эта задача проверяет наличие `-Pprod` и выполняется только в прод-режиме.

Для устойчивости обфускации по умолчанию отключены `shrink`, `optimize` и `preverify`. При необходимости уровень обфускации можно повышать, добавляя собственные правила `-keep`.

## Получение обфусцированного JAR (прод-режим, без тестов)
Откройте PowerShell в корне проекта (рядом с `gradlew`) и выполните команды последовательно:

```
.\gradlew clean
.\gradlew obfuscateJar -Pprod -x test
```

Пояснения:
- `-Pprod` обязателен: без него задача `obfuscateJar` завершится ошибкой (обфускация доступна только для прод-сборки).
- `-x test` исключает запуск тестов и ускоряет сборку.
- `obfuscateJar` автоматически соберёт `bootJar`, распакует его, обфусцирует классы и перепакует результат.

Готовый артефакт будет находиться по пути:

```
build\libs\axenapi-web-<version>-obf.jar
```

Например, по умолчанию:

```
build\libs\axenapi-web-1.0-SNAPSHOT-obf.jar
```

## Запуск не-обфусцированного JAR (для локальной проверки)
Если нужно запустить обычный bootJar без обфускации.

Сборка без тестов:
```
.\gradlew bootJar -x test -x testOnMinimalJre
```

Запуск:
- с превью-функциями:
```
java --enable-preview -jar .\build\libs\axenapi-web-1.0-SNAPSHOT.jar
```
- без превью-функций:
```
java -jar build\libs\axenapi-web-1.0-SNAPSHOT.jar
```

## Запуск обфусцированного JAR
Если проект использует preview-функции языка, добавьте флаг `--enable-preview` при запуске:

```
java --enable-preview -jar .\build\libs\axenapi-web-1.0-SNAPSHOT-obf.jar
```

Если preview не используется, флаг можно опустить:

```
java -jar .\build\libs\axenapi-web-1.0-SNAPSHOT-obf.jar
```

## Частые замечания и диагностика
- Если при сборке появляется ошибка о недоступности `com.guardsquare:proguard-base`, убедитесь, что репозиторий зависимостей содержит этот артефакт, либо временно включите `mavenCentral()`.
- Если приложение падает из-за отражения (reflection) после обфускации (например, `ClassNotFoundException`/`NoSuchMethodError`), добавьте `-keep` правила для соответствующих классов/методов и запустите сборку снова.
- Чтобы сохранять mapping-файл (соответствие оригинальных и обфусцированных имён), добавьте в конфигурацию ProGuard строку:

```
-printmapping 'build/proguard/out/mapping.txt'
```

Конфигурация ProGuard генерируется динамически задачей `proguardObfuscate` в `build/proguard/proguard.pro`. Добавьте указанную строку в блок генерации конфигурации внутри `build.gradle`.

## Быстрый чек-лист
1. Открыть PowerShell в корне проекта.
2. Выполнить:
    - `.\gradlew clean`
    - `.\gradlew obfuscateJar -Pprod -x test`
3. Проверить наличие файла `build\libs\axenapi-web-<version>-obf.jar`.
4. Запустить: `java --enable-preview -jar .\build\libs\axenapi-web-<version>-obf.jar` (или без `--enable-preview`).
