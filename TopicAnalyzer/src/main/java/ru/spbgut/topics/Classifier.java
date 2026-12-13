package ru.spbgut.topics;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.*;
import java.util.stream.Collectors;

/** Подсчёт неперекрывающихся словарных признаков по шести темам. */
public final class Classifier {
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}_][\\p{L}\\p{M}\\p{N}_]*");
    private static final Pattern JOIN = Pattern.compile("[\\p{Zs}\\t]+");
    private final Dictionary dictionary;

    /** Создаёт анализатор с проверенным словарём. */
    public Classifier(Dictionary dictionary) {
        this.dictionary = dictionary;
    }

    /** Приводит текст к единому регистру и объединяет варианты е/ё. */
    static String normalize(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFC)
                .toLowerCase(Locale.ROOT).replace('ё', 'е');
    }

    /** Сканирует текст слева направо, отдавая приоритет двухсловному признаку. */
    public Result analyze(String input) {
        String text = normalize(input);
        Result result = new Result(dictionary.entries());
        Matcher words = WORD.matcher(text);
        String pending = null;
        int previousEnd = 0;
        while (words.find()) {
            result.words++;
            String current = words.group();
            if (pending != null) {
                boolean adjacent = JOIN.matcher(text).region(previousEnd, words.start()).matches();
                Dictionary.Entry pair = adjacent ? dictionary.pair(pending, current) : null;
                if (pair != null) {
                    result.record(pair, 2);
                    pending = null;
                    continue;
                }
                result.record(dictionary.single(pending), 1);
            }
            pending = current;
            previousEnd = words.end();
        }
        if (pending != null) result.record(dictionary.single(pending), 1);
        return result;
    }

    /** Счётчики документа и воспроизводимое правило выбора результата. */
    public static final class Result {
        private int words;
        private int covered;
        private int hits;
        private final Map<Dictionary.Entry,Integer> counts = new LinkedHashMap<>();
        private final Map<String,Integer> totals = new LinkedHashMap<>();

        /** Инициализирует и нулевые строки статистики. */
        Result(List<Dictionary.Entry> entries) {
            for (Dictionary.Entry entry : entries) {
                counts.put(entry, 0);
                totals.putIfAbsent(entry.topic, 0);
            }
        }

        /** Учитывает только найденный термин. */
        private void record(Dictionary.Entry entry, int length) {
            if (entry == null) return;
            hits++;
            covered += length;
            counts.merge(entry, 1, Integer::sum);
            totals.merge(entry.topic, 1, Integer::sum);
        }

        /** Возвращает тему или перечисляет все темы, разделившие максимум. */
        public String verdict() {
            if (hits == 0) return "Тема не определена";
            int best = Collections.max(totals.values());
            String names = totals.entrySet().stream()
                    .filter(e -> e.getValue() == best)
                    .map(Map.Entry::getKey).collect(Collectors.joining(", "));
            return names.contains(",") ? "Равенство: " + names : names;
        }

        /** Форматирует процент с определённым поведением при пустой выборке. */
        public static String percent(int part, int total) {
            return String.format(Locale.ROOT, "%.2f", total == 0 ? 0 : 100.0 * part / total);
        }

        /** Число токенов документа. */
        public int words() { return words; }
        /** Число токенов, занятых совпадениями. */
        public int covered() { return covered; }
        /** Число совпадений, включая целые выражения. */
        public int hits() { return hits; }
        /** Частоты для каждого термина словаря. */
        public Map<Dictionary.Entry,Integer> counts() { return Collections.unmodifiableMap(counts); }
        /** Суммы совпадений по темам. */
        public Map<String,Integer> totals() { return Collections.unmodifiableMap(totals); }
    }
}
