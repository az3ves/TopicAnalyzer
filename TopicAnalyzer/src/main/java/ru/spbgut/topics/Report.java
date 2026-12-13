package ru.spbgut.topics;

import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** Консольная статистика и автономный HTML с диаграммой и полным словарём. */
final class Report {
    /** Печатает краткую сводку и частоты всех проверенных терминов. */
    static void console(Classifier.Result r, PrintStream out) {
        out.println("Тема: " + r.verdict());
        out.printf("Токенов: %d. Совпадений: %d. Покрытие: %s%%%n",
                r.words(), r.hits(), Classifier.Result.percent(r.covered(), r.words()));
        r.totals().forEach((topic, count) -> out.printf("%s: %d (%s%%)%n",
                topic, count, Classifier.Result.percent(count, r.hits())));
        r.counts().forEach((term, count) -> out.printf("%s\t%s\t%d%n", term.topic, term.term, count));
    }

    /** Формирует законченный отчёт до открытия нового файла для записи. */
    static void write(Path path, Classifier.Result r) throws IOException {
        if (!path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".html"))
            throw new IOException("Для отчёта укажите новый файл .html.");
        StringBuilder html = new StringBuilder("<!doctype html><html lang='ru'><meta charset='utf-8'>")
                .append("<title>Тематический анализ</title><style>body{max-width:55em;margin:2em auto;")
                .append("font:16px/1.45 system-ui;color:#182d40}td,th{padding:.25em 1em;text-align:left}")
                .append("h1{font-size:1.6em}meter{width:12em}table{border-collapse:collapse}")
                .append("tr:nth-child(even){background:#eef3f7}</style><h1>").append(r.verdict()).append("</h1>")
                .append("<p>Токенов: ").append(r.words()).append(". Совпадений: ").append(r.hits())
                .append(". Покрытие: ").append(Classifier.Result.percent(r.covered(), r.words())).append("%</p>")
                .append("<h2>Доля среди совпадений</h2><table><tr><th>Тема<th>Число<th>Доля<th>Диаграмма");
        r.totals().forEach((topic, n) -> {
            String pct = Classifier.Result.percent(n, r.hits());
            html.append("<tr><td>").append(topic).append("<td>").append(n)
                    .append("<td>").append(pct).append("%<td><meter min='0' max='100' value='")
                    .append(pct).append("'>").append(pct).append("%</meter>");
        });
        html.append("</table><h2>Словарные признаки</h2><table><tr><th>Тема<th>Термин<th>Частота");
        r.counts().forEach((term, n) -> html.append("<tr><td>").append(term.topic)
                .append("<td>").append(term.term).append("<td>").append(n));
        html.append("</table></html>");
        byte[] bytes = html.toString().getBytes(StandardCharsets.UTF_8);
        OutputStream target;
        try {
            target = Files.newOutputStream(path, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        } catch (FileAlreadyExistsException e) {
            throw new IOException("Файл отчёта уже существует. Укажите новое имя.");
        }
        try (OutputStream stream = target) {
            stream.write(bytes);
        } catch (IOException failure) {
            // Удаление касается только файла, успешно созданного текущим вызовом.
            try {
                Files.deleteIfExists(path);
            } catch (IOException cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }
}
