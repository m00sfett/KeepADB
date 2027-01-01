package de.hohnepeople.keepadb;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.RadioButton;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** The shared native language picker, hosted by the current page. */
final class KeepADBLanguagePicker {
    private static final String QUERY = "query";
    private static final String SELECTION_START = "selection_start";
    private static final String SELECTION_END = "selection_end";
    private static final String FOCUS = "focus";
    private static final String ANCHOR_TAG = "anchor_tag";
    private static final String ANCHOR_OFFSET = "anchor_offset";

    private KeepADBLanguagePicker() { }

    static AlertDialog create(Activity activity) {
        return create(activity, null);
    }

    static AlertDialog create(Activity activity, Bundle state) {
        LayoutInflater inflater = LayoutInflater.from(activity);
        View root = inflater.inflate(R.layout.dialog_language_picker, null);

        EditText searchInput = root.findViewById(R.id.language_search_input);
        View systemDefaultRow = root.findViewById(R.id.language_system_default_row);
        View divider = root.findViewById(R.id.language_system_default_divider);
        ListView listView = root.findViewById(R.id.language_list);
        TextView emptyView = root.findViewById(R.id.language_empty_view);

        String currentTag = KeepADBLocaleHelper.getSelectedLanguageTag(activity);
        String safeCurrentTag = currentTag == null ? "" : currentTag;
        boolean systemDefaultSelected = safeCurrentTag.isEmpty();
        List<KeepADBLocaleHelper.LanguageItem> allLanguages =
                KeepADBLocaleHelper.getOrderedLanguages();

        RadioButton defaultRadio = systemDefaultRow.findViewById(R.id.language_row_radio);
        TextView defaultLabel = systemDefaultRow.findViewById(R.id.language_row_endonym);
        TextView defaultSub = systemDefaultRow.findViewById(R.id.language_row_localized);
        defaultRadio.setChecked(systemDefaultSelected);
        defaultLabel.setText(R.string.settings_language_system_default);
        defaultLabel.setTextDirection(View.TEXT_DIRECTION_LOCALE);
        defaultSub.setVisibility(View.GONE);
        systemDefaultRow.setFocusable(true);
        applySelectionAccessibility(systemDefaultRow, systemDefaultSelected);

        LanguageAdapter adapter = new LanguageAdapter(activity, inflater, safeCurrentTag, allLanguages);

        AlertDialog picker = new AlertDialog.Builder(activity)
                .setTitle(R.string.settings_language_dialog_title)
                .setView(root)
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        picker.setOwnerActivity(activity);
        Window window = picker.getWindow();
        if (window != null) {
            window.setSoftInputMode(
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                            | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        }

        systemDefaultRow.setOnClickListener(v -> selectLanguage(activity, picker, ""));
        listView.setOnItemClickListener((parent, view, position, id) -> {
            KeepADBLocaleHelper.LanguageItem chosen = adapter.getItem(position);
            if (chosen != null) {
                selectLanguage(activity, picker, chosen.tag);
            }
        });

        Runnable applyFilter = () -> {
            CharSequence raw = searchInput.getText();
            String query = raw == null ? "" : raw.toString();
            List<KeepADBLocaleHelper.LanguageItem> filtered = new ArrayList<>();
            for (KeepADBLocaleHelper.LanguageItem item : allLanguages) {
                if (KeepADBLocaleHelper.matchesQuery(activity, item, query)) {
                    filtered.add(item);
                }
            }
            boolean showSystemDefault = KeepADBLocaleHelper.matchesSystemDefault(activity, query);
            boolean hasLanguages = !filtered.isEmpty();

            adapter.update(filtered);
            systemDefaultRow.setVisibility(showSystemDefault ? View.VISIBLE : View.GONE);
            divider.setVisibility(showSystemDefault && hasLanguages ? View.VISIBLE : View.GONE);
            listView.setVisibility(hasLanguages ? View.VISIBLE : View.GONE);
            emptyView.setVisibility(!showSystemDefault && !hasLanguages ? View.VISIBLE : View.GONE);
        };

        if (state != null) searchInput.setText(state.getString(QUERY, ""));
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) { }

            @Override
            public void afterTextChanged(Editable s) {
                applyFilter.run();
            }
        });
        applyFilter.run();
        listView.setAdapter(adapter);

        return picker;
    }

    static Bundle saveState(AlertDialog dialog, Bundle restoredState) {
        EditText search = dialog.findViewById(R.id.language_search_input);
        ListView list = dialog.findViewById(R.id.language_list);
        View focused = dialog.getCurrentFocus();
        Bundle state = new Bundle();
        String query = search.getText().toString();
        // The search field temporarily holds focus until the result can take it.
        // A second save in that interval must retain the intended row and offset.
        if (restoredState != null && ((LanguageAdapter) list.getAdapter()).restoringFocus
                && focused == search && query.equals(restoredState.getString(QUERY))) {
            return new Bundle(restoredState);
        }
        state.putString(QUERY, query);
        state.putInt(SELECTION_START, search.getSelectionStart());
        state.putInt(SELECTION_END, search.getSelectionEnd());
        state.putInt(FOCUS, focused == null ? View.NO_ID : focused.getId());

        // A keyboard-focused result is the anchor. Otherwise keep the first visible result.
        View selected = focused == list ? list.getSelectedView() : null;
        View anchor = selected != null ? selected : list.getChildAt(0);
        if (anchor != null && list.isShown()) {
            RowHolder row = (RowHolder) anchor.getTag();
            state.putString(ANCHOR_TAG, row.languageTag);
            state.putInt(ANCHOR_OFFSET, anchor.getTop() - list.getListPaddingTop());
        } else if (restoredState != null && query.equals(restoredState.getString(QUERY))) {
            // A second configuration change may arrive before the list has laid out.
            state.putString(ANCHOR_TAG, restoredState.getString(ANCHOR_TAG));
            state.putInt(ANCHOR_OFFSET, restoredState.getInt(ANCHOR_OFFSET));
        }
        return state;
    }

    static void restorePosition(AlertDialog dialog, Bundle state) {
        EditText search = dialog.findViewById(R.id.language_search_input);
        ListView list = dialog.findViewById(R.id.language_list);
        LanguageAdapter adapter = (LanguageAdapter) list.getAdapter();
        int position = adapter.positionOf(state.getString(ANCHOR_TAG));
        View focus = dialog.findViewById(state.getInt(FOCUS, View.NO_ID));
        search.requestFocus();
        int start = state.getInt(SELECTION_START, -1);
        int end = state.getInt(SELECTION_END, -1);
        if (start >= 0 && end >= 0) {
            search.setSelection(Math.min(start, search.length()), Math.min(end, search.length()));
        }
        int offset = state.getInt(ANCHOR_OFFSET);
        if (position >= 0 && focus != list) list.setSelectionFromTop(position, offset);
        if (focus == null || focus == search || !focus.isShown() || (focus == list && position < 0)) {
            return;
        }
        // The attached window knows its current touch mode. Before attachment a keyboard
        // focus request can use the device's default mode and lose the selected result.
        adapter.restoringFocus = true;
        focus.post(() -> {
            adapter.restoringFocus = false;
            if (!dialog.isShowing() || !TextUtils.equals(search.getText(), state.getString(QUERY))) {
                return;
            }
            focus.requestFocus();
            if (focus == list) {
                int viewport = list.getHeight() - list.getListPaddingTop() - list.getListPaddingBottom();
                int restoredOffset = viewport > 0 && offset >= viewport ? 0 : offset;
                list.setSelectionFromTop(position, restoredOffset);
            }
        });
    }

    private static void selectLanguage(Activity activity, AlertDialog dialog, String chosenTag) {
        dialog.dismiss();
        KeepADBLocaleHelper.setAppLanguage(activity, chosenTag);
        KeepADBWidget.refreshAll(activity);
        KeepADBEndpointCoordinator.refresh(activity);
    }

    private static void applySelectionAccessibility(View row, boolean selected) {
        row.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setCheckable(true);
                info.setChecked(selected);
                info.setClassName(RadioButton.class.getName());
            }
        });
    }

    private static final class RowHolder {
        final RadioButton radio;
        final TextView endonym;
        final TextView localized;
        String languageTag;

        RowHolder(View row) {
            this.radio = row.findViewById(R.id.language_row_radio);
            this.endonym = row.findViewById(R.id.language_row_endonym);
            this.localized = row.findViewById(R.id.language_row_localized);
        }
    }

    private static final class LanguageAdapter extends BaseAdapter {
        private final Context context;
        private final LayoutInflater inflater;
        private final String currentTag;
        private final List<KeepADBLocaleHelper.LanguageItem> items;
        private boolean restoringFocus;

        LanguageAdapter(
                Context context,
                LayoutInflater inflater,
                String currentTag,
                List<KeepADBLocaleHelper.LanguageItem> initialItems) {
            this.context = context;
            this.inflater = inflater;
            this.currentTag = currentTag;
            this.items = new ArrayList<>(initialItems);
        }

        void update(List<KeepADBLocaleHelper.LanguageItem> filtered) {
            items.clear();
            items.addAll(filtered);
            notifyDataSetChanged();
        }

        int positionOf(String tag) {
            for (int position = 0; position < items.size(); position++) {
                if (items.get(position).tag.equals(tag)) return position;
            }
            return ListView.INVALID_POSITION;
        }

        @Override
        public int getCount() {
            return items.size();
        }

        @Override
        public KeepADBLocaleHelper.LanguageItem getItem(int position) {
            if (position < 0 || position >= items.size()) {
                return null;
            }
            return items.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View row = convertView;
            RowHolder holder;
            if (row == null) {
                row = inflater.inflate(R.layout.item_language_picker_row, parent, false);
                holder = new RowHolder(row);
                row.setTag(holder);
            } else {
                holder = (RowHolder) row.getTag();
            }

            KeepADBLocaleHelper.LanguageItem item = items.get(position);
            holder.languageTag = item.tag;
            boolean selected = !currentTag.isEmpty() && item.tag.equalsIgnoreCase(currentTag);
            holder.radio.setChecked(selected);
            holder.endonym.setText(item.endonym);

            String localized = KeepADBLocaleHelper.getLocalizedDisplayName(context, item.tag);
            if (localized.isEmpty()) {
                holder.localized.setText("");
                holder.localized.setVisibility(View.GONE);
            } else {
                holder.localized.setText(localized);
                holder.localized.setVisibility(View.VISIBLE);
            }
            applySelectionAccessibility(row, selected);
            return row;
        }
    }
}
