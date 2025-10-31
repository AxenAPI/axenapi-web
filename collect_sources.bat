@echo off
chcp 65001 >nul
setlocal enabledelayedexpansion

echo ========================================
echo Сбор исходных файлов проекта
echo ========================================
echo.

set OUTPUT_FILE=project_sources.txt
set TEMP_FILE=temp_sources.txt

REM Удаляем старые файлы если существуют
if exist "%OUTPUT_FILE%" del "%OUTPUT_FILE%"
if exist "%TEMP_FILE%" del "%TEMP_FILE%"

echo Создание файла: %OUTPUT_FILE%
echo.

REM Создаем заголовок файла
echo ======================================== >> "%OUTPUT_FILE%"
echo ИСХОДНЫЕ ФАЙЛЫ ПРОЕКТА >> "%OUTPUT_FILE%"
echo ======================================== >> "%OUTPUT_FILE%"
echo. >> "%OUTPUT_FILE%"
echo. >> "%OUTPUT_FILE%"

REM Счетчик файлов
set /a count=0

REM Обрабатываем Java файлы
echo Обработка Java файлов...
for /r "src\main\java" %%f in (*.java) do (
    call :process_file "%%f"
)

REM Обрабатываем README файлы
echo Обработка README файлов...
for %%f in (README.md README-rus.md AXDOCLINK_README.md CHANGELOG.md) do (
    if exist "%%f" (
        call :process_file "%%f"
    )
)

REM Обрабатываем конфигурационные файлы
echo Обработка конфигурационных файлов...
if exist "gradle.properties" call :process_file_filtered "gradle.properties"
if exist "src\main\resources\META-INF\services\javax.annotation.processing.Processor" call :process_file "src\main\resources\META-INF\services\javax.annotation.processing.Processor"
if exist "src\main\resources\META-INF\spring.factories" call :process_file "src\main\resources\META-INF\spring.factories"

echo.
echo ========================================
echo Готово! Обработано файлов: !count!
echo Результат сохранен в: %OUTPUT_FILE%
echo ========================================
pause
goto :eof

REM Функция для обработки файла
:process_file
set filepath=%~1
set filename=%~nx1
set /a count+=1
echo [!count!] Добавление: !filename!

echo ======================================== >> "%OUTPUT_FILE%"
echo ФАЙЛ: !filename! >> "%OUTPUT_FILE%"
echo ======================================== >> "%OUTPUT_FILE%"
echo. >> "%OUTPUT_FILE%"
type "%filepath%" >> "%OUTPUT_FILE%" 2>nul
echo. >> "%OUTPUT_FILE%"
echo. >> "%OUTPUT_FILE%"
goto :eof

REM Функция для обработки файла с фильтрацией
:process_file_filtered
set filepath=%~1
set filename=%~nx1
set /a count+=1
echo [!count!] Добавление (с фильтрацией): !filename!

echo ======================================== >> "%OUTPUT_FILE%"
echo ФАЙЛ: !filename! >> "%OUTPUT_FILE%"
echo ======================================== >> "%OUTPUT_FILE%"
echo. >> "%OUTPUT_FILE%"

REM Фильтруем строки с паролями, токенами и URL
for /f "usebackq delims=" %%a in ("%filepath%") do (
    set "line=%%a"
    echo !line! | findstr /i /c:"password" /c:"token" /c:"secret" /c:"key" /c:"http://" /c:"https://" /c:"jdbc:" /c:"username" /c:"login" >nul
    if errorlevel 1 (
        echo %%a >> "%OUTPUT_FILE%"
    ) else (
        echo [КОНФИДЕНЦИАЛЬНАЯ ИНФОРМАЦИЯ СКРЫТА] >> "%OUTPUT_FILE%"
    )
)

echo. >> "%OUTPUT_FILE%"
echo. >> "%OUTPUT_FILE%"
goto :eof
