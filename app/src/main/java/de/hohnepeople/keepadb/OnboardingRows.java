package de.hohnepeople.keepadb;

import android.content.Context;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The rows the pages of the setup assistant are made of; no row knows the assistant's state. */
final class OnboardingRows {
    private OnboardingRows() {
    }

    /** #1093: the optional "Import settings" action and what it restores; the intro only. */
    static View importRow(Context context, Runnable onImport) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.VERTICAL);
        Button button = new Button(context, null, android.R.attr.borderlessButtonStyle);
        button.setId(R.id.onboarding_import_settings);
        button.setText(R.string.settings_backup_import);
        button.setAllCaps(false);
        button.setMinHeight(dp(context, 48));
        button.setPadding(0, 0, dp(context, 16), 0);
        button.setTextColor(context.getColor(R.color.text_yellow));
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        button.setTypeface(android.graphics.Typeface.create("sans-serif-condensed",
                android.graphics.Typeface.BOLD));
        button.setOnClickListener(v -> onImport.run());
        LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        buttonParams.gravity = Gravity.START;
        row.addView(button, buttonParams);
        TextView hint = new TextView(context);
        hint.setId(R.id.onboarding_import_hint);
        hint.setText(R.string.onboarding_import_hint);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        hint.setTextColor(context.getColor(R.color.night_muted));
        hint.setTextDirection(View.TEXT_DIRECTION_LOCALE);
        row.addView(hint);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(context, 8);
        row.setLayoutParams(params);
        return row;
    }

    /** A whole-row button: a title, a value or explanation below it and a chevron. */
    static View tapRow(Context context, String titleText, String valueText, Runnable onTap) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.bg_card_clickable);
        row.setMinimumHeight(dp(context, 72));
        row.setPadding(dp(context, 16), dp(context, 8), dp(context, 12), dp(context, 8));
        row.setClickable(true);
        row.setFocusable(true);

        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView label = new TextView(context);
        label.setText(titleText);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        label.setTextColor(context.getColor(R.color.night_text));
        label.setTextDirection(View.TEXT_DIRECTION_LOCALE);
        label.setTypeface(android.graphics.Typeface.create("sans-serif-condensed",
                android.graphics.Typeface.BOLD));
        TextView value = new TextView(context);
        value.setText(valueText);
        value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        value.setTextColor(context.getColor(R.color.night_muted));
        value.setTextDirection(View.TEXT_DIRECTION_LOCALE);
        texts.addView(label);
        texts.addView(value);
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        ImageView chevron = new ImageView(context);
        chevron.setImageResource(R.drawable.ic_chevron_right);
        chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(chevron, new LinearLayout.LayoutParams(dp(context, 24), dp(context, 24)));

        row.setContentDescription(titleText + ", " + valueText);
        row.setOnClickListener(v -> onTap.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(context, 8);
        row.setLayoutParams(params);
        return row;
    }

    /**
     * #958: the general security and network advice (the text of the former home card, unchanged)
     * in the style of {@link #adviceRow}: a title above the text, no dismiss button. Paddings are
     * a little tighter than the card's so the intro text, this row and the collapsed privacy row
     * fit one phone screen.
     */
    static View securityAdviceRow(Context context) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.TOP);
        row.setBackgroundResource(R.drawable.bg_panel_advice);
        row.setPadding(dp(context, 12), dp(context, 12), dp(context, 12), dp(context, 12));
        ImageView icon = new ImageView(context);
        icon.setImageResource(R.drawable.ic_warning);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(context, 24), dp(context, 24));
        iconParams.setMarginEnd(dp(context, 12));
        row.addView(icon, iconParams);
        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(context);
        title.setId(R.id.onboarding_advice_title);
        title.setText(R.string.advice_banner_title);
        title.setAccessibilityHeading(true);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        title.setTextColor(context.getColor(R.color.title_yellow));
        title.setTextDirection(View.TEXT_DIRECTION_LOCALE);
        title.setTypeface(android.graphics.Typeface.create("sans-serif-condensed",
                android.graphics.Typeface.BOLD));
        texts.addView(title);
        TextView body = new TextView(context);
        body.setId(R.id.onboarding_advice_text);
        body.setText(R.string.advice_banner_text);
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        body.setTextColor(context.getColor(R.color.night_text));
        body.setTextDirection(View.TEXT_DIRECTION_LOCALE);
        body.setLineSpacing(dp(context, 3), 1f);
        LinearLayout.LayoutParams bodyParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bodyParams.topMargin = dp(context, 4);
        texts.addView(body, bodyParams);
        row.addView(texts, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(context, 8);
        row.setLayoutParams(params);
        return row;
    }

    static View adviceRow(Context context, String text) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.bg_panel_advice);
        ImageView icon = new ImageView(context);
        icon.setImageResource(R.drawable.ic_warning);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(context, 24), dp(context, 24));
        iconParams.setMarginEnd(dp(context, 12));
        row.addView(icon, iconParams);
        TextView label = new TextView(context);
        label.setText(text);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        label.setTextColor(context.getColor(R.color.night_text));
        label.setTextDirection(View.TEXT_DIRECTION_LOCALE);
        row.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(context, 16);
        row.setLayoutParams(params);
        return row;
    }

    private static int dp(Context context, int value) {
        return de.hohnepeople.keepadb.ui.KeepADBUiKit.dp(context, value);
    }
}
