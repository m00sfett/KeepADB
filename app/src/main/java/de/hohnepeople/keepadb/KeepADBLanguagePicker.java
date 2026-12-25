package de.hohnepeople.keepadb;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.text.Editable;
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
    private KeepADBLanguagePicker() { }

    static AlertDialog create(Activity activity) {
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
        listView.setAdapter(adapter);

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

        return picker;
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
