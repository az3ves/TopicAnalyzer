package ru.spbgut.topics;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import org.apache.poi.hwpf.HWPFDocument;
import org.apache.poi.hwpf.usermodel.Range;

/** Изолированный обработчик основного текста Word 97–2003. */
public final class LegacyReader {
    /** Извлекает основной текст и выводит его в стандартный поток UTF-8. */
    public static void main(String[] args) throws IOException {
        try (InputStream stream = Files.newInputStream(Path.of(args[0]));
             HWPFDocument word = new HWPFDocument(stream)) {
            Range range = word.getRange();
            if (range.getEndOffset() - range.getStartOffset() > DocumentInput.MAX_TEXT)
                throw new IOException("Слишком длинный текст.");
            String text = Range.stripFields(range.text()).replace('\r', '\n').replace('\u0007', '\n');
            System.out.write(text.getBytes(StandardCharsets.UTF_8));
            System.out.flush();
            if (System.out.checkError()) throw new IOException("Ошибка передачи текста.");
        }
    }
}
