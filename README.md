# Лабораторная работа 5

[![CI](https://github.com/jeleznyy/BACKend-HomeWork/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/jeleznyy/BACKend-HomeWork/actions/workflows/ci.yml)

ФИО: Иванов Олег Петрович

Группа: Б9124-02.03.01мо

HTTP-сервис проката велосипедов. Java 21, Maven, Spring Boot, Spring Security, PostgreSQL 18. Схему базы обновляет Flyway.

Регистрация — `POST /accounts`. Вход через HTTP Basic, проверка учётной записи — `GET /accounts/me`.
Пользователь работает со своими клиентами и арендует велосипеды из общего парка. Администратор управляет парком и может работать со всеми клиентами.

При обновлении старые клиенты и выдачи доступны администратору. Если дата выдачи неизвестна, `rentedAt` остаётся `null`.

## Запуск из JAR

Нужны Java 21 и PostgreSQL 18. Базу можно поднять через Docker Compose из папки проекта.
Скачай архив `bike-rental` из успешного запуска CI и распакуй JAR в эту папку.
Для сборки из исходников подойдут Maven 3.9 и запущенный Docker. Выполни `mvn clean verify` и возьми JAR из `target`.

Команды для PowerShell 7.1 и выше. Пароль администратора задаётся при первой активации (8–128 символов).

```powershell
docker compose up -d --wait db
$env:APP_ADMIN_PASSWORD = Read-Host 'Пароль admin' -MaskInput
java -jar bike-rental-1.0-SNAPSHOT.jar
```

Проверка запуска — `curl.exe http://localhost:8080/ping`. Для своей базы укажи `DB_URL`, `DB_USER` и `DB_PASSWORD` перед запуском.

## Проверка

Проверка API — `bash requests.sh` в Git Bash с тем же `APP_ADMIN_PASSWORD`. Запускай на тестовой базе. Скрипт создаёт две учётные записи и удаляет созданных им клиентов и велосипеды после прохождения проверок.

Юнит-тесты — `mvn test`. Все тесты — `mvn verify` при запущенном Docker. Testcontainers поднимает отдельный PostgreSQL 18.

GitHub Actions запускает сборку при открытии и обновлении PR в `main` и при каждом пуше в `main`. В разделе Artifacts доступны отчёты `test-reports`, в том числе при падении тестов. После успешной сборки там же появляется `bike-rental`.
