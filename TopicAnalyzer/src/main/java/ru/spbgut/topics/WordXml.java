package ru.spbgut.topics;

import java.io.*;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.*;
import javax.xml.stream.*;

/** Извлечение текста основной части WordprocessingML без открытия вложений. */
final class WordXml {
    private static final String TRANSITIONAL = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";
    private static final String STRICT = "http://purl.oclc.org/ooxml/wordprocessingml/main";
    private static final int MAX_XML = 8 * 1024 * 1024;

    /** Ищет обязательные части и читает только основной XML. */
    static String read(Path copy) throws IOException {
        try (ZipFile zip = new ZipFile(copy.toFile())) {
            if (zip.size() > 1024) throw new IOException("Слишком много компонентов DOCX.");
            Set<String> names = new HashSet<>();
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                if (!names.add(entries.nextElement().getName())) throw new IOException("Повтор компонента DOCX.");
            }
            ZipEntry main = zip.getEntry("word/document.xml");
            if (main == null || !names.contains("[Content_Types].xml"))
                throw new IOException("Отсутствует структура DOCX.");
            if (main.getSize() > MAX_XML) throw new IOException("XML документа слишком велик.");
            try (InputStream in = zip.getInputStream(main)) {
                byte[] xml = in.readNBytes(MAX_XML + 1);
                if (xml.length > MAX_XML || xml.length != main.getSize()) throw new IOException("Размер XML недопустим.");
                CRC32 crc = new CRC32();
                crc.update(xml);
                if (crc.getValue() != main.getCrc()) throw new IOException("Нарушена целостность XML.");
                return extract(xml);
            }
        } catch (XMLStreamException | ZipException e) {
            throw new IOException("Неверная структура DOCX или XML.");
        }
    }

    /** Обрабатывает только текст внутри основного тела, сохраняя границы абзацев. */
    private static String extract(byte[] data) throws IOException, XMLStreamException {
        XMLInputFactory factory = XMLInputFactory.newDefaultFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        factory.setXMLResolver((pub, sys, base, ns) -> { throw new XMLStreamException("Внешняя ссылка."); });
        XMLStreamReader xml = factory.createXMLStreamReader(new ByteArrayInputStream(data));
        int depth = 0, body = 0, text = 0, excluded = 0;
        boolean seenBody = false;
        StringBuilder out = new StringBuilder();
        try {
            while (xml.hasNext()) {
                int event = xml.next();
                if (event == XMLStreamConstants.DTD) throw new IOException("DTD в DOCX запрещён.");
                if (event == XMLStreamConstants.START_ELEMENT) {
                    if (++depth > 128) throw new IOException("Слишком глубокая структура XML.");
                    boolean word = TRANSITIONAL.equals(xml.getNamespaceURI()) || STRICT.equals(xml.getNamespaceURI());
                    String tag = xml.getLocalName();
                    if (depth == 1 && !(word && tag.equals("document"))) throw new IOException("Ожидался документ Word.");
                    if (!word) continue;
                    if (depth == 2 && tag.equals("body")) {
                        if (seenBody) throw new IOException("Несколько основных частей.");
                        seenBody = true;
                        body = depth;
                    }
                    if (body == 0 || excluded != 0) continue;
                    if (Set.of("del", "moveFrom", "txbxContent").contains(tag)) excluded = depth;
                    else if (tag.equals("t")) text = depth;
                    else if (tag.equals("noBreakHyphen")) out.append('\u2011');
                    else if (tag.equals("tab")) out.append('\t');
                    else if (tag.equals("br") || tag.equals("cr")) out.append('\n');
                } else if (event == XMLStreamConstants.END_ELEMENT) {
                    if (body != 0 && excluded == 0 && "p".equals(xml.getLocalName())) out.append('\n');
                    if (depth == text) text = 0;
                    if (depth == excluded) excluded = 0;
                    if (depth == body) body = 0;
                    depth--;
                } else if ((event == XMLStreamConstants.CHARACTERS || event == XMLStreamConstants.CDATA)
                        && text != 0 && excluded == 0) {
                    out.append(xml.getTextCharacters(), xml.getTextStart(), xml.getTextLength());
                }
                if (out.length() > DocumentInput.MAX_TEXT) throw new IOException("Извлечённый текст слишком велик.");
            }
            if (!seenBody) throw new IOException("В DOCX отсутствует тело документа.");
            return out.toString();
        } finally {
            xml.close();
        }
    }
}
