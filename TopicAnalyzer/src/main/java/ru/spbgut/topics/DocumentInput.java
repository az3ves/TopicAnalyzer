package ru.spbgut.topics;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.nio.file.*;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/** Ограниченное чтение локальных текстовых файлов и документов Word. */
public final class DocumentInput {
    static final int MAX_FILE = 4 * 1024 * 1024;
    static final int MAX_TEXT = 1024 * 1024;

    /** Выбирает обработчик по расширению и снимает ограниченную копию входа. */
    public static String read(Path path) throws IOException, InterruptedException {
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Нужен существующий обычный файл.");
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        String ext = name.substring(name.lastIndexOf('.') + 1);
        if (!java.util.Set.of("txt", "doc", "docx").contains(ext) || !name.contains("."))
            throw new IOException("Поддерживаются TXT, DOC и DOCX.");
        if (Files.size(path) > MAX_FILE) throw new IOException("Входной файл больше 4 МиБ.");
        byte[] data;
        try (InputStream in = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
            data = in.readNBytes(MAX_FILE + 1);
        }
        if (data.length > MAX_FILE) throw new IOException("Входной файл больше 4 МиБ.");
        if ("txt".equals(ext)) return decode(data);
        Path copy = Files.createTempFile("topic-input-", "." + ext);
        try {
            Files.write(copy, data);
            return "docx".equals(ext) ? WordXml.read(copy) : readLegacy(copy);
        } finally {
            Files.deleteIfExists(copy);
        }
    }

    /** Строго декодирует UTF-8 или UTF-16 с меткой порядка байтов. */
    static String decode(byte[] data) throws IOException {
        Charset charset = StandardCharsets.UTF_8;
        int skip = 0;
        if (data.length >= 2 && data[0] == (byte)0xff && data[1] == (byte)0xfe) {
            charset = StandardCharsets.UTF_16LE;
            skip = 2;
        } else if (data.length >= 2 && data[0] == (byte)0xfe && data[1] == (byte)0xff) {
            charset = StandardCharsets.UTF_16BE;
            skip = 2;
        } else if (data.length >= 3 && data[0] == (byte)0xef && data[1] == (byte)0xbb && data[2] == (byte)0xbf) {
            skip = 3;
        }
        String text;
        try {
            text = charset.newDecoder().decode(ByteBuffer.wrap(data, skip, data.length - skip)).toString();
        } catch (CharacterCodingException e) {
            throw new IOException("Неверная кодировка. Сохраните TXT в UTF-8 или UTF-16 с BOM.");
        }
        if (text.length() > MAX_TEXT) throw new IOException("Извлечённый текст слишком велик.");
        if (text.codePoints().anyMatch(c -> Character.isISOControl(c) && c != 9 && c != 10 && c != 13))
            throw new IOException("TXT содержит недопустимые управляющие символы.");
        return text;
    }

    /** Ограничивает память и время разбора двоичного Word отдельным процессом. */
    private static String readLegacy(Path copy) throws IOException, InterruptedException {
        Path output = Files.createTempFile("topic-legacy-", ".txt");
        Process worker = null;
        try {
            String bin = System.getProperty("os.name").startsWith("Windows") ? "java.exe" : "java";
            String java = Path.of(System.getProperty("java.home"), "bin", bin).toString();
            worker = new ProcessBuilder(java, "-Xmx96m", "-cp", System.getProperty("java.class.path"),
                    LegacyReader.class.getName(), copy.toString())
                    .redirectOutput(output.toFile())
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            if (!worker.waitFor(12, TimeUnit.SECONDS)) throw new IOException("Превышено время чтения DOC.");
            if (worker.exitValue() != 0) throw new IOException("DOC повреждён, зашифрован или не поддерживается.");
            return Files.readString(output, StandardCharsets.UTF_8);
        } finally {
            if (worker != null && worker.isAlive()) {
                worker.destroyForcibly();
                worker.waitFor();
            }
            Files.deleteIfExists(output);
        }
    }
}
