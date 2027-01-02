package de.hohnepeople.keepadb;

import android.content.Context;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextDirectionHeuristics;
import android.util.AttributeSet;
import android.widget.TextView;

import java.text.DateFormat;
import java.util.Calendar;
import java.util.Locale;

/** Reserves room for the localized webhook outcomes without truncating the actual text. */
public final class HomeWebhookStatusView extends TextView {
    private int cachedWidth = -1;
    private int cachedHeight;
    private String cachedConfig;

    public HomeWebhookStatusView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setMinLines(2);
        setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE);
        setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE);
    }

    @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        int width = getMeasuredWidth() - getCompoundPaddingLeft() - getCompoundPaddingRight();
        if (width <= 0) return;
        Locale locale = getResources().getConfiguration().getLocales().get(0);
        String config = locale.toLanguageTag() + ":" + getTextSize() + ":" + getTextScaleX()
                + ":" + getTypeface() + ":" + getLayoutDirection() + ":" + getLetterSpacing();
        if (width != cachedWidth || !config.equals(cachedConfig)) {
            cachedWidth = width;
            cachedConfig = config;
            cachedHeight = candidateHeight(width, locale);
        }
        int desired = Math.max(getMeasuredHeight(), cachedHeight + getCompoundPaddingTop()
                + getCompoundPaddingBottom());
        setMeasuredDimension(getMeasuredWidthAndState(), resolveSizeAndState(desired, heightMeasureSpec, 0));
    }

    private int candidateHeight(int width, Locale locale) {
        Context context = getContext();
        DateFormat formatter = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, locale);
        Calendar calendar = Calendar.getInstance();
        String[] times = new String[2];
        for (int i = 0; i < times.length; i++) {
            calendar.set(2026, Calendar.DECEMBER, 28, i == 0 ? 11 : 23, 58, 0);
            times[i] = widestDigits(formatter.format(calendar.getTime()), locale);
        }
        String[] outcomes = {context.getString(R.string.webhook_status_never),
                context.getString(R.string.webhook_status_failed), times[0], times[1]};
        int height = 0;
        for (boolean enabled : new boolean[] {false, true}) {
            for (String outcome : outcomes) {
                for (String state : new String[] {WebhookReportPrefs.WEBHOOK_STATUS_SUCCESS,
                        WebhookReportPrefs.WEBHOOK_STATUS_DEREGISTERED}) {
                    String text = KeepADBWebhookStatusText.homeStatus(context, enabled, state, outcome);
                    StaticLayout layout = StaticLayout.Builder.obtain(text, 0, text.length(), getPaint(), width)
                            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                            .setTextDirection(getLayoutDirection() == LAYOUT_DIRECTION_RTL
                                    ? TextDirectionHeuristics.FIRSTSTRONG_RTL : TextDirectionHeuristics.FIRSTSTRONG_LTR)
                            .setIncludePad(getIncludeFontPadding())
                            .setLineSpacing(getLineSpacingExtra(), getLineSpacingMultiplier())
                            .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE)
                            .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE).build();
                    height = Math.max(height, layout.getHeight());
                }
            }
        }
        // Allow for metric differences between RTL candidates and the displayed text.
        if (getLayoutDirection() == LAYOUT_DIRECTION_RTL) {
            height += (int) Math.ceil(4 * getResources().getDisplayMetrics().density);
        }
        return height;
    }

    private String widestDigits(String value, Locale locale) {
        char zero = java.text.DecimalFormatSymbols.getInstance(locale).getZeroDigit();
        char widest = zero;
        float max = -1;
        for (int i = 0; i < 10; i++) {
            char digit = (char) (zero + i);
            float w = getPaint().measureText(String.valueOf(digit));
            if (w > max) { max = w; widest = digit; }
        }
        StringBuilder result = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            result.append(Character.isDigit(c) ? widest : c);
        }
        return result.toString();
    }
}
