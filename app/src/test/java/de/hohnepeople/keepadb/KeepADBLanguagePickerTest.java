package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.AlertDialog;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.EditText;
import android.widget.ListAdapter;
import android.widget.ListView;
import android.widget.RadioButton;
import android.widget.TextView;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

/** Robolectric tests for {@link KeepADBLanguagePicker} (#1310). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBLanguagePickerTest {

    @Rule
    public final KeepADBNetworkResetRule networkResetRule = new KeepADBNetworkResetRule();

    @Test
    public void pinnedSystemDefaultVisibilityFollowsQuery() {
        ActivityController<SettingsActivity> controller =
                Robolectric.buildActivity(SettingsActivity.class).setup();
        SettingsActivity activity = controller.get();
        AlertDialog dialog = KeepADBLanguagePicker.create(activity);
        dialog.show();

        EditText search = dialog.findViewById(R.id.language_search_input);
        View systemDefault = dialog.findViewById(R.id.language_system_default_row);
        View divider = dialog.findViewById(R.id.language_system_default_divider);
        ListView list = dialog.findViewById(R.id.language_list);
        TextView empty = dialog.findViewById(R.id.language_empty_view);

        assertNotNull(search);
        assertNotNull(systemDefault);
        assertNotNull(divider);
        assertNotNull(list);
        assertNotNull(empty);

        // Initial state: empty search shows pinned System default + divider + all 29 languages
        assertEquals(View.VISIBLE, systemDefault.getVisibility());
        assertEquals(View.VISIBLE, divider.getVisibility());
        assertEquals(View.VISIBLE, list.getVisibility());
        assertEquals(View.GONE, empty.getVisibility());
        assertEquals(29, list.getAdapter().getCount());

        // Non-matching query for System default hides pinned row + divider
        search.setText("finnish");
        assertEquals(View.GONE, systemDefault.getVisibility());
        assertEquals(View.GONE, divider.getVisibility());
        assertEquals(View.VISIBLE, list.getVisibility());
        assertEquals(View.GONE, empty.getVisibility());

        // Query matching System default restores pinned row
        search.setText("system");
        assertEquals(View.VISIBLE, systemDefault.getVisibility());
        assertEquals(View.GONE, empty.getVisibility());

        dialog.dismiss();
        controller.pause().stop().destroy();
    }

    @Test
    public void liveSearchFiltersByTagEndonymAndEnglishName() {
        ActivityController<SettingsActivity> controller =
                Robolectric.buildActivity(SettingsActivity.class).setup();
        SettingsActivity activity = controller.get();
        AlertDialog dialog = KeepADBLanguagePicker.create(activity);
        dialog.show();

        EditText search = dialog.findViewById(R.id.language_search_input);
        ListView list = dialog.findViewById(R.id.language_list);

        search.setText("fil");
        assertTrue(containsTag(list.getAdapter(), "fil"));

        search.setText("urdu");
        assertTrue(containsTag(list.getAdapter(), "ur"));

        search.setText("suomi");
        assertEquals(1, list.getAdapter().getCount());
        assertEquals("fi", ((KeepADBLocaleHelper.LanguageItem) list.getAdapter().getItem(0)).tag);

        search.setText("finnish");
        assertEquals(1, list.getAdapter().getCount());
        assertEquals("fi", ((KeepADBLocaleHelper.LanguageItem) list.getAdapter().getItem(0)).tag);

        dialog.dismiss();
        controller.pause().stop().destroy();
    }

    @Test
    public void emptySearchStateHidesPinnedRowDividerAndList() {
        ActivityController<SettingsActivity> controller =
                Robolectric.buildActivity(SettingsActivity.class).setup();
        SettingsActivity activity = controller.get();
        AlertDialog dialog = KeepADBLanguagePicker.create(activity);
        dialog.show();

        EditText search = dialog.findViewById(R.id.language_search_input);
        View systemDefault = dialog.findViewById(R.id.language_system_default_row);
        View divider = dialog.findViewById(R.id.language_system_default_divider);
        ListView list = dialog.findViewById(R.id.language_list);
        TextView empty = dialog.findViewById(R.id.language_empty_view);

        search.setText("zzzzzz");
        assertEquals(0, list.getAdapter().getCount());
        assertEquals(View.GONE, systemDefault.getVisibility());
        assertEquals(View.GONE, divider.getVisibility());
        assertEquals(View.GONE, list.getVisibility());
        assertEquals(View.VISIBLE, empty.getVisibility());

        dialog.dismiss();
        controller.pause().stop().destroy();
    }

    @Test
    @Config(qualifiers = "en")
    public void twoLineRowsHideIdenticalLocalizedNameAndShowDifferentName() {
        ActivityController<SettingsActivity> controller =
                Robolectric.buildActivity(SettingsActivity.class).setup();
        SettingsActivity activity = controller.get();
        AlertDialog dialog = KeepADBLanguagePicker.create(activity);
        dialog.show();

        ListView list = dialog.findViewById(R.id.language_list);
        ListAdapter adapter = list.getAdapter();

        int enPos = findPosition(adapter, "en");
        assertTrue("English must be in adapter", enPos >= 0);
        View enRow = adapter.getView(enPos, null, list);
        TextView enLine1 = enRow.findViewById(R.id.language_row_endonym);
        TextView enLine2 = enRow.findViewById(R.id.language_row_localized);
        assertEquals("English", enLine1.getText().toString());
        assertEquals(View.GONE, enLine2.getVisibility());

        int fiPos = findPosition(adapter, "fi");
        assertTrue("Finnish must be in adapter", fiPos >= 0);
        View fiRow = adapter.getView(fiPos, null, list);
        TextView fiLine1 = fiRow.findViewById(R.id.language_row_endonym);
        TextView fiLine2 = fiRow.findViewById(R.id.language_row_localized);
        assertEquals("Suomi", fiLine1.getText().toString());
        assertEquals(View.VISIBLE, fiLine2.getVisibility());
        assertEquals("Finnish", fiLine2.getText().toString());

        dialog.dismiss();
        controller.pause().stop().destroy();
    }

    @Test
    public void tappingLanguageAndSystemDefaultUpdatesSelectionAndDismisses() {
        ActivityController<SettingsActivity> controller =
                Robolectric.buildActivity(SettingsActivity.class).setup();
        SettingsActivity activity = controller.get();
        AlertDialog dialog = KeepADBLanguagePicker.create(activity);
        dialog.show();

        ListView list = dialog.findViewById(R.id.language_list);
        int fiPos = findPosition(list.getAdapter(), "fi");
        assertTrue(fiPos >= 0);
        list.performItemClick(null, fiPos, list.getAdapter().getItemId(fiPos));

        assertFalse(dialog.isShowing());
        assertEquals("fi", KeepADBLocaleHelper.getSelectedLanguageTag(activity));

        // Re-open picker and tap pinned System default to clear selection
        AlertDialog second = KeepADBLanguagePicker.create(activity);
        second.show();
        View systemDefault = second.findViewById(R.id.language_system_default_row);
        assertTrue(systemDefault.performClick());
        assertFalse(second.isShowing());
        assertEquals("", KeepADBLocaleHelper.getSelectedLanguageTag(activity));

        controller.pause().stop().destroy();
    }

    @Test
    @Config(qualifiers = "ar")
    public void rtlLocaleInflatesCleanlyAndExposesCheckableAccessibilityState() {
        ActivityController<SettingsActivity> controller =
                Robolectric.buildActivity(SettingsActivity.class).setup();
        SettingsActivity activity = controller.get();
        AlertDialog dialog = KeepADBLanguagePicker.create(activity);
        dialog.show();

        View systemDefault = dialog.findViewById(R.id.language_system_default_row);
        ListView list = dialog.findViewById(R.id.language_list);
        assertNotNull(systemDefault);
        assertNotNull(list);
        assertEquals(29, list.getAdapter().getCount());

        AccessibilityNodeInfo defaultInfo = AccessibilityNodeInfo.obtain();
        systemDefault.onInitializeAccessibilityNodeInfo(defaultInfo);
        assertTrue(defaultInfo.isCheckable());
        assertTrue(defaultInfo.isChecked());
        assertEquals(RadioButton.class.getName(), defaultInfo.getClassName().toString());

        View firstRow = list.getAdapter().getView(0, null, list);
        // A Latin endonym must stay next to its radio button in an RTL interface.
        firstRow.measure(0, 0);
        assertEquals(View.TEXT_ALIGNMENT_VIEW_START,
                firstRow.findViewById(R.id.language_row_endonym).getTextAlignment());
        AccessibilityNodeInfo rowInfo = AccessibilityNodeInfo.obtain();
        firstRow.onInitializeAccessibilityNodeInfo(rowInfo);
        assertTrue(rowInfo.isCheckable());
        assertFalse(rowInfo.isChecked());
        assertEquals(RadioButton.class.getName(), rowInfo.getClassName().toString());

        dialog.dismiss();
        controller.pause().stop().destroy();
    }

    private static boolean containsTag(ListAdapter adapter, String tag) {
        return findPosition(adapter, tag) >= 0;
    }

    private static int findPosition(ListAdapter adapter, String tag) {
        for (int i = 0; i < adapter.getCount(); i++) {
            KeepADBLocaleHelper.LanguageItem item =
                    (KeepADBLocaleHelper.LanguageItem) adapter.getItem(i);
            if (item != null && tag.equals(item.tag)) {
                return i;
            }
        }
        return -1;
    }
}
