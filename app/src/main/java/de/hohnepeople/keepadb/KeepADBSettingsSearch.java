package de.hohnepeople.keepadb;

import android.annotation.SuppressLint;
import android.content.Context;
import android.os.Bundle;
import android.os.Parcelable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.SparseArray;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;

import de.hohnepeople.keepadb.catalog.Catalog;
import de.hohnepeople.keepadb.ui.KeepADBUiKit;
import de.hohnepeople.keepadb.ui.KeepADBValueRow;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;

/**
 * #1442: the search field of Settings with its results below. It goes first into the scrolling
 * list; while there is a query, the results replace the overview. A result shows the title, the
 * topic and what has to be dealt with first, all from the {@link Catalog}, so no stored value can
 * appear. Searching changes no setting.
 *
 * <p>Query, results and focus survive a recreation of the page by themselves; the scroll position is
 * that of the surrounding ScrollView, which needs an ID.
 */
@SuppressLint("ViewConstructor") // built in code only
final class KeepADBSettingsSearch extends LinearLayout {
    private static final String STATE_ENTRY = "entry";

    private final Catalog catalog;
    private final View overview;
    private final BiConsumer<Catalog.Entry, View> open;
    private final EditText field;
    private final LinearLayout results;
    private final View empty;
    private final Map<Catalog.Entry, KeepADBValueRow> rows = new HashMap<>();

    /**
     * @param overview what the results replace while there is a query
     * @param open leads to the page of an entry; gets the unmet prerequisite of a result instead of
     *             the result itself, and the row that was used, for the way back. A row carries the
     *             tag "search:" and the ID of its own entry
     */
    KeepADBSettingsSearch(Context context, Catalog catalog, View overview,
            BiConsumer<Catalog.Entry, View> open) {
        super(context);
        this.catalog = catalog;
        this.overview = overview;
        this.open = open;
        setOrientation(VERTICAL);

        field = new EditText(context);
        field.setId(R.id.settings_search_field);
        field.setHint(R.string.settings_search_hint);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        field.setImportantForAutofill(IMPORTANT_FOR_AUTOFILL_NO);
        field.setBackgroundResource(R.drawable.bg_settings_search);
        int padding = KeepADBUiKit.dp(context, 14);
        field.setPadding(padding, 0, padding, 0);
        field.setMinimumHeight(KeepADBUiKit.dp(context, 48));
        field.setTextSize(16);
        field.setTextColor(context.getColor(R.color.ui_ink));
        field.setHintTextColor(context.getColor(R.color.ui_mut));
        field.setTextDirection(TEXT_DIRECTION_LOCALE);
        addView(field, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        results = KeepADBUiKit.panel(context, R.drawable.bg_panel);
        results.setPadding(0, 0, 0, 0); // the rows bring their own
        empty = KeepADBUiKit.emptyState(context, context.getString(R.string.settings_search_empty),
                context.getString(R.string.settings_search_show_all), v -> clear());
        empty.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        for (View below : new View[]{results, empty}) {
            ((LayoutParams) below.getLayoutParams()).topMargin = KeepADBUiKit.dp(context, 8);
            below.setVisibility(GONE);
            addView(below);
        }

        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override public void afterTextChanged(Editable s) {
                refresh();
            }
        });
    }

    /**
     * Shows the results for the current query and the current state of the app. The page calls it
     * in onResume and when a setting changes. Rows that stay are kept, and with them the focus and
     * the scroll position.
     */
    void refresh() {
        String query = field.getText().toString();
        Set<Catalog.Entry> found = new LinkedHashSet<>(catalog.search(getContext(), query));
        rows.entrySet().removeIf(shown -> {
            if (found.contains(shown.getKey())) return false;
            results.removeView(shown.getValue());
            return true;
        });
        int index = 0;
        for (Catalog.Entry entry : found) {
            KeepADBValueRow row = rows.computeIfAbsent(entry, this::row);
            row.setValue(describe(entry));
            if (results.getChildAt(index) != row) {
                results.removeView(row);
                results.addView(row, index);
            }
            index++;
        }
        boolean searching = !Catalog.isBlank(query);
        overview.setVisibility(searching ? GONE : VISIBLE);
        results.setVisibility(found.isEmpty() ? GONE : VISIBLE);
        empty.setVisibility(searching && found.isEmpty() ? VISIBLE : GONE);
    }

    /** Ends the search and shows the overview again; false when there was no query, or a blank one. */
    boolean clear() {
        boolean searching = !Catalog.isBlank(field.getText().toString());
        if (field.length() > 0) field.setText("");
        if (!searching) return false;
        field.requestFocus();
        return true;
    }

    @Override
    protected void dispatchSaveInstanceState(SparseArray<Parcelable> container) {
        super.dispatchSaveInstanceState(container);
        rows.forEach((entry, row) -> {
            if (!row.isFocused()) return;
            Bundle focus = new Bundle();
            focus.putString(STATE_ENTRY, entry.id);
            container.put(R.id.settings_search_focus, focus);
        });
    }

    /** Restoring the field has already brought the results back. */
    @Override
    protected void dispatchRestoreInstanceState(SparseArray<Parcelable> container) {
        super.dispatchRestoreInstanceState(container);
        Bundle focus = (Bundle) container.get(R.id.settings_search_focus);
        View row = focus == null ? null : rows.get(catalog.entry(focus.getString(STATE_ENTRY)));
        if (row == null) return;
        // Until it is attached, a view assumes touch mode, in which a row cannot be focused.
        row.addOnAttachStateChangeListener(new OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View attached) {
                attached.removeOnAttachStateChangeListener(this);
                attached.requestFocus();
            }

            @Override public void onViewDetachedFromWindow(View detached) {}
        });
    }

    private KeepADBValueRow row(Catalog.Entry entry) {
        KeepADBValueRow row = new KeepADBValueRow(getContext(),
                getContext().getString(entry.titleRes), v -> open(entry, v));
        row.setTag("search:" + entry.id);
        return row;
    }

    private String describe(Catalog.Entry entry) {
        Context context = getContext();
        int topicTitle = catalog.topicOf(entry).titleRes;
        String topic = topicTitle == 0 ? "" : context.getString(topicTitle);
        Catalog.Prerequisite unmet = catalog.unmetPrerequisite(context, entry);
        if (unmet == null) return topic;
        String first = context.getString(unmet.mustBeOff
                ? R.string.settings_search_turn_off_first
                : R.string.settings_search_required_first, context.getString(unmet.entry.titleRes));
        return topic.isEmpty() ? first : topic + "\n" + first;
    }

    private void open(Catalog.Entry entry, View row) {
        refresh(); // the state may have changed since the row was drawn
        if (!rows.containsKey(entry)) return;
        Catalog.Prerequisite unmet = catalog.unmetPrerequisite(getContext(), entry);
        open.accept(unmet == null ? entry : unmet.entry, row);
    }
}
