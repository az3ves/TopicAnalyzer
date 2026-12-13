package ru.spbgut.topics;

import java.io.*;
import java.nio.file.*;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** Консольная точка входа анализатора. */
public final class Main {
    private static final Logger LOG = LogManager.getLogger(Main.class);

    /** Завершает процесс с документированным кодом результата. */
    public static void main(String[] args) {
        System.exit(run(args));
    }

    /** Принимает путь к документу и необязательный путь нового HTML-отчёта. */
    static int run(String[] args) {
        if (args.length < 1 || args.length > 2) {
            System.err.println("Запуск: java -jar analyzer.jar <входной файл> [новый отчёт.html]");
            return 2;
        }
        try {
            String input = DocumentInput.read(Path.of(args[0]));
            Classifier.Result result = new Classifier(Dictionary.load()).analyze(input);
            if (args.length == 2) Report.write(Path.of(args[1]), result);
            Report.console(result, System.out);
            LOG.info("Анализ завершён. Токенов: {}, совпадений: {}.", result.words(), result.hits());
            return 0;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.err.println("Чтение прервано.");
        } catch (IOException | RuntimeException e) {
            // Не выводим недоверенное имя пути и внутренние сообщения библиотек.
            String message = e.getClass() == IOException.class ? e.getMessage() : null;
            System.err.println(message == null ? "Ошибка доступа, формата или записи файла." : message);
            LOG.warn("Анализ прерван ({}).", e.getClass().getSimpleName());
        }
        return 1;
    }
}
