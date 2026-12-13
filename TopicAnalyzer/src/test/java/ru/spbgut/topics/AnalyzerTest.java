package ru.spbgut.topics;

import static org.junit.jupiter.api.Assertions.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Регрессия по тематике, форматам, границам и сохранности файлов. */
class AnalyzerTest {
    private Classifier classifier;
    @TempDir Path temp;

    @BeforeEach void load() throws IOException { classifier = new Classifier(Dictionary.load()); }

    @ParameterizedTest
    @CsvSource({"medicine,Медицина","history,История","code,Программирование",
            "network,Сети","crypto,Криптография","finance,Финансы"})
    void sixTopics(String fixture, String topic) throws Exception {
        assertEquals(topic, classifier.analyze(DocumentInput.read(Path.of("examples", fixture + ".txt"))).verdict());
    }

    @Test void compareDoc() throws Exception {
        var a = classifier.analyze(DocumentInput.read(Path.of("examples/medicine.doc")));
        var b = classifier.analyze(DocumentInput.read(Path.of("examples/medicine.txt")));
        assertEquals(b.counts(), a.counts());
        assertEquals(b.words(), a.words());
    }

    @Test void compareDocx() throws Exception {
        var a = classifier.analyze(DocumentInput.read(Path.of("examples/network.docx")));
        var b = classifier.analyze(DocumentInput.read(Path.of("examples/network.txt")));
        assertEquals(b.counts(), a.counts());
        assertEquals(b.words(), a.words());
    }

    @Test void wordNonBreakingHyphenMatchesPlainText() throws Exception {
        String txt = DocumentInput.read(Path.of("examples/bank-client.txt"));
        String docx = DocumentInput.read(Path.of("examples/bank-client.docx"));
        assertEquals("банк\u2011клиент\n", txt);
        assertEquals(txt, docx);
        var plain = classifier.analyze(txt);
        var word = classifier.analyze(docx);
        assertEquals("Финансы", word.verdict());
        assertEquals(2, word.words());
        assertEquals(1, word.hits());
        assertEquals(1, word.covered());
        assertEquals(plain.counts(), word.counts());
    }

    @Test void phraseDoesNotDoubleCount() {
        var r = classifier.analyze("сетевые пакеты и пакет");
        assertEquals(2, r.hits());
        assertEquals(3, r.covered());
        assertEquals(4, r.words());
    }

    @ParameterizedTest @ValueSource(strings={"сетевой. пакет","сетевой\nпакет","сетевой, пакет"})
    void boundaryEndsPhrase(String input) {
        var r = classifier.analyze(input);
        assertEquals(1, r.covered());
        assertEquals(1, r.hits());
    }

    @Test void unicodeAndCase() {
        assertEquals(2, classifier.analyze("Е\u0308лектрон банк БАНКОМ").hits());
        assertEquals("еж", Classifier.normalize("Е\u0308Ж"));
    }

    @Test void exactNotSubstring() {
        assertEquals(0, classifier.analyze("банкет банк2 мой_банк").hits());
    }

    @Test void tieAndZeroRows() {
        var r = classifier.analyze("врач банк");
        assertEquals("Равенство: Медицина, Финансы", r.verdict());
        assertEquals(96,r.counts().size());
        assertEquals("50.00",Classifier.Result.percent(1,2));
    }

    @ParameterizedTest @ValueSource(strings={"", "   ", "Окно и дождь", "!?."})
    void noEvidence(String input) {
        var r = classifier.analyze(input);
        assertEquals("Тема не определена", r.verdict());
        assertEquals(0,r.covered());
        assertEquals("0.00", Classifier.Result.percent(0,0));
    }

    @ParameterizedTest @ValueSource(strings={"UTF-8","UTF-16LE","UTF-16BE"})
    void bom(String encoding) throws IOException {
        byte[] data = ("\ufeffПациент").getBytes(encoding);
        assertEquals("Пациент",DocumentInput.decode(data));
    }

    @Test void invalidEncoding() {
        assertThrows(IOException.class, () -> DocumentInput.decode(new byte[]{(byte)0xff,0}));
    }

    @Test void binaryText() {
        assertThrows(IOException.class, () -> DocumentInput.decode(new byte[]{65,0,66}));
    }

    @Test void maxText() throws IOException {
        String limit = "а".repeat(DocumentInput.MAX_TEXT);
        assertEquals(limit.length(),DocumentInput.decode(limit.getBytes(StandardCharsets.UTF_8)).length());
        assertThrows(IOException.class, () -> DocumentInput.decode((limit+"а").getBytes(StandardCharsets.UTF_8)));
    }

    @Test void largeInput() throws IOException {
        Path file = temp.resolve("large.txt");
        Files.write(file, new byte[DocumentInput.MAX_FILE+1]);
        assertThrows(IOException.class, () -> DocumentInput.read(file));
    }

    @Test void directoryAndMissingFile() {
        assertThrows(IOException.class, () -> DocumentInput.read(temp));
        assertThrows(IOException.class, () -> DocumentInput.read(temp.resolve("none.docx")));
    }

    @ParameterizedTest @ValueSource(strings={"wrong.doc","wrong.docx","wrong.pdf"})
    void formatMismatch(String name) throws IOException {
        Path path = Files.writeString(temp.resolve(name), "пациент");
        assertThrows(IOException.class, () -> DocumentInput.read(path));
    }

    @Test void invalidXml() throws IOException {
        Path file = temp.resolve("broken.docx");
        try (ZipOutputStream z = new ZipOutputStream(Files.newOutputStream(file))) {
            z.putNextEntry(new ZipEntry("[Content_Types].xml"));
            z.closeEntry();
            z.putNextEntry(new ZipEntry("word/document.xml"));
            z.write("<broken>".getBytes(StandardCharsets.UTF_8));
        }
        assertThrows(IOException.class, () -> DocumentInput.read(file));
    }

    @Test void reportIsStandaloneAndCannotReplace() throws IOException {
        Path report = temp.resolve("result.html");
        var r = classifier.analyze("банк");
        Report.write(report, r);
        String original = Files.readString(report);
        assertTrue(original.contains("<meter"));
        assertTrue(original.contains("анализ крови"));
        assertEquals(96, original.split("<tr><td>", -1).length - 1 - 6);
        assertThrows(IOException.class, () -> Report.write(report, classifier.analyze("врач")));
        assertEquals(original,Files.readString(report));
    }

    @Test void concurrentReportsDoNotReplaceEachOther() throws Exception {
        Path path = temp.resolve("shared.html");
        var executor = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            java.util.concurrent.Callable<Boolean> write = () -> {
                try {
                    Report.write(path, classifier.analyze("банк"));
                    return true;
                } catch (IOException occupied) {
                    return false;
                }
            };
            var first = executor.submit(write);
            var second = executor.submit(write);
            assertNotEquals(first.get(), second.get());
            assertTrue(Files.readString(path).endsWith("</html>"));
        } finally {
            executor.shutdownNow();
        }
    }

    @Test void cliUsageAndFailure() {
        assertEquals(2,Main.run(new String[]{}));
        assertEquals(1,Main.run(new String[]{temp.resolve("нет.txt").toString()}));
    }
}
