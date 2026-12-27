package de.hohnepeople.keepadb;

import android.app.Activity;
import android.app.LocaleManager;
import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.Build;
import android.os.LocaleList;
import android.text.TextUtils;

import java.text.Collator;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Helper for managing in-app language selection and per-app locales. */
public final class KeepADBLocaleHelper {

    public static final class LanguageItem {
        public final String tag;
        public final String endonym;

        public LanguageItem(String tag, String endonym) {
            this.tag = tag;
            this.endonym = endonym;
        }
    }

    public static final LanguageItem[] SUPPORTED_LANGUAGES = new LanguageItem[]{
            new LanguageItem("", ""), // System default (resolved dynamically)
            new LanguageItem("en", "English"),
            new LanguageItem("de", "Deutsch"),
            new LanguageItem("es", "Español"),
            new LanguageItem("fr", "Français"),
            new LanguageItem("pt", "Português"),
            new LanguageItem("it", "Italiano"),
            new LanguageItem("nl", "Nederlands"),
            new LanguageItem("pl", "Polski"),
            new LanguageItem("uk", "Українська"),
            new LanguageItem("ru", "Русский"),
            new LanguageItem("tr", "Türkçe"),
            new LanguageItem("ar", "العربية"),
            new LanguageItem("hi", "हिन्दी"),
            new LanguageItem("bn", "বাংলা"),
            new LanguageItem("ur", "اردو"),
            new LanguageItem("fa", "فارسی"),
            new LanguageItem("zh-CN", "中文 (简体)"),
            new LanguageItem("zh-TW", "中文 (繁體)"),
            new LanguageItem("ja", "日本語"),
            new LanguageItem("ko", "한국어"),
            new LanguageItem("id", "Bahasa Indonesia"),
            new LanguageItem("vi", "Tiếng Việt"),
            new LanguageItem("ro", "Română"),
            new LanguageItem("sv", "Svenska"),
            new LanguageItem("el", "Ελληνικά"),
            new LanguageItem("fi", "Suomi"),
            new LanguageItem("ms", "Bahasa Melayu"),
            new LanguageItem("fil", "Filipino"),
            new LanguageItem("hr", "Hrvatski")
    };

    private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{M}+");
    private static final String SYSTEM_DEFAULT_ENGLISH = "system default";

    private KeepADBLocaleHelper() {}

    /**
     * Returns all non-default supported languages sorted deterministically by endonym using
     * {@link Locale#ROOT} collation, independent of the device or app locale.
     */
    static List<LanguageItem> getOrderedLanguages() {
        List<LanguageItem> ordered = new ArrayList<>(SUPPORTED_LANGUAGES.length - 1);
        for (LanguageItem item : SUPPORTED_LANGUAGES) {
            if (!item.tag.isEmpty()) {
                ordered.add(item);
            }
        }
        Collator collator = Collator.getInstance(Locale.ROOT);
        ordered.sort((a, b) -> {
            int cmp = collator.compare(a.endonym, b.endonym);
            if (cmp != 0) {
                return cmp;
            }
            return a.tag.compareToIgnoreCase(b.tag);
        });
        return Collections.unmodifiableList(ordered);
    }

    /**
     * Returns the display name of {@code tag} in the current app locale, title-casing a leading
     * lowercase code point when needed. Returns an empty string if the name is empty or matches
     * the language's endonym.
     */
    static String getLocalizedDisplayName(Context context, String tag) {
        if (tag == null || tag.isEmpty()) {
            return "";
        }
        String localized = getRawLocalizedDisplayName(context, tag);
        if (localized.isEmpty()) {
            return "";
        }
        String endonym = findEndonym(tag);
        if (!endonym.isEmpty()
                && normalizeSearchText(localized).equals(normalizeSearchText(endonym))) {
            return "";
        }
        return localized;
    }

    static String getEnglishDisplayName(String tag) {
        if (tag == null || tag.isEmpty()) {
            return "";
        }
        return Locale.forLanguageTag(tag).getDisplayName(Locale.ENGLISH);
    }

    static boolean matchesQuery(Context context, LanguageItem item, String query) {
        if (item == null) {
            return false;
        }
        String normalizedQuery = normalizeSearchText(query);
        if (normalizedQuery.isEmpty()) {
            return true;
        }
        if (containsNormalized(item.endonym, normalizedQuery)) {
            return true;
        }
        if (containsNormalized(getRawLocalizedDisplayName(context, item.tag), normalizedQuery)) {
            return true;
        }
        if (containsNormalized(getEnglishDisplayName(item.tag), normalizedQuery)) {
            return true;
        }
        if (containsNormalized(item.tag, normalizedQuery)) {
            return true;
        }
        if ("fil".equalsIgnoreCase(item.tag) && "tl".contains(normalizedQuery)) {
            return true;
        }
        return "id".equalsIgnoreCase(item.tag) && "in".contains(normalizedQuery);
    }

    static boolean matchesSystemDefault(Context context, String query) {
        String normalizedQuery = normalizeSearchText(query);
        if (normalizedQuery.isEmpty()) {
            return true;
        }
        if (context != null
                && containsNormalized(
                        context.getString(R.string.settings_language_system_default),
                        normalizedQuery)) {
            return true;
        }
        return containsNormalized(SYSTEM_DEFAULT_ENGLISH, normalizedQuery);
    }

    private static String getRawLocalizedDisplayName(Context context, String tag) {
        if (tag == null || tag.isEmpty()) {
            return "";
        }
        Locale appLocale = getCurrentLocale(context);
        String raw = Locale.forLanguageTag(tag).getDisplayName(appLocale);
        return capitalizeFirst(raw, appLocale);
    }

    private static Locale getCurrentLocale(Context context) {
        if (context != null) {
            LocaleList locales = context.getResources().getConfiguration().getLocales();
            if (!locales.isEmpty()) {
                return locales.get(0);
            }
        }
        return Locale.getDefault();
    }

    private static String findEndonym(String tag) {
        for (LanguageItem item : SUPPORTED_LANGUAGES) {
            if (!item.tag.isEmpty() && isMatchingLocaleTag(item.tag, tag)) {
                return item.endonym;
            }
        }
        return "";
    }

    private static String capitalizeFirst(String text, Locale locale) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        int firstCodePoint = text.codePointAt(0);
        if (!Character.isLowerCase(firstCodePoint)) {
            return text;
        }
        int charCount = Character.charCount(firstCodePoint);
        String first = new String(Character.toChars(firstCodePoint));
        return first.toUpperCase(locale) + text.substring(charCount);
    }

    private static boolean containsNormalized(String candidate, String normalizedQuery) {
        return normalizeSearchText(candidate).contains(normalizedQuery);
    }

    private static String normalizeSearchText(String text) {
        if (text == null) {
            return "";
        }
        String trimmed = text.trim();
        if (trimmed.isEmpty()) {
            return "";
        }
        String decomposed = Normalizer.normalize(trimmed, Normalizer.Form.NFD);
        String stripped = COMBINING_MARKS.matcher(decomposed).replaceAll("");
        return stripped.toLowerCase(Locale.ROOT);
    }

    public static String getSelectedLanguageTag(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            LocaleManager lm = context.getSystemService(LocaleManager.class);
            if (lm == null) {
                return "";
            }
            LocaleList locales = lm.getApplicationLocales();
            if (!locales.isEmpty()) {
                Locale primary = locales.get(0);
                return matchSupportedTag(primary.toLanguageTag());
            }
            // API 33+ deliberately does not migrate the pre-33 preference. The old value is
            // discarded so a later downgrade cannot resurrect a stale app-language choice.
            KeepADBPreferences.setAppLanguage(context, "");
            return "";
        }
        return KeepADBPreferences.getAppLanguage(context);
    }

    public static String getLanguageDisplayName(Context context, String tag) {
        if (tag == null || tag.isEmpty()) {
            return context.getString(R.string.settings_language_system_default);
        }
        for (LanguageItem item : SUPPORTED_LANGUAGES) {
            if (!item.tag.isEmpty() && isMatchingLocaleTag(item.tag, tag)) {
                return item.endonym;
            }
        }
        return Locale.forLanguageTag(tag).getDisplayName(Locale.forLanguageTag(tag));
    }

    public static void setAppLanguage(Activity activity, String languageTag) {
        String safeTag = languageTag == null ? "" : languageTag.trim();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            LocaleManager lm = activity.getSystemService(LocaleManager.class);
            if (lm == null) {
                return;
            }
            if (safeTag.isEmpty()) {
                lm.setApplicationLocales(LocaleList.getEmptyLocaleList());
            } else {
                lm.setApplicationLocales(LocaleList.forLanguageTags(safeTag));
            }
            // API 33+ owns the locale in LocaleManager; discard the pre-33 fallback value.
            KeepADBPreferences.setAppLanguage(activity, "");
            return;
        }

        KeepADBPreferences.setAppLanguage(activity, safeTag);
        // The placed widgets are drawn in the language chosen here; redraw them now (#912).
        KeepADBWidget.refreshAllState(activity);
        recreate(activity);
    }

    /**
     * Below API 33: recreates {@code activity} in the selected language. {@link Activity#recreate()}
     * keeps the window, and its decor view keeps the old layout direction, so set the new one (#1328).
     */
    static void recreate(Activity activity) {
        String tag = KeepADBPreferences.getAppLanguage(activity);
        Locale locale = tag == null || tag.isEmpty()
                ? Resources.getSystem().getConfiguration().getLocales().get(0)
                : Locale.forLanguageTag(tag);
        activity.getWindow().getDecorView().setLayoutDirection(
                TextUtils.getLayoutDirectionFromLocale(locale));
        activity.recreate();
    }

    public static Context wrapContext(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return context;
        }
        String tag = KeepADBPreferences.getAppLanguage(context);
        if (tag == null || tag.isEmpty()) {
            return context;
        }
        Locale locale = Locale.forLanguageTag(tag);
        Locale.setDefault(locale);
        Configuration config = new Configuration(context.getResources().getConfiguration());
        config.setLocale(locale);
        config.setLayoutDirection(locale);
        return context.createConfigurationContext(config);
    }

    static boolean isSelectedLanguageApplied(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return true;
        }
        String selectedTag = KeepADBPreferences.getAppLanguage(context);
        if (selectedTag == null || selectedTag.isEmpty()) {
            Locale current = context.getResources().getConfiguration().getLocales().get(0);
            Locale system = Resources.getSystem().getConfiguration().getLocales().get(0);
            return isMatchingLocaleTag(system.toLanguageTag(), current.toLanguageTag());
        }
        Locale current = context.getResources().getConfiguration().getLocales().get(0);
        return isMatchingLocaleTag(selectedTag, current.toLanguageTag());
    }

    public static String matchSupportedTag(String tag) {
        if (tag == null || tag.isEmpty()) {
            return "";
        }
        for (LanguageItem item : SUPPORTED_LANGUAGES) {
            if (!item.tag.isEmpty() && isMatchingLocaleTag(item.tag, tag)) {
                return item.tag;
            }
        }
        return tag;
    }

    private static String canonicalLanguage(Locale locale) {
        String lang = locale.getLanguage().toLowerCase(Locale.ROOT);
        // Mirror AOSP ResourceTypes.cpp langsAreEquivalent(): legacy tl maps to fil.
        return "tl".equals(lang) ? "fil" : lang;
    }

    private static boolean isMatchingLocaleTag(String supportedTag, String targetTag) {
        if (supportedTag.equalsIgnoreCase(targetTag)) {
            return true;
        }
        Locale supp = Locale.forLanguageTag(supportedTag);
        Locale targ = Locale.forLanguageTag(targetTag);
        if (!canonicalLanguage(supp).equals(canonicalLanguage(targ))) {
            return false;
        }
        if (!supp.getCountry().isEmpty()) {
            return supp.getCountry().equalsIgnoreCase(targ.getCountry());
        }
        return true;
    }
}
