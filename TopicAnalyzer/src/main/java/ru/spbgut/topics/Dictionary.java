package ru.spbgut.topics;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Неизменяемый после загрузки индекс одиночных терминов и пар слов. */
public final class Dictionary {
    private final List<Entry> entries = new ArrayList<>();
    private final Map<String,Entry> singles = new HashMap<>();
    private final Map<String,Map<String,Entry>> pairs = new HashMap<>();

    /** Каноническое представление одного признака. */
    public static final class Entry {
        public final String topic;
        public final String term;

        /** Связывает термин с ровно одной тематикой. */
        Entry(String topic, String term) {
            this.topic = topic;
            this.term = term;
        }
    }

    /** Загружает словарь из ресурсов приложения. */
    public static Dictionary load() throws IOException {
        Dictionary result = new Dictionary();
        InputStream source = Dictionary.class.getResourceAsStream("/dictionary.tsv");
        if (source == null) throw new IOException("Словарь отсутствует.");
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(source, StandardCharsets.UTF_8))) {
            String row;
            while ((row = reader.readLine()) != null) result.add(row);
        }
        return result;
    }

    /** Проверяет строку и строит индексы форм, отклоняя неоднозначность. */
    private void add(String row) throws IOException {
        String[] fields = row.split("\t", -1);
        if (fields.length != 3) throw new IOException("Неверная строка словаря.");
        Entry entry = new Entry(fields[0], fields[1]);
        entries.add(entry);
        for (String form : (fields[1] + "|" + fields[2]).split("\\|")) {
            String[] words = Classifier.normalize(form).split(" ");
            if (words.length > 2 || words.length == 0) throw new IOException("Неверная длина признака.");
            Map<String,Entry> index = words.length == 1 ? singles :
                    pairs.computeIfAbsent(words[0], key -> new HashMap<>());
            Entry previous = index.putIfAbsent(words[words.length - 1], entry);
            if (previous != null && previous != entry) throw new IOException("Неоднозначная форма словаря.");
        }
    }

    /** Возвращает термин для одиночной формы. */
    Entry single(String word) { return singles.get(word); }
    /** Возвращает термин для двух последовательных форм. */
    Entry pair(String first, String second) {
        return pairs.getOrDefault(first, Collections.emptyMap()).get(second);
    }
    /** Возвращает термины в порядке словаря. */
    List<Entry> entries() { return Collections.unmodifiableList(entries); }
}
