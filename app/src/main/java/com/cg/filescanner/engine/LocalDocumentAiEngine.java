package com.cg.filescanner.engine;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 100% On-Device Document AI Engine.
 * Performs local document classification, entity extraction (dates, amounts, emails, phones),
 * and extractive summarization with zero network calls or third-party API disclosure.
 */
public final class LocalDocumentAiEngine {

    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("[a-zA-Z0-9._%+\\-]+@[a-zA-Z0-9.\\-]+\\.[a-zA-Z]{2,}");
    private static final Pattern PHONE_PATTERN =
            Pattern.compile("(?:\\+?\\d{1,3}[\\s\\-]?)?(?:\\(?\\d{3,5}\\)?[\\s\\-]?){2,3}\\d{3,4}");
    private static final Pattern AMOUNT_PATTERN =
            Pattern.compile("(?:₹|Rs\\.?|INR|\\$|USD|€|EUR)\\s?[0-9][0-9,]*(?:\\.\\d{1,2})?", Pattern.CASE_INSENSITIVE);
    private static final Pattern DATE_PATTERN =
            Pattern.compile("\\b(?:\\d{1,2}[/-]\\d{1,2}[/-]\\d{2,4}|\\d{1,2}\\s+(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)[a-z]*\\s+\\d{2,4})\\b", Pattern.CASE_INSENSITIVE);

    public static final class DocumentAnalysis {
        public final String category;
        public final String summary;
        public final List<String> dates;
        public final List<String> amounts;
        public final List<String> emails;
        public final List<String> phones;
        public final int wordCount;

        public DocumentAnalysis(String category, String summary, List<String> dates,
                                List<String> amounts, List<String> emails, List<String> phones,
                                int wordCount) {
            this.category = category;
            this.summary = summary;
            this.dates = dates;
            this.amounts = amounts;
            this.emails = emails;
            this.phones = phones;
            this.wordCount = wordCount;
        }

        public String formatReport() {
            StringBuilder sb = new StringBuilder();
            sb.append("Document Type: ").append(category).append(" (").append(wordCount).append(" words)\n\n");
            sb.append("AI Summary:\n").append(summary).append("\n");
            if (!amounts.isEmpty()) sb.append("\nAmounts: ").append(String.join(", ", amounts));
            if (!dates.isEmpty()) sb.append("\nDates: ").append(String.join(", ", dates));
            if (!emails.isEmpty()) sb.append("\nEmails: ").append(String.join(", ", emails));
            if (!phones.isEmpty()) sb.append("\nPhones: ").append(String.join(", ", phones));
            return sb.toString().trim();
        }
    }

    private LocalDocumentAiEngine() {
    }

    private static final String PREFS_NAME = "file_scanner_local_ai";
    private static final String KEY_TOKEN_WEIGHTS = "token_weights";
    private static final String KEY_ACTION_COUNTS = "action_counts";

    /**
     * Trains the on-device document classifier incrementally from user-processed documents.
     */
    public static void trainFromDocument(Context context, String text, String category) {
        if (context == null || text == null || category == null) return;
        final String[] tokens = text.toLowerCase(Locale.ROOT).split("[^a-z0-9]+");
        final Context appCtx = context.getApplicationContext();
        new Thread(() -> {
            try {
                SharedPreferences prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                JSONObject root = new JSONObject(prefs.getString(KEY_TOKEN_WEIGHTS, "{}"));
                JSONObject catObj = root.optJSONObject(category);
                if (catObj == null) catObj = new JSONObject();
                int updated = 0;
                for (String tok : tokens) {
                    if (tok.length() < 4 || updated > 40) continue;
                    catObj.put(tok, Math.min(50, catObj.optInt(tok, 0) + 1));
                    updated++;
                }
                root.put(category, catObj);
                prefs.edit().putString(KEY_TOKEN_WEIGHTS, root.toString()).apply();
            } catch (Exception ignored) {
            }
        }).start();
    }

    public static void recordActionUsage(Context context, String action) {
        if (context == null || action == null || action.trim().isEmpty()) return;
        final Context appCtx = context.getApplicationContext();
        final String key = action.trim().toLowerCase(Locale.ROOT);
        new Thread(() -> {
            try {
                SharedPreferences prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                JSONObject obj = new JSONObject(prefs.getString(KEY_ACTION_COUNTS, "{}"));
                obj.put(key, obj.optInt(key, 0) + 1);
                prefs.edit().putString(KEY_ACTION_COUNTS, obj.toString()).apply();
            } catch (Exception ignored) {
            }
        }).start();
    }

    public static String predictCategoryWithLocalModel(Context context, String text) {
        DocumentAnalysis base = analyze(text);
        if (context == null || text == null || !"General Document".equals(base.category)) {
            return base.category;
        }
        try {
            SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            JSONObject root = new JSONObject(prefs.getString(KEY_TOKEN_WEIGHTS, "{}"));
            String[] tokens = text.toLowerCase(Locale.ROOT).split("[^a-z0-9]+");
            String bestCat = base.category;
            int bestScore = 2; // minimum threshold
            Iterator<String> cats = root.keys();
            while (cats.hasNext()) {
                String cat = cats.next();
                JSONObject catObj = root.optJSONObject(cat);
                if (catObj == null) continue;
                int score = 0;
                for (String tok : tokens) {
                    if (tok.length() >= 4) score += catObj.optInt(tok, 0);
                }
                if (score > bestScore) {
                    bestScore = score;
                    bestCat = cat;
                }
            }
            return bestCat;
        } catch (Exception ignored) {
            return base.category;
        }
    }

    public static DocumentAnalysis analyze(String text) {
        if (text == null || text.trim().isEmpty()) {
            return new DocumentAnalysis("Empty Document", "No text available to analyze.",
                    new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), 0);
        }

        String trimmed = text.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        int wordCount = trimmed.split("\\s+").length;

        String category = classify(lower);
        List<String> dates = extractUnique(DATE_PATTERN, trimmed, 5);
        List<String> amounts = extractUnique(AMOUNT_PATTERN, trimmed, 5);
        List<String> emails = extractUnique(EMAIL_PATTERN, trimmed, 5);
        List<String> phones = extractUnique(PHONE_PATTERN, trimmed, 5);
        String summary = summarize(trimmed);

        return new DocumentAnalysis(category, summary, dates, amounts, emails, phones, wordCount);
    }

    private static String classify(String lower) {
        if (containsAny(lower, "invoice", "gst", "subtotal", "total due", "tax invoice", "bill to")) {
            return "Invoice / Tax Bill";
        }
        if (containsAny(lower, "receipt", "paid", "transaction id", "upi", "order #", "payment")) {
            return "Receipt / Payment";
        }
        if (containsAny(lower, "aadhaar", "passport", "pan card", "driving licence", "date of birth", "dob")) {
            return "Identity / KYC Document";
        }
        if (containsAny(lower, "agreement", "whereas", "hereby", "witnesseth", "jurisdiction", "terms and conditions")) {
            return "Legal / Contract";
        }
        if (containsAny(lower, "chapter", "lecture", "university", "exam", "syllabus", "definition")) {
            return "Academic / Study Notes";
        }
        return "General Document";
    }

    private static boolean containsAny(String text, String... keywords) {
        for (String kw : keywords) {
            if (text.contains(kw)) return true;
        }
        return false;
    }

    private static List<String> extractUnique(Pattern pattern, String text, int limit) {
        Set<String> set = new LinkedHashSet<>();
        Matcher m = pattern.matcher(text);
        while (m.find() && set.size() < limit) {
            String val = m.group().trim();
            if (val.length() >= 4) set.add(val);
        }
        return new ArrayList<>(set);
    }

    private static String summarize(String text) {
        String[] rawSentences = text.split("(?<=[.!?\\n])\\s+");
        List<String> candidates = new ArrayList<>();
        for (String s : rawSentences) {
            String clean = s.replaceAll("\\s+", " ").trim();
            if (clean.length() >= 20) candidates.add(clean);
        }
        if (candidates.isEmpty()) {
            return text.length() > 180 ? text.substring(0, 180) + "..." : text;
        }
        if (candidates.size() <= 2) {
            return String.join(" ", candidates);
        }
        // Score sentences by information density (non-stopword tokens + digits)
        int bestIdx = 0;
        int secondIdx = 1;
        double bestScore = -1;
        double secondScore = -1;
        for (int i = 0; i < candidates.size(); i++) {
            String s = candidates.get(i);
            double score = Math.min(s.length(), 140) * 0.1 + (s.matches(".*\\d+.*") ? 8.0 : 0.0);
            if (i == 0) score += 5.0; // lead sentence boost
            if (score > bestScore) {
                secondScore = bestScore;
                secondIdx = bestIdx;
                bestScore = score;
                bestIdx = i;
            } else if (score > secondScore) {
                secondScore = score;
                secondIdx = i;
            }
        }
        int first = Math.min(bestIdx, secondIdx);
        int second = Math.max(bestIdx, secondIdx);
        return candidates.get(first) + " " + candidates.get(second);
    }
}
