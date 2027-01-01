package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.LocaleList;

import androidx.test.core.app.ApplicationProvider;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.IllegalFormatException;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Runtime resource contracts backed by Android's compiled resource table. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBResourceContractTest {

    @Rule
    public final KeepADBNetworkResetRule keepADBNetworkResetRule = new KeepADBNetworkResetRule();
    private static final Pattern FORMAT_ARGUMENT = Pattern.compile(
            "%(?:(\\d+)\\$)?([-+# 0,(<]*)(\\d+)?(?:\\.(\\d+))?([tT])?([a-zA-Z%])");
    private static final Pattern STRING_RESOURCE = Pattern.compile(
            "(?m)^    resource 0x[0-9a-f]+ string/([^\\s]+)\\s*$");
    private static final Pattern RESOURCE_CONFIGURATION = Pattern.compile(
            "(?m)^      \\(([^)]*)\\)(?:\\s|$)");
    private static final Map<String, String> SUPPORTED_LOCALES = supportedLocales();
    /**
     * #690: brand strings are translatable="false" and live only in values/, so that the debug
     * overlay ("(DBG) KeepADB") applies to every locale. A locale bucket for one of these keys
     * would shadow that overlay again, hence the table must contain the default entry only.
     * {@code widget_label_adb_short} (#912, "ADB" on the 1x1 widget) is not a brand but follows the
     * same rule: it is never translated, so it is defined in values/ only.
     */
    private static final Set<String> BRAND_KEYS =
            Set.of("app_name", "title_keepadb", "tile_label", "widget_label_adb_short",
                    "onboarding_perm_browser_url");
    private static final int[] TRANSLATED_CONTRACTS = {
            R.string.notification_permission_panel_title,
            R.string.battery_optimization_body,
            R.string.back,
            R.string.advice_banner_text,
            R.string.settings_language_accessibility,
            R.string.background_location_status_missing_inactive,
            R.string.network_cause_unreadable_all_wifi,
            R.string.network_unreadable_permission_missing,
            R.string.network_unreadable_location_off,
            R.string.network_unreadable_identity_hidden
    };

    private final Context context = ApplicationProvider.getApplicationContext();
    private final Map<String, Object[]> formatArgumentWitnesses = formatArgumentWitnesses();
    private Map<String, Map<String, String>> compiledStrings;

    @Test
    public void everyGeneratedStringResolvesInEverySupportedLocale() throws Exception {
        for (String languageTag : SUPPORTED_LOCALES.keySet()) {
            Resources resources = resourcesFor(languageTag);
            for (Field field : stringResourceFields()) {
                int id = field.getInt(null);
                String bucket = BRAND_KEYS.contains(field.getName()) ? ""
                        : SUPPORTED_LOCALES.get(languageTag);
                String value = compiledValue(field.getName(), bucket);
                assertFalse(languageTag + " returned an empty value for " + field.getName(),
                        value.trim().isEmpty());
                assertEquals(languageTag + " changed format arguments for " + field.getName(),
                        formatArguments(compiledValue(field.getName(), "")), formatArguments(value));
                assertEquals(languageTag + "/" + field.getName() + " compiled/runtime mismatch",
                        value, resources.getString(id));
            }
        }
    }

    @Test
    public void warningCountUsesLocalizedQuantityForms() {
        assertEquals("Security warnings: 1 active reason",
                resourcesFor("en").getQuantityString(R.plurals.warnings_count, 1, 1));
        assertEquals("Security warnings: 2 active reasons",
                resourcesFor("en").getQuantityString(R.plurals.warnings_count, 2, 2));
        assertEquals("Security warnings: 5 active reasons",
                resourcesFor("en").getQuantityString(R.plurals.warnings_count, 5, 5));
        assertEquals("Security warnings: 11 active reasons",
                resourcesFor("en").getQuantityString(R.plurals.warnings_count, 11, 11));
        assertEquals("Security warnings: 21 active reasons",
                resourcesFor("en").getQuantityString(R.plurals.warnings_count, 21, 21));
        assertEquals("Sicherheitswarnungen: 1 aktiver Grund",
                resourcesFor("de").getQuantityString(R.plurals.warnings_count, 1, 1));
        assertEquals("Sicherheitswarnungen: 2 aktive Gründe",
                resourcesFor("de").getQuantityString(R.plurals.warnings_count, 2, 2));
        assertEquals("Sicherheitswarnungen: 5 aktive Gründe",
                resourcesFor("de").getQuantityString(R.plurals.warnings_count, 5, 5));
        assertEquals("Sicherheitswarnungen: 11 aktive Gründe",
                resourcesFor("de").getQuantityString(R.plurals.warnings_count, 11, 11));
        assertEquals("Sicherheitswarnungen: 21 aktive Gründe",
                resourcesFor("de").getQuantityString(R.plurals.warnings_count, 21, 21));
        assertEquals("Advertencias de seguridad: 1 motivo activo",
                resourcesFor("es").getQuantityString(R.plurals.warnings_count, 1, 1));
        assertEquals("Advertencias de seguridad: 2 motivos activos",
                resourcesFor("es").getQuantityString(R.plurals.warnings_count, 2, 2));
        assertEquals("Advertencias de seguridad: 5 motivos activos",
                resourcesFor("es").getQuantityString(R.plurals.warnings_count, 5, 5));
        assertEquals("Advertencias de seguridad: 11 motivos activos",
                resourcesFor("es").getQuantityString(R.plurals.warnings_count, 11, 11));
        assertEquals("Advertencias de seguridad: 21 motivos activos",
                resourcesFor("es").getQuantityString(R.plurals.warnings_count, 21, 21));
        assertEquals("Alertes de sécurité : 1 raison active",
                resourcesFor("fr").getQuantityString(R.plurals.warnings_count, 1, 1));
        assertEquals("Alertes de sécurité : 2 raisons actives",
                resourcesFor("fr").getQuantityString(R.plurals.warnings_count, 2, 2));
        assertEquals("Alertes de sécurité : 5 raisons actives",
                resourcesFor("fr").getQuantityString(R.plurals.warnings_count, 5, 5));
        assertEquals("Alertes de sécurité : 11 raisons actives",
                resourcesFor("fr").getQuantityString(R.plurals.warnings_count, 11, 11));
        assertEquals("Alertes de sécurité : 21 raisons actives",
                resourcesFor("fr").getQuantityString(R.plurals.warnings_count, 21, 21));
        assertEquals("Avisos de segurança: 1 motivo ativo",
                resourcesFor("pt").getQuantityString(R.plurals.warnings_count, 1, 1));
        assertEquals("Avisos de segurança: 2 motivos ativos",
                resourcesFor("pt").getQuantityString(R.plurals.warnings_count, 2, 2));
        assertEquals("Avisos de segurança: 5 motivos ativos",
                resourcesFor("pt").getQuantityString(R.plurals.warnings_count, 5, 5));
        assertEquals("Avisos de segurança: 11 motivos ativos",
                resourcesFor("pt").getQuantityString(R.plurals.warnings_count, 11, 11));
        assertEquals("Avisos de segurança: 21 motivos ativos",
                resourcesFor("pt").getQuantityString(R.plurals.warnings_count, 21, 21));
        assertEquals("Avvisi di sicurezza: 1 motivo attivo",
                resourcesFor("it").getQuantityString(R.plurals.warnings_count, 1, 1));
        assertEquals("Avvisi di sicurezza: 2 motivi attivi",
                resourcesFor("it").getQuantityString(R.plurals.warnings_count, 2, 2));
        assertEquals("Avvisi di sicurezza: 5 motivi attivi",
                resourcesFor("it").getQuantityString(R.plurals.warnings_count, 5, 5));
        assertEquals("Avvisi di sicurezza: 11 motivi attivi",
                resourcesFor("it").getQuantityString(R.plurals.warnings_count, 11, 11));
        assertEquals("Avvisi di sicurezza: 21 motivi attivi",
                resourcesFor("it").getQuantityString(R.plurals.warnings_count, 21, 21));
        assertEquals("Beveiligingswaarschuwingen: 1 actieve reden",
                resourcesFor("nl").getQuantityString(R.plurals.warnings_count, 1, 1));
        assertEquals("Beveiligingswaarschuwingen: 2 actieve redenen",
                resourcesFor("nl").getQuantityString(R.plurals.warnings_count, 2, 2));
        assertEquals("Beveiligingswaarschuwingen: 5 actieve redenen",
                resourcesFor("nl").getQuantityString(R.plurals.warnings_count, 5, 5));
        assertEquals("Beveiligingswaarschuwingen: 11 actieve redenen",
                resourcesFor("nl").getQuantityString(R.plurals.warnings_count, 11, 11));
        assertEquals("Beveiligingswaarschuwingen: 21 actieve redenen",
                resourcesFor("nl").getQuantityString(R.plurals.warnings_count, 21, 21));
        assertEquals("Ostrzeżenia bezpieczeństwa: 1 aktywna przyczyna",
                resourcesFor("pl").getQuantityString(R.plurals.warnings_count, 1, 1));
        assertEquals("Ostrzeżenia bezpieczeństwa: 2 aktywne przyczyny",
                resourcesFor("pl").getQuantityString(R.plurals.warnings_count, 2, 2));
        assertEquals("Ostrzeżenia bezpieczeństwa: 5 aktywnych przyczyn",
                resourcesFor("pl").getQuantityString(R.plurals.warnings_count, 5, 5));
        assertEquals("Ostrzeżenia bezpieczeństwa: 11 aktywnych przyczyn",
                resourcesFor("pl").getQuantityString(R.plurals.warnings_count, 11, 11));
        assertEquals("Ostrzeżenia bezpieczeństwa: 21 aktywnych przyczyn",
                resourcesFor("pl").getQuantityString(R.plurals.warnings_count, 21, 21));
        assertEquals("Попередження безпеки: 1 активна причина",
                resourcesFor("uk").getQuantityString(R.plurals.warnings_count, 1, 1));
        assertEquals("Попередження безпеки: 2 активні причини",
                resourcesFor("uk").getQuantityString(R.plurals.warnings_count, 2, 2));
        assertEquals("Попередження безпеки: 5 активних причин",
                resourcesFor("uk").getQuantityString(R.plurals.warnings_count, 5, 5));
        assertEquals("Попередження безпеки: 11 активних причин",
                resourcesFor("uk").getQuantityString(R.plurals.warnings_count, 11, 11));
        assertEquals("Попередження безпеки: 21 активна причина",
                resourcesFor("uk").getQuantityString(R.plurals.warnings_count, 21, 21));
        assertEquals("Предупреждения безопасности: 1 активная причина",
                resourcesFor("ru").getQuantityString(R.plurals.warnings_count, 1, 1));
        assertEquals("Предупреждения безопасности: 2 активные причины",
                resourcesFor("ru").getQuantityString(R.plurals.warnings_count, 2, 2));
        assertEquals("Предупреждения безопасности: 5 активных причин",
                resourcesFor("ru").getQuantityString(R.plurals.warnings_count, 5, 5));
        assertEquals("Предупреждения безопасности: 11 активных причин",
                resourcesFor("ru").getQuantityString(R.plurals.warnings_count, 11, 11));
        assertEquals("Предупреждения безопасности: 21 активная причина",
                resourcesFor("ru").getQuantityString(R.plurals.warnings_count, 21, 21));
        assertEquals("تحذيرات الأمان: ١ سبب نشط",
                resourcesFor("ar").getQuantityString(R.plurals.warnings_count, 1, 1));
        assertEquals("تحذيرات الأمان: سببان نشطان (٢)",
                resourcesFor("ar").getQuantityString(R.plurals.warnings_count, 2, 2));
        assertEquals("تحذيرات الأمان: ٥ أسباب نشطة",
                resourcesFor("ar").getQuantityString(R.plurals.warnings_count, 5, 5));
        assertEquals("تحذيرات الأمان: ١١ سببًا نشطًا",
                resourcesFor("ar").getQuantityString(R.plurals.warnings_count, 11, 11));
        assertEquals("تحذيرات الأمان: ٢١ سببًا نشطًا",
                resourcesFor("ar").getQuantityString(R.plurals.warnings_count, 21, 21));
        assertEquals("सुरक्षा चेतावनियाँ: 1 सक्रिय कारण",
                resourcesFor("hi").getQuantityString(R.plurals.warnings_count, 1, 1));
        assertEquals("सुरक्षा चेतावनियाँ: 2 सक्रिय कारण",
                resourcesFor("hi").getQuantityString(R.plurals.warnings_count, 2, 2));
        assertEquals("सुरक्षा चेतावनियाँ: 5 सक्रिय कारण",
                resourcesFor("hi").getQuantityString(R.plurals.warnings_count, 5, 5));
        assertEquals("सुरक्षा चेतावनियाँ: 11 सक्रिय कारण",
                resourcesFor("hi").getQuantityString(R.plurals.warnings_count, 11, 11));
        assertEquals("सुरक्षा चेतावनियाँ: 21 सक्रिय कारण",
                resourcesFor("hi").getQuantityString(R.plurals.warnings_count, 21, 21));
        assertEquals("নিরাপত্তা সতর্কতা: ১টি সক্রিয় কারণ",
                resourcesFor("bn").getQuantityString(R.plurals.warnings_count, 1, 1));
        assertEquals("নিরাপত্তা সতর্কতা: ২টি সক্রিয় কারণ",
                resourcesFor("bn").getQuantityString(R.plurals.warnings_count, 2, 2));
        assertEquals("নিরাপত্তা সতর্কতা: ৫টি সক্রিয় কারণ",
                resourcesFor("bn").getQuantityString(R.plurals.warnings_count, 5, 5));
        assertEquals("নিরাপত্তা সতর্কতা: ১১টি সক্রিয় কারণ",
                resourcesFor("bn").getQuantityString(R.plurals.warnings_count, 11, 11));
        assertEquals("নিরাপত্তা সতর্কতা: ২১টি সক্রিয় কারণ",
                resourcesFor("bn").getQuantityString(R.plurals.warnings_count, 21, 21));
        assertEquals("سیکیورٹی تنبیہات: 1 فعال وجہ",
                resourcesFor("ur").getQuantityString(R.plurals.warnings_count, 1, 1));
        assertEquals("سیکیورٹی تنبیہات: 2 فعال وجوہات",
                resourcesFor("ur").getQuantityString(R.plurals.warnings_count, 2, 2));
        assertEquals("سیکیورٹی تنبیہات: 5 فعال وجوہات",
                resourcesFor("ur").getQuantityString(R.plurals.warnings_count, 5, 5));
        assertEquals("سیکیورٹی تنبیہات: 11 فعال وجوہات",
                resourcesFor("ur").getQuantityString(R.plurals.warnings_count, 11, 11));
        assertEquals("سیکیورٹی تنبیہات: 21 فعال وجوہات",
                resourcesFor("ur").getQuantityString(R.plurals.warnings_count, 21, 21));
        assertEquals("هشدارهای امنیتی: ۱ دلیل فعال",
                resourcesFor("fa").getQuantityString(R.plurals.warnings_count, 1, 1));
        assertEquals("هشدارهای امنیتی: ۲ دلیل فعال",
                resourcesFor("fa").getQuantityString(R.plurals.warnings_count, 2, 2));
        assertEquals("هشدارهای امنیتی: ۵ دلیل فعال",
                resourcesFor("fa").getQuantityString(R.plurals.warnings_count, 5, 5));
        assertEquals("هشدارهای امنیتی: ۱۱ دلیل فعال",
                resourcesFor("fa").getQuantityString(R.plurals.warnings_count, 11, 11));
        assertEquals("هشدارهای امنیتی: ۲۱ دلیل فعال",
                resourcesFor("fa").getQuantityString(R.plurals.warnings_count, 21, 21));
        assertEquals("Güvenlik uyarıları: 1 etkin neden",
                resourcesFor("tr").getQuantityString(R.plurals.warnings_count, 1, 1));
        assertEquals("Güvenlik uyarıları: 2 etkin neden",
                resourcesFor("tr").getQuantityString(R.plurals.warnings_count, 2, 2));
        assertEquals("Güvenlik uyarıları: 5 etkin neden",
                resourcesFor("tr").getQuantityString(R.plurals.warnings_count, 5, 5));
        assertEquals("Güvenlik uyarıları: 11 etkin neden",
                resourcesFor("tr").getQuantityString(R.plurals.warnings_count, 11, 11));
        assertEquals("Güvenlik uyarıları: 21 etkin neden",
                resourcesFor("tr").getQuantityString(R.plurals.warnings_count, 21, 21));
        assertEquals("Peringatan keamanan: 1 alasan aktif",
                resourcesFor("id").getQuantityString(R.plurals.warnings_count, 1, 1));
        assertEquals("Peringatan keamanan: 2 alasan aktif",
                resourcesFor("id").getQuantityString(R.plurals.warnings_count, 2, 2));
        assertEquals("Peringatan keamanan: 5 alasan aktif",
                resourcesFor("id").getQuantityString(R.plurals.warnings_count, 5, 5));
        assertEquals("Peringatan keamanan: 11 alasan aktif",
                resourcesFor("id").getQuantityString(R.plurals.warnings_count, 11, 11));
        assertEquals("Peringatan keamanan: 21 alasan aktif",
                resourcesFor("id").getQuantityString(R.plurals.warnings_count, 21, 21));
        assertEquals("セキュリティ警告：有効な理由 1 件",
                resourcesFor("ja").getQuantityString(R.plurals.warnings_count, 1, 1));
        assertEquals("セキュリティ警告：有効な理由 2 件",
                resourcesFor("ja").getQuantityString(R.plurals.warnings_count, 2, 2));
        assertEquals("セキュリティ警告：有効な理由 5 件",
                resourcesFor("ja").getQuantityString(R.plurals.warnings_count, 5, 5));
        assertEquals("セキュリティ警告：有効な理由 11 件",
                resourcesFor("ja").getQuantityString(R.plurals.warnings_count, 11, 11));
        assertEquals("セキュリティ警告：有効な理由 21 件",
                resourcesFor("ja").getQuantityString(R.plurals.warnings_count, 21, 21));
        assertEquals("보안 경고: 활성 사유 1개",
                resourcesFor("ko").getQuantityString(R.plurals.warnings_count, 1, 1));
        assertEquals("보안 경고: 활성 사유 2개",
                resourcesFor("ko").getQuantityString(R.plurals.warnings_count, 2, 2));
        assertEquals("보안 경고: 활성 사유 5개",
                resourcesFor("ko").getQuantityString(R.plurals.warnings_count, 5, 5));
        assertEquals("보안 경고: 활성 사유 11개",
                resourcesFor("ko").getQuantityString(R.plurals.warnings_count, 11, 11));
        assertEquals("보안 경고: 활성 사유 21개",
                resourcesFor("ko").getQuantityString(R.plurals.warnings_count, 21, 21));
        assertEquals("Cảnh báo bảo mật: 1 lý do đang có",
                resourcesFor("vi").getQuantityString(R.plurals.warnings_count, 1, 1));
        assertEquals("Cảnh báo bảo mật: 2 lý do đang có",
                resourcesFor("vi").getQuantityString(R.plurals.warnings_count, 2, 2));
        assertEquals("Cảnh báo bảo mật: 5 lý do đang có",
                resourcesFor("vi").getQuantityString(R.plurals.warnings_count, 5, 5));
        assertEquals("Cảnh báo bảo mật: 11 lý do đang có",
                resourcesFor("vi").getQuantityString(R.plurals.warnings_count, 11, 11));
        assertEquals("Cảnh báo bảo mật: 21 lý do đang có",
                resourcesFor("vi").getQuantityString(R.plurals.warnings_count, 21, 21));
        assertEquals("安全警告：1 个有效原因",
                resourcesFor("zh-CN").getQuantityString(R.plurals.warnings_count, 1, 1));
        assertEquals("安全警告：2 个有效原因",
                resourcesFor("zh-CN").getQuantityString(R.plurals.warnings_count, 2, 2));
        assertEquals("安全警告：5 个有效原因",
                resourcesFor("zh-CN").getQuantityString(R.plurals.warnings_count, 5, 5));
        assertEquals("安全警告：11 个有效原因",
                resourcesFor("zh-CN").getQuantityString(R.plurals.warnings_count, 11, 11));
        assertEquals("安全警告：21 个有效原因",
                resourcesFor("zh-CN").getQuantityString(R.plurals.warnings_count, 21, 21));
        assertEquals("安全警告：1 個有效原因",
                resourcesFor("zh-TW").getQuantityString(R.plurals.warnings_count, 1, 1));
        assertEquals("安全警告：2 個有效原因",
                resourcesFor("zh-TW").getQuantityString(R.plurals.warnings_count, 2, 2));
        assertEquals("安全警告：5 個有效原因",
                resourcesFor("zh-TW").getQuantityString(R.plurals.warnings_count, 5, 5));
        assertEquals("安全警告：11 個有效原因",
                resourcesFor("zh-TW").getQuantityString(R.plurals.warnings_count, 11, 11));
        assertEquals("安全警告：21 個有效原因",
                resourcesFor("zh-TW").getQuantityString(R.plurals.warnings_count, 21, 21));
        assertEquals("Avertismente de securitate: 1 motiv activ",
                resourcesFor("ro").getQuantityString(R.plurals.warnings_count, 1, 1));
        assertEquals("Avertismente de securitate: 2 motive active",
                resourcesFor("ro").getQuantityString(R.plurals.warnings_count, 2, 2));
        assertEquals("Avertismente de securitate: 5 motive active",
                resourcesFor("ro").getQuantityString(R.plurals.warnings_count, 5, 5));
        assertEquals("Avertismente de securitate: 11 motive active",
                resourcesFor("ro").getQuantityString(R.plurals.warnings_count, 11, 11));
        assertEquals("Avertismente de securitate: 21 de motive active",
                resourcesFor("ro").getQuantityString(R.plurals.warnings_count, 21, 21));
        assertEquals("Säkerhetsvarningar: 1 aktiv orsak",
                resourcesFor("sv").getQuantityString(R.plurals.warnings_count, 1, 1));
        assertEquals("Säkerhetsvarningar: 2 aktiva orsaker",
                resourcesFor("sv").getQuantityString(R.plurals.warnings_count, 2, 2));
        assertEquals("Säkerhetsvarningar: 5 aktiva orsaker",
                resourcesFor("sv").getQuantityString(R.plurals.warnings_count, 5, 5));
        assertEquals("Säkerhetsvarningar: 11 aktiva orsaker",
                resourcesFor("sv").getQuantityString(R.plurals.warnings_count, 11, 11));
        assertEquals("Säkerhetsvarningar: 21 aktiva orsaker",
                resourcesFor("sv").getQuantityString(R.plurals.warnings_count, 21, 21));
        assertEquals("Προειδοποιήσεις ασφαλείας: 1 ενεργή αιτία",
                resourcesFor("el").getQuantityString(R.plurals.warnings_count, 1, 1));
        assertEquals("Προειδοποιήσεις ασφαλείας: 2 ενεργές αιτίες",
                resourcesFor("el").getQuantityString(R.plurals.warnings_count, 2, 2));
        assertEquals("Προειδοποιήσεις ασφαλείας: 5 ενεργές αιτίες",
                resourcesFor("el").getQuantityString(R.plurals.warnings_count, 5, 5));
        assertEquals("Προειδοποιήσεις ασφαλείας: 11 ενεργές αιτίες",
                resourcesFor("el").getQuantityString(R.plurals.warnings_count, 11, 11));
        assertEquals("Προειδοποιήσεις ασφαλείας: 21 ενεργές αιτίες",
                resourcesFor("el").getQuantityString(R.plurals.warnings_count, 21, 21));
        assertEquals("Turvallisuusvaroitukset: 1 aktiivinen syy",
                resourcesFor("fi").getQuantityString(R.plurals.warnings_count, 1, 1));
        assertEquals("Turvallisuusvaroitukset: 2 aktiivista syytä",
                resourcesFor("fi").getQuantityString(R.plurals.warnings_count, 2, 2));
        assertEquals("Turvallisuusvaroitukset: 5 aktiivista syytä",
                resourcesFor("fi").getQuantityString(R.plurals.warnings_count, 5, 5));
        assertEquals("Turvallisuusvaroitukset: 11 aktiivista syytä",
                resourcesFor("fi").getQuantityString(R.plurals.warnings_count, 11, 11));
        assertEquals("Turvallisuusvaroitukset: 21 aktiivista syytä",
                resourcesFor("fi").getQuantityString(R.plurals.warnings_count, 21, 21));
        assertEquals("Amaran keselamatan: 1 sebab aktif",
                resourcesFor("ms").getQuantityString(R.plurals.warnings_count, 1, 1));
        assertEquals("Amaran keselamatan: 2 sebab aktif",
                resourcesFor("ms").getQuantityString(R.plurals.warnings_count, 2, 2));
        assertEquals("Amaran keselamatan: 5 sebab aktif",
                resourcesFor("ms").getQuantityString(R.plurals.warnings_count, 5, 5));
        assertEquals("Amaran keselamatan: 11 sebab aktif",
                resourcesFor("ms").getQuantityString(R.plurals.warnings_count, 11, 11));
        assertEquals("Amaran keselamatan: 21 sebab aktif",
                resourcesFor("ms").getQuantityString(R.plurals.warnings_count, 21, 21));
        assertEquals("Mga babala sa seguridad: 1 aktibong dahilan",
                resourcesFor("fil").getQuantityString(R.plurals.warnings_count, 1, 1));
        assertEquals("Mga babala sa seguridad: 2 aktibong dahilan",
                resourcesFor("fil").getQuantityString(R.plurals.warnings_count, 2, 2));
        assertEquals("Mga babala sa seguridad: 5 aktibong dahilan",
                resourcesFor("fil").getQuantityString(R.plurals.warnings_count, 5, 5));
        assertEquals("Mga babala sa seguridad: 11 aktibong dahilan",
                resourcesFor("fil").getQuantityString(R.plurals.warnings_count, 11, 11));
        assertEquals("Mga babala sa seguridad: 21 aktibong dahilan",
                resourcesFor("fil").getQuantityString(R.plurals.warnings_count, 21, 21));
        assertEquals("Sigurnosna upozorenja: 1 aktivan razlog",
                resourcesFor("hr").getQuantityString(R.plurals.warnings_count, 1, 1));
        assertEquals("Sigurnosna upozorenja: 2 aktivna razloga",
                resourcesFor("hr").getQuantityString(R.plurals.warnings_count, 2, 2));
        assertEquals("Sigurnosna upozorenja: 5 aktivnih razloga",
                resourcesFor("hr").getQuantityString(R.plurals.warnings_count, 5, 5));
        assertEquals("Sigurnosna upozorenja: 11 aktivnih razloga",
                resourcesFor("hr").getQuantityString(R.plurals.warnings_count, 11, 11));
        assertEquals("Sigurnosna upozorenja: 21 aktivan razlog",
                resourcesFor("hr").getQuantityString(R.plurals.warnings_count, 21, 21));
    }

    @Test
    public void repairedTurkishPermissionGuidanceContainsOneInstruction() throws Exception {
        assertEquals("İzin eksik. PC’den bir kez çalıştırın:\n"
                        + "adb shell pm grant %1$s android.permission.WRITE_SECURE_SETTINGS",
                compiledValue("permission_error_toast", "tr"));
    }

    @Test
    public void permissionGuidancePreservesCompiledLineBreaksInEveryLocale() throws Exception {
        String defaultValue = compiledValue("permission_error_toast", "");
        assertEquals("The default permission guidance must contain one line break", 1,
                countLineBreaks(defaultValue));
        for (String languageTag : SUPPORTED_LOCALES.keySet()) {
            assertEquals(languageTag + " changed the compiled permission guidance line breaks",
                    countLineBreaks(defaultValue),
                    countLineBreaks(compiledValue("permission_error_toast",
                            SUPPORTED_LOCALES.get(languageTag))));
        }
    }

    private int countLineBreaks(String value) {
        int count = 0;
        for (int i = 0; i < value.length(); i++) {
            if (value.charAt(i) == '\n') count++;
        }
        return count;
    }

    /**
     * Checks the linked binary resource table rather than comparing rendered text with English.
     * This is the provenance contract: every generated string key has an actual entry in every
     * supported locale bucket, including Indonesian's legacy {@code in} resource qualifier.
     * The selectable language tag remains {@code id}; both compiled provenance and runtime
     * selection are required, so English fallback cannot pass as a translated resource.
     */
    @Test
    public void compiledResourceTableContainsEveryStringKeyInEveryLocaleBucket()
            throws Exception {
        Map<String, Set<String>> configurations = parseStringConfigurations(runAapt2Dump());
        Field[] fields = stringResourceFields();
        assertEquals("The compiled table must expose every generated string key", fields.length,
                configurations.size());

        for (Field field : fields) {
            Set<String> actual = configurations.get(field.getName());
            assertTrue("Missing compiled string resource " + field.getName(), actual != null);
            assertTrue("Missing default value for " + field.getName(), actual.contains(""));
            if (BRAND_KEYS.contains(field.getName())) {
                assertEquals("Brand string " + field.getName()
                        + " must be defined in values/ only (#690)", Set.of(""), actual);
                continue;
            }
            for (String localeTag : SUPPORTED_LOCALES.values()) {
                assertTrue("Missing " + localeTag + " entry for " + field.getName(),
                        actual.contains(localeTag));
            }
        }
    }

    /**
     * #643: the three identity-unavailable texts must name the permanent fix, the system option
     * "Allow all the time" in that locale's own wording (the same wording the background
     * location panel uses), not only "reopen the app".
     */
    @Test
    public void identityUnavailableTextsNameTheAllowAllTheTimeOptionInEveryLocale()
            throws Exception {
        Map<String, String> phrases = new LinkedHashMap<>();
        phrases.put("", "Allow all the time");
        phrases.put("de", "Immer zulassen");
        phrases.put("es", "Permitir todo el tiempo");
        phrases.put("fr", "Toujours autoriser");
        phrases.put("pt", "Permitir o tempo todo");
        phrases.put("it", "Consenti sempre");
        phrases.put("nl", "Altijd toestaan");
        phrases.put("pl", "Zezwalaj zawsze");
        phrases.put("uk", "Дозволити завжди");
        phrases.put("ru", "Разрешить в любом режиме");
        phrases.put("tr", "Her zaman izin ver");
        phrases.put("ar", "السماح طوال الوقت");
        phrases.put("hi", "हर समय अनुमति दें");
        phrases.put("bn", "সর্বদা অনুমতি দিন");
        phrases.put("ur", "ہر وقت اجازت دیں");
        phrases.put("fa", "همیشه مجاز");
        phrases.put("zh-CN", "始终允许");
        phrases.put("zh-TW", "一律允許");
        phrases.put("ja", "常に許可");
        phrases.put("ko", "항상 허용");
        phrases.put("id", "Izinkan sepanjang waktu");
        phrases.put("vi", "Luôn cho phép");
        phrases.put("ro", "Permite întotdeauna");
        phrases.put("sv", "Tillåt alltid");
        phrases.put("el", "Να επιτρέπεται πάντα");
        phrases.put("fi", "Salli aina");
        phrases.put("ms", "Benarkan sepanjang masa");
        phrases.put("fil", "Payagan sa lahat ng oras");
        phrases.put("hr", "Dopusti cijelo vrijeme");
        String[] names = {"network_prompt_identity_unavailable_text",
                "settings_trusted_network_status_identity_unavailable",
                "network_unreadable_identity_hidden",
                "status_off_keep_alive_blocked_identity_unavailable"};
        for (Map.Entry<String, String> phrase : phrases.entrySet()) {
            String qualifier = phrase.getKey().isEmpty() ? ""
                    : SUPPORTED_LOCALES.get(phrase.getKey());
            for (String name : names) {
                assertTrue(phrase.getKey() + "/" + name + " must mention '" + phrase.getValue() + "'",
                        compiledValue(name, qualifier).contains(phrase.getValue()));
            }
        }
    }

    /**
     * #654 visual acceptance: the all-networks cause used to quote a truncated mode name ("Only
     * allowed ...") that matched no visible label once the Wi-Fi-name matching renamed the option
     * to "Allowed access points and Wi-Fi names". The cause names no allowed mode at all; no
     * locale may quote a truncated mode name again. (#769: the list-inactive hint is gone.)
     */
    @Test
    public void modeHintsNeverQuoteATruncatedModeNameInAnyLocale() throws Exception {
        String[] names = {"network_cause_all_wifi"};
        Map<String, String> locales = new LinkedHashMap<>(SUPPORTED_LOCALES);
        locales.put("default", "");
        for (Map.Entry<String, String> locale : locales.entrySet()) {
            for (String name : names) {
                String value = compiledValue(name, locale.getValue());
                assertFalse(locale.getKey() + "/" + name + " quotes a truncated mode name: " + value,
                        value.contains("\u2026") || value.contains("..."));
            }
        }
    }

    /** #660: these explanations must stay independent of either selectable mode label. */
    @Test
    public void backgroundAccessGuidanceNeverQuotesAModeLabelInAnyLocale() throws Exception {
        String[] names = {"background_location_status_missing_inactive",
                "network_cause_unreadable_all_wifi"};
        String[] modeLabels = {"network_mode_option_aps", "network_mode_option_aps_names"};
        String[] englishModeLabels = {"Only allowed access points",
                "Allowed access points and Wi-Fi names", "Only trusted access points",
                "Trusted access points and Wi-Fi names"};
        Map<String, String> locales = new LinkedHashMap<>(SUPPORTED_LOCALES);
        locales.put("default", "");

        for (Map.Entry<String, String> locale : locales.entrySet()) {
            for (String name : names) {
                String value = compiledValue(name, locale.getValue());
                for (String modeLabel : modeLabels) {
                    String label = compiledValue(modeLabel, locale.getValue());
                    assertFalse(locale.getKey() + "/" + name + " quotes the mode label '"
                                    + label + "': " + value,
                            value.contains(label));
                }
                for (String label : englishModeLabels) {
                    assertFalse(locale.getKey() + "/" + name + " quotes an English mode label: "
                                    + value,
                            value.contains(label));
                }
            }
        }
    }

    /**
     * #730: the rename dialog title shows the entry number in brackets like the access point
     * list, never as "#n". Read from the compiled table so every locale bucket is checked.
     */
    @Test
    public void renameTitleShowsTheNumberInBracketsWithoutHashInEveryLocale() throws Exception {
        List<String> locales = new ArrayList<>(SUPPORTED_LOCALES.values());
        locales.add("");
        for (String locale : locales) {
            String value = compiledValue("network_ap_rename_title", locale);
            assertFalse("Rename title of '" + locale + "' still contains a hash: " + value,
                    value.contains("#"));
            assertTrue("Rename title of '" + locale + "' lacks the bracketed number: " + value,
                    value.contains("(%1$d)"));
        }
    }

    @Test
    public void translatedContractStringsDoNotSilentlyFallBackToEnglishWhereRuntimeCanSelectThem()
            throws Exception {
        for (String languageTag : SUPPORTED_LOCALES.keySet()) {
            for (int id : TRANSLATED_CONTRACTS) {
                String name = context.getResources().getResourceEntryName(id);
                assertNotEquals(languageTag + " fell back to the default value for "
                                + name,
                        compiledValue(name, ""), compiledValue(name, SUPPORTED_LOCALES.get(languageTag)));
            }
        }
    }

    @Test
    public void formattedAccessibilityStringsAcceptArgumentsInEveryLocale() throws Exception {
        Set<String> formattedResources = new LinkedHashSet<>();
        for (Field field : stringResourceFields()) {
            String name = field.getName();
            String defaultValue = compiledValue(name, "");
            if (formatArguments(defaultValue).isEmpty()) continue;
            formattedResources.add(name);

            Object[] arguments = formatArgumentWitnesses.get(name);
            assertTrue("Missing real-argument witness for " + name, arguments != null);
            assertEquals(name + " witness must cover every argument position",
                    highestArgumentIndex(formatArguments(defaultValue)), arguments.length);
            assertFormats("default", name, defaultValue, arguments);
            for (String languageTag : SUPPORTED_LOCALES.keySet()) {
                assertFormats(languageTag, name,
                        compiledValue(name, SUPPORTED_LOCALES.get(languageTag)), arguments);
            }
        }
        assertEquals("Every formatted compiled resource needs a real-argument witness",
                formattedResources, new LinkedHashSet<>(formatArgumentWitnesses.keySet()));
    }

    @Test
    public void indonesianRuntimeUsesCompiledTranslationAndDumpDecodingMatchesDefault()
            throws Exception {
        Resources indonesian = resourcesFor("id");
        for (Field field : stringResourceFields()) {
            assertEquals("Default dump decoding must match Android for " + field.getName(),
                    context.getString(field.getInt(null)), compiledValue(field.getName(), ""));
            String bucket = BRAND_KEYS.contains(field.getName()) ? "" : "in";
            assertEquals("Indonesian runtime must select its compiled translation",
                    compiledValue(field.getName(), bucket), indonesian.getString(field.getInt(null)));
        }
        assertNotEquals(compiledValue("settings_language_accessibility", ""),
                compiledValue("settings_language_accessibility", "in"));
    }

    @Test
    public void compiledStringParserNormalizesCrlfLineEndings() {
        String dump = ""
                + "  type string id=01 entryCount=2\r\n"
                + "    resource 0x7f0e0001 string/action_settings\r\n"
                + "      () \"Settings\"\r\n"
                + "      (de) \"Einstellungen\"\r\n"
                + "    resource 0x7f0e0002 string/multiline_note\r\n"
                + "      () \"Line one\r\n"
                + "      Line two\"\r\n"
                + "  type layout id=02 entryCount=0\r\n";
        Map<String, Map<String, String>> parsed = parseCompiledStrings(dump);
        assertEquals("\"Settings\"", parsed.get("action_settings").get(""));
        assertEquals("\"Einstellungen\"", parsed.get("action_settings").get("de"));
        assertEquals("\"Line one\nLine two\"", parsed.get("multiline_note").get(""));

        Map<String, Set<String>> configs = parseStringConfigurations(normalizeLineEndings(dump));
        assertEquals(Set.of("", "de"), configs.get("action_settings"));
        assertEquals(Set.of(""), configs.get("multiline_note"));
    }

    private String compiledValue(String name, String locale) throws Exception {
        return compiledValue(name, locale, new LinkedHashSet<>());
    }

    private String compiledValue(String name, String locale, Set<String> visited) throws Exception {
        assertTrue("Cyclic compiled string alias: " + name, visited.add(name));
        if (compiledStrings == null) {
            compiledStrings = parseCompiledStrings(runAapt2Dump());
        }
        Map<String, String> values = compiledStrings.get(name);
        assertTrue("Missing compiled string " + name, values != null);
        assertTrue("Missing compiled value " + locale + "/" + name, values.containsKey(locale));
        String raw = values.get(locale);
        if (raw.startsWith("@string/")) {
            return compiledValue(raw.substring("@string/".length()), locale, visited);
        }
        assertTrue("Unsupported AAPT2 string encoding: " + locale + "/" + name,
                raw.startsWith("\"") && raw.endsWith("\""));
        return raw.substring(1, raw.length() - 1);
    }

    private Map<String, Map<String, String>> parseCompiledStrings(String rawDump) {
        String dump = normalizeLineEndings(rawDump);
        Map<String, Map<String, String>> parsed = new LinkedHashMap<>();
        Matcher resource = STRING_RESOURCE.matcher(dump);
        Pattern entry = Pattern.compile("(?ms)^      \\(([^)]*)\\) (.*?)(?=\\n      \\(|\\s*\\z)");
        while (resource.find()) {
            int end = dump.indexOf("\n    resource ", resource.end());
            int nextType = dump.indexOf("\n  type ", resource.end());
            if (nextType >= 0 && (end < 0 || nextType < end)) end = nextType;
            String block = dump.substring(resource.end(), end < 0 ? dump.length() : end);
            Map<String, String> values = new LinkedHashMap<>();
            Matcher value = entry.matcher(block);
            // AAPT2 indents continuation lines by six spaces. The all-key runtime
            // comparisons guard this dump-format dependency, including multiline text.
            while (value.find()) {
                values.put(value.group(1), value.group(2).replace("\n      ", "\n"));
            }
            parsed.put(resource.group(1), values);
        }
        return parsed;
    }

    private static String normalizeLineEndings(String text) {
        return text.replace("\r\n", "\n").replace('\r', '\n');
    }

    private Resources resourcesFor(String languageTag) {
        Configuration configuration = new Configuration(context.getResources().getConfiguration());
        configuration.setLocales(new LocaleList(Locale.forLanguageTag(languageTag)));
        return context.createConfigurationContext(configuration).getResources();
    }

    private Field[] stringResourceFields() throws IllegalAccessException {
        List<Field> fields = new ArrayList<>();
        for (Field field : R.string.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) && field.getType() == int.class) {
                fields.add(field);
            }
        }
        return fields.toArray(new Field[0]);
    }

    private List<FormatArgument> formatArguments(String value) {
        List<FormatArgument> result = new ArrayList<>();
        Matcher matcher = FORMAT_ARGUMENT.matcher(value);
        int nextImplicitArgument = 1;
        int previousArgument = 0;
        while (matcher.find()) {
            char conversion = matcher.group(6).charAt(0);
            if (conversion == '%' || conversion == 'n') continue;

            int argument;
            if (matcher.group(2).indexOf('<') >= 0) {
                if (previousArgument == 0) {
                    throw new IllegalArgumentException("Relative format argument without predecessor: "
                            + matcher.group());
                }
                argument = previousArgument;
            } else if (matcher.group(1) != null) {
                argument = Integer.parseInt(matcher.group(1));
            } else {
                argument = nextImplicitArgument++;
            }
            if (argument < 1) {
                throw new IllegalArgumentException("Format argument indexes start at 1: "
                        + matcher.group());
            }
            previousArgument = argument;
            String type = (matcher.group(5) == null ? "" : matcher.group(5)) + conversion;
            result.add(new FormatArgument(argument, type, matcher.group()));
        }
        return result;
    }

    private int highestArgumentIndex(List<FormatArgument> arguments) {
        int highest = 0;
        for (FormatArgument argument : arguments) highest = Math.max(highest, argument.index);
        return highest;
    }

    private void assertFormats(String languageTag, String name, String value, Object[] arguments) {
        Locale locale = "default".equals(languageTag)
                ? Locale.ROOT : Locale.forLanguageTag(languageTag);
        try {
            String.format(locale, value, arguments);
        } catch (IllegalFormatException exception) {
            throw new AssertionError(languageTag + "/" + name
                    + " cannot be formatted with its real arguments", exception);
        }
    }

    private Map<String, Object[]> formatArgumentWitnesses() {
        Map<String, Object[]> result = new LinkedHashMap<>();
        String stringWitness = context.getPackageName();
        int integerWitness = context.getApplicationInfo().uid;
        long longWitness = integerWitness;
        result.put("warnings_close", new Object[] {stringWitness});
        result.put("ui_info_details", new Object[] {stringWitness});
        for (String name : new String[] {"privacy_preview_app", "privacy_preview_notifications",
                "privacy_preview_lockscreen", "privacy_preview_widgets", "privacy_preview_app_hidden",
                "privacy_preview_lock_visible"}) {
            result.put(name, new Object[] {stringWitness});
        }
        // #1465: the Home shortcuts.
        result.put("home_shortcuts_numbered", new Object[] {1, stringWitness});
        for (String name : new String[] {"home_shortcuts_move_up", "home_shortcuts_move_down",
                "home_shortcut_time_left", "home_shortcut_open_spoken",
                "home_shortcut_timer_start_spoken", "home_shortcut_timer_running_spoken"}) {
            result.put(name, new Object[] {stringWitness});
        }
        result.put("home_shortcut_unavailable_spoken", new Object[] {stringWitness, stringWitness});
        result.put("settings_search_required_first", new Object[] {stringWitness});
        result.put("settings_search_turn_off_first", new Object[] {stringWitness});
        result.put("selfpair_done_removable", new Object[] {"AA:BB:CC", "KeepADB"});
        result.put("fixed_port_pair_done", new Object[] {"Check status.", "AA:BB:CC"});
        result.put("fixed_port_status_active", new Object[] {5555});
        // #1119/#1120: the duration words from the pairing_timeout_days/hours plurals.
        result.put("reset_key_stored", new Object[] {"AA:BB:CC"});
        result.put("reset_key_expires", new Object[] {"7 days"});
        result.put("pairing_timeout_status_after", new Object[] {"7 days"});
        result.put("pairing_hint", new Object[] {"7 days"});
        result.put("connect_help_expiry", new Object[] {"7 days"});
        result.put("fixed_port_status_not_active", new Object[] {stringWitness});
        result.put("fixed_port_status_not_active_short", new Object[] {stringWitness});
        result.put("fixed_port_teardown_failed_text", new Object[] {5555});
        result.put("endpoint_fixed_port_format", new Object[] {stringWitness});
        result.put("endpoint_fixed_port_short_format", new Object[] {stringWitness});
        result.put("warnings_closed", new Object[] {stringWitness});
        result.put("profile_title", new Object[] {1});
        result.put("profile_timer_help", new Object[] {stringWitness});
        result.put("profile_add_tile_manual", new Object[] {stringWitness});
        result.put("profile_fixed_port_help", new Object[] {5555});
        result.put("profile_fixed_port_confirmed", new Object[] {5555});
        result.put("profile_fixed_port_confirm_title", new Object[] {stringWitness});
        result.put("profile_fixed_port_confirm_prompt", new Object[] {5555});
        result.put("profile_fixed_port_skipped_toast", new Object[] {stringWitness});
        result.put("profile_fixed_port_identity_toast", new Object[] {stringWitness});
        result.put("settings_profiles_summary", new Object[] {1, 3});
        result.put("settings_value_fixed_port", new Object[] {5555});
        result.put("settings_value_timer_default", new Object[] {stringWitness});
        result.put("settings_value_privacy", new Object[] {1, 4});
        result.put("onboarding_step_counter", new Object[] {integerWitness, integerWitness});
        result.put("onboarding_pane_title", new Object[] {integerWitness, integerWitness, stringWitness});
        result.put("onboarding_settings_summary", new Object[] {stringWitness, stringWitness});
        result.put("purpose_change_trust", new Object[] {stringWitness});
        result.put("purpose_change_timer", new Object[] {stringWitness});
        result.put("purpose_change_shortcut", new Object[] {stringWitness});
        result.put("purpose_change_shortcut_replaces", new Object[] {stringWitness});
        result.put("purpose_change_start_timer", new Object[] {stringWitness});
        result.put("purpose_change_limit_timer", new Object[] {stringWitness});
        result.put("purpose_start_no_reason", new Object[] {stringWitness});
        result.put("purpose_done_failed", new Object[] {stringWitness});
        result.put("purpose_resume_body", new Object[] {stringWitness});
        result.put("purpose_offer_body", new Object[] {stringWitness});
        result.put("purpose_preview_shortcuts", new Object[] {stringWitness});
        result.put("purpose_start_stops", new Object[] {stringWitness});
        result.put("purpose_done_no_start", new Object[] {stringWitness});
        result.put("onboarding_summary_system_missing", new Object[] {stringWitness});
        result.put("widget_config_move_up", new Object[] {stringWitness});
        result.put("widget_config_move_down", new Object[] {stringWitness});
        result.put("widget_description_format", new Object[] {stringWitness, stringWitness});
        result.put("selfpair_optional_result_line", new Object[] {stringWitness, stringWitness});
        result.put("widget_description_port_format", new Object[] {stringWitness, integerWitness});
        result.put("overview_last_delivery", new Object[] {stringWitness});
        result.put("overview_last_delivery_short", new Object[] {stringWitness});
        result.put("webhook_alert_status_since", new Object[] {stringWitness, stringWitness});
        result.put("webhook_alert_status_never", new Object[] {stringWitness});
        result.put("report_history_retry", new Object[] {integerWitness, integerWitness});
        result.put("report_history_retry_open", new Object[] {integerWitness});
        result.put("report_history_outcome_error", new Object[] {stringWitness});
        result.put("endpoint_port_only", new Object[] {integerWitness});
        result.put("permission_error_toast", new Object[] {stringWitness});
        result.put("notification_title_active", new Object[] {stringWitness});
        result.put("notification_title_disabled", new Object[] {stringWitness});
        result.put("notification_title_searching", new Object[] {stringWitness});
        result.put("notification_text_webhook_synced", new Object[] {stringWitness});
        result.put("notification_text_webhook_last_success", new Object[] {stringWitness});
        result.put("notification_permission_missing_title", new Object[] {stringWitness});
        result.put("tile_permission_error", new Object[] {stringWitness});
        result.put("setup_command", new Object[] {stringWitness});
        result.put("setup_command_multi", new Object[] {stringWitness});
        result.put("endpoint_port_at_ip", new Object[] {integerWitness, stringWitness});
        result.put("settings_trusted_network_added_toast", new Object[] {stringWitness});
        result.put("network_prompt_text", new Object[] {stringWitness, stringWitness});
        result.put("network_prompt_security_text", new Object[] {stringWitness, stringWitness});
        result.put("network_decision_comfort_note", new Object[] {stringWitness});
        result.put("network_decision_block_name", new Object[] {stringWitness});
        // #762: the Networks list.
        for (String key : new String[] {"networks_level", "networks_a11y_wifi",
                "networks_a11y_group_options", "networks_reason_name", "networks_reason_name_trusted",
                "networks_unblock_name_title", "networks_group_dialog_head",
                "networks_name_blocked_toast", "networks_name_unblocked_toast"}) {
            result.put(key, new Object[] {stringWitness});
        }
        // #949: recently asked networks.
        for (String key : new String[] {"networks_recent_asked", "networks_recent_decide_a11y",
                "networks_recent_remove_a11y"}) {
            result.put(key, new Object[] {stringWitness});
        }
        result.put("networks_group_saved", new Object[] {integerWitness});
        result.put("networks_count", new Object[] {integerWitness, integerWitness});
        result.put("onboarding_privacy_summary_on", new Object[] {integerWitness, integerWitness});
        result.put("network_action_allow_ap_accessibility", new Object[] {stringWitness});
        result.put("network_ap_allowed_toast", new Object[] {stringWitness});
        result.put("network_ap_removed_toast", new Object[] {stringWitness});
        result.put("network_ap_rename_title", new Object[] {integerWitness});
        result.put("settings_backup_import_message", new Object[] {integerWitness, integerWitness});
        result.put("settings_backup_import_level", new Object[] {stringWitness});
        result.put("settings_backup_import_duplicates", new Object[] {integerWitness});
        result.put("settings_backup_import_switches_off", new Object[] {stringWitness});
        result.put("settings_backup_import_webhook_host", new Object[] {stringWitness});
        result.put("settings_automation_rejected", new Object[] {integerWitness, stringWitness});
        result.put("plugin_caller", new Object[] {stringWitness});
        result.put("plugin_unknown_message", new Object[] {stringWitness});
        // #1470: the setup guides of the Automation page.
        for (String name : new String[] {"on", "off"}) {
            result.put("automation_guide_access_" + name, new Object[] {stringWitness});
        }
        result.put("automation_guide_tasker", new Object[] {"a", "b", "c", "d"});
        result.put("automation_guide_macrodroid", new Object[] {"a", "b", "c"});
        result.put("automation_guide_automate", new Object[] {"a", "b", "c", "d"});
        for (String app : new String[] {"tasker", "macrodroid", "automate"}) {
            result.put("automation_guide_" + app + "_broadcast",
                    new Object[] {stringWitness, "ACTION"});
        }
        result.put("network_bssid_with_band", new Object[] {stringWitness, stringWitness});
        result.put("wifi_aps_show_more_button", new Object[] {integerWitness});
        result.put("home_webhook_status_off", new Object[] {stringWitness});
        result.put("home_webhook_withdrawn", new Object[] {stringWitness, stringWitness});
        result.put("webhook_status_url", new Object[] {stringWitness});
        result.put("webhook_status_endpoint", new Object[] {stringWitness});
        result.put("webhook_status_last", new Object[] {stringWitness});
        result.put("settings_language_accessibility", new Object[] {stringWitness});
        result.put("settings_version_value", new Object[] {stringWitness});
        result.put("settings_version_code_value", new Object[] {longWitness});
        result.put("feedback_mail_no_app", new Object[] {"feedback@roteson.de"});
        result.put("feedback_report_body", new Object[] {
                "1.9.27", "199", "13", "33", "SM-G780G"});
        result.put("issue_report_body", new Object[] {
                stringWitness, stringWitness, stringWitness, stringWitness, stringWitness,
                stringWitness, stringWitness, stringWitness, stringWitness, stringWitness,
                stringWitness, stringWitness, stringWitness});
        result.put("transport_row_format", new Object[] {stringWitness, stringWitness, stringWitness});
        result.put("transport_primary_accessibility_format", new Object[] {stringWitness});
        // #763: the force mode texts, one string each (an end time or a protection level name).
        result.put("force_status_until", new Object[] {stringWitness});
        result.put("force_card_text_until", new Object[] {stringWitness});
        result.put("force_ended_toast", new Object[] {stringWitness});
        result.put("force_notification_until", new Object[] {stringWitness});
        // #1000: the Wifi-ADB timer
        // #1034: the Settings webhook header line
        result.put("settings_webhook_header_status_on", new Object[] {stringWitness});
        result.put("timer_notification_title_on", new Object[] {stringWitness});
        result.put("timer_notification_subtext", new Object[] {stringWitness});
        result.put("timer_notification_companion_title", new Object[] {stringWitness});
        result.put("timer_status_running", new Object[] {stringWitness, stringWitness});
        result.put("timer_status_waiting_reason", new Object[] {stringWitness, stringWitness});
        result.put("timer_started_toast", new Object[] {stringWitness});
        result.put("timer_remaining_minutes", new Object[] {integerWitness});
        result.put("timer_remaining_hours_minutes", new Object[] {integerWitness, integerWitness});
        result.put("force_expired_text", new Object[] {stringWitness});
        result.put("force_expired_text_safety", new Object[] {stringWitness});
        return result;
    }

    private static final class FormatArgument {
        private final int index;
        private final String type;
        private final String token;

        private FormatArgument(int index, String type, String token) {
            this.index = index;
            this.type = type;
            this.token = token;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof FormatArgument)) return false;
            FormatArgument argument = (FormatArgument) other;
            return index == argument.index && type.equals(argument.type)
                    && token.equals(argument.token);
        }

        @Override
        public int hashCode() {
            int result = index;
            result = 31 * result + type.hashCode();
            return 31 * result + token.hashCode();
        }

        @Override
        public String toString() {
            return token + " -> argument " + index + " (" + type + ")";
        }
    }

    private Map<String, Set<String>> parseStringConfigurations(String dump) {
        Map<String, Set<String>> result = new LinkedHashMap<>();
        Matcher resources = STRING_RESOURCE.matcher(dump);
        List<String> names = new ArrayList<>();
        List<Integer> starts = new ArrayList<>();
        while (resources.find()) {
            names.add(resources.group(1));
            starts.add(resources.start());
        }
        for (int index = 0; index < names.size(); index++) {
            int end = index + 1 < starts.size() ? starts.get(index + 1) : dump.length();
            String block = dump.substring(starts.get(index), end);
            Set<String> configurations = new LinkedHashSet<>();
            Matcher configMatcher = RESOURCE_CONFIGURATION.matcher(block);
            while (configMatcher.find()) configurations.add(configMatcher.group(1));
            result.put(names.get(index), configurations);
        }
        return result;
    }

    private String runAapt2Dump() throws IOException, InterruptedException {
        Path table = projectRoot().resolve(
                "app/build/intermediates/linked_resources_binary_format/debug/processDebugResources/"
                        + "linked-resources-binary-format-debug.ap_");
        assertTrue("Debug linked resource table is required for the provenance contract",
                Files.isRegularFile(table));

        Process process = new ProcessBuilder(aapt2Command(), "dump", "resources", table.toString())
                .redirectErrorStream(true)
                .start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        int exitCode = process.waitFor();
        assertEquals("aapt2 could not inspect the linked debug resource table", 0, exitCode);
        return normalizeLineEndings(output);
    }

    private String aapt2Command() {
        List<Path> candidates = new ArrayList<>();
        addAapt2Candidates(candidates, System.getenv("ANDROID_SDK_ROOT"));
        addAapt2Candidates(candidates, System.getenv("ANDROID_HOME"));
        Path localProperties = projectRoot().resolve("local.properties");
        if (Files.isRegularFile(localProperties)) {
            try {
                for (String line : Files.readAllLines(localProperties, StandardCharsets.UTF_8)) {
                    if (line.startsWith("sdk.dir=")) {
                        addAapt2Candidates(candidates,
                                line.substring("sdk.dir=".length())
                                        .replace("\\\\", "\\")
                                        .replace("\\:", ":"));
                    }
                }
            } catch (IOException ignored) {
                // The executable on PATH remains a valid fallback for the same build.
            }
        }
        for (Path candidate : candidates) {
            if (Files.isExecutable(candidate)) return candidate.toString();
        }
        Path commonPath = Paths.get("/usr/bin/aapt2");
        if (Files.isExecutable(commonPath)) return commonPath.toString();
        return "aapt2";
    }

    private void addAapt2Candidates(List<Path> candidates, String sdkRoot) {
        if (sdkRoot == null || sdkRoot.isBlank()) return;
        for (String version : new String[] {"34.0.0", "35.0.0"}) {
            candidates.add(Paths.get(sdkRoot, "build-tools", version, "aapt2"));
            candidates.add(Paths.get(sdkRoot, "build-tools", version, "aapt2.exe"));
        }
    }

    private Path projectRoot() {
        Path directory = Paths.get("").toAbsolutePath();
        while (directory != null && !Files.exists(directory.resolve("settings.gradle"))) {
            directory = directory.getParent();
        }
        if (directory == null) throw new IllegalStateException("Could not locate project root");
        return directory;
    }

    private static Map<String, String> supportedLocales() {
        Map<String, String> result = new LinkedHashMap<>();
        result.put("de", "de");
        result.put("es", "es");
        result.put("fr", "fr");
        result.put("pt", "pt");
        result.put("it", "it");
        result.put("nl", "nl");
        result.put("pl", "pl");
        result.put("uk", "uk");
        result.put("ru", "ru");
        result.put("tr", "tr");
        result.put("ar", "ar");
        result.put("hi", "hi");
        result.put("bn", "bn");
        result.put("ur", "ur");
        result.put("fa", "fa");
        result.put("zh-CN", "zh-rCN");
        result.put("zh-TW", "zh-rTW");
        result.put("ja", "ja");
        result.put("ko", "ko");
        // Android AssetManager resolves the public id locale through the legacy in bucket.
        result.put("id", "in");
        result.put("vi", "vi");
        result.put("ro", "ro");
        result.put("sv", "sv");
        result.put("el", "el");
        result.put("fi", "fi");
        result.put("ms", "ms");
        // Android AssetManager resolves fil through the tl bucket (ResourceTypes langsAreEquivalent).
        result.put("fil", "tl");
        result.put("hr", "hr");
        return result;
    }
}
