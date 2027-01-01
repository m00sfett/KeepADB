package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertTrue;

import android.app.AlertDialog;
import android.content.res.Configuration;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;

import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.util.ReflectionHelpers.ClassParameter;

/** Lifecycle regression tests for the Appearance language picker (#1495). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "en-w400dp-h800dp-port")
public class SettingsLanguagePickerStateTest {

    @Rule
    public final KeepADBNetworkResetRule networkResetRule = new KeepADBNetworkResetRule();

    @Test
    public void rotationRestoresFilterTextSelectionAndSearchFocus() {
        try (ActivityController<SettingsActivity> controller = openAppearance()) {
            AlertDialog original = openPicker(controller);
            EditText field = search(original);
            field.requestFocus();
            field.setText("finnish");
            field.setSelection(1, 4);

            Configuration landscape = configuration(controller);
            landscape.orientation = Configuration.ORIENTATION_LANDSCAPE;
            landscape.screenWidthDp = 800;
            landscape.screenHeightDp = 400;
            controller.configurationChange(landscape);

            AlertDialog restored = restoredPicker(original);
            assertEquals("finnish", search(restored).getText().toString());
            assertEquals(1, search(restored).getSelectionStart());
            assertEquals(4, search(restored).getSelectionEnd());
            assertTrue(search(restored).isFocused());
            assertEquals(1, results(restored).getCount());
            assertEquals("fi", tagAt(results(restored), 0));
            assertLanguageUnchanged(controller);
        }
    }

    @Test
    public void widthChangeAndRepeatedRecreationRestoreFocusedResult() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false); // Keyboard or remote.
        try (ActivityController<SettingsActivity> controller = openAppearance()) {
            assertColumnOrientation(controller, LinearLayout.VERTICAL);
            AlertDialog original = openPicker(controller);
            search(original).setText("a");
            ListView list = results(original);
            exitTouchMode(list);
            layoutResults(list, 320);
            assertTrue(list.requestFocus());
            list.setSelectionFromTop(8, 24);
            layoutResults(list, 320);
            assertEquals(8, list.getSelectedItemPosition());
            String focusedTag = tagAt(list, 8);
            int focusedTop = list.getSelectedView().getTop();

            Configuration wide = configuration(controller);
            wide.screenWidthDp = 720;
            controller.configurationChange(wide);
            assertColumnOrientation(controller, LinearLayout.HORIZONTAL);
            AlertDialog widePicker = restoredPicker(original);
            assertFocusedResult(widePicker, focusedTag, focusedTop, 580);
            assertLanguageUnchanged(controller);

            controller.recreate();
            AlertDialog rebuilt = restoredPicker(widePicker);
            assertFocusedResult(rebuilt, focusedTag, focusedTop, 580);
            assertLanguageUnchanged(controller);

            search(rebuilt).setText("system");
            View systemDefault = rebuilt.findViewById(R.id.language_system_default_row);
            assertTrue(systemDefault.requestFocus());
            controller.recreate();
            AlertDialog pinnedResult = restoredPicker(rebuilt);
            assertTrue(pinnedResult.findViewById(R.id.language_system_default_row).isFocused());
            assertLanguageUnchanged(controller);
        }
    }

    @Test
    public void secondRecreationBeforeFocusCallbackKeepsSelectedLanguage() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false);
        try (ActivityController<SettingsActivity> controller = openAppearance()) {
            AlertDialog original = openPicker(controller);
            search(original).setText("a");
            ListView list = results(original);
            exitTouchMode(list);
            layoutResults(list, 320);
            assertTrue(list.requestFocus());
            list.setSelectionFromTop(8, 24);
            layoutResults(list, 320);
            String tag = tagAt(list, 8);
            int top = list.getSelectedView().getTop();

            // ActivityController may idle the main looper during recreation. Rebuild the
            // dialog directly so the second save precedes the posted focus request.
            Bundle first = KeepADBLanguagePicker.saveState(original, null);
            original.dismiss();
            AlertDialog middle = KeepADBLanguagePicker.create(controller.get(), first);
            middle.show();
            KeepADBLanguagePicker.restorePosition(middle, first);
            Bundle second = KeepADBLanguagePicker.saveState(middle, first);
            middle.dismiss();
            AlertDialog last = KeepADBLanguagePicker.create(controller.get(), second);
            last.show();
            KeepADBLanguagePicker.restorePosition(last, second);
            ShadowLooper.idleMainLooper();
            assertFocusedResult(last, tag, top, 320);
            last.dismiss();
            assertLanguageUnchanged(controller);
        }
    }

    @Test
    public void rebuildRestoresScrolledResultsWhileSearchRemainsFocused() {
        try (ActivityController<SettingsActivity> controller = openAppearance()) {
            AlertDialog original = openPicker(controller);
            EditText field = search(original);
            field.requestFocus();
            field.setText("a");
            ListView list = results(original);
            layoutResults(list, 320);
            list.setSelectionFromTop(7, -13);
            layoutResults(list, 320);
            assertEquals(7, list.getFirstVisiblePosition());
            int firstTop = list.getChildAt(0).getTop();
            String firstTag = tagAt(list, 7);

            controller.recreate();
            AlertDialog restored = restoredPicker(original);
            ListView restoredList = results(restored);
            layoutResults(restoredList, 320);
            assertEquals("a", search(restored).getText().toString());
            assertTrue(search(restored).isFocused());
            assertEquals(firstTag, tagAt(restoredList, restoredList.getFirstVisiblePosition()));
            assertEquals(firstTop, restoredList.getChildAt(0).getTop());
            assertLanguageUnchanged(controller);
        }
    }

    @Test
    public void cancelAfterRestorationClearsDraftForTheNextAttempt() {
        try (ActivityController<SettingsActivity> controller = openAppearance()) {
            AlertDialog original = openPicker(controller);
            search(original).setText("zzzzzz");

            controller.recreate();
            AlertDialog restored = restoredPicker(original);
            assertEquals("zzzzzz", search(restored).getText().toString());
            assertEquals(View.VISIBLE, restored.findViewById(R.id.language_empty_view).getVisibility());
            restored.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
            ShadowLooper.idleMainLooper();
            assertFalse(restored.isShowing());
            controller.recreate();
            assertFalse(ShadowAlertDialog.getLatestAlertDialog().isShowing());

            AlertDialog secondAttempt = openPicker(controller);
            assertEquals("", search(secondAttempt).getText().toString());
            assertEquals(29, results(secondAttempt).getCount());
            search(secondAttempt).setText("finnish");
            secondAttempt.cancel();
            ShadowLooper.idleMainLooper();
            assertFalse(secondAttempt.isShowing());
            assertLanguageUnchanged(controller);

            AlertDialog thirdAttempt = openPicker(controller);
            assertEquals("", search(thirdAttempt).getText().toString());
            search(thirdAttempt).setText("finnish");
            ListView list = results(thirdAttempt);
            assertTrue(list.performItemClick(null, 0, list.getAdapter().getItemId(0)));
            assertFalse(thirdAttempt.isShowing());
            assertEquals("fi", KeepADBLocaleHelper.getSelectedLanguageTag(controller.get()));
        }
    }

    private static ActivityController<SettingsActivity> openAppearance() {
        ActivityController<SettingsActivity> controller = Robolectric.buildActivity(
                SettingsActivity.class, SettingsActivity.entryIntent(
                        RuntimeEnvironment.getApplication(), "appearance.theme"));
        return controller.setup();
    }

    private static AlertDialog openPicker(ActivityController<SettingsActivity> controller) {
        View row = controller.get().findViewById(R.id.settings_language_row);
        assertTrue(row.isShown());
        assertTrue(row.performClick());
        ShadowLooper.idleMainLooper();
        AlertDialog picker = ShadowAlertDialog.getLatestAlertDialog();
        assertTrue(picker.isShowing());
        return picker;
    }

    private static AlertDialog restoredPicker(AlertDialog original) {
        ShadowLooper.idleMainLooper();
        AlertDialog restored = ShadowAlertDialog.getLatestAlertDialog();
        assertNotSame(original, restored);
        assertFalse(original.isShowing());
        assertTrue(restored.isShowing());
        return restored;
    }

    private static EditText search(AlertDialog picker) {
        return picker.findViewById(R.id.language_search_input);
    }

    private static ListView results(AlertDialog picker) {
        return picker.findViewById(R.id.language_list);
    }

    private static Configuration configuration(ActivityController<SettingsActivity> controller) {
        return new Configuration(controller.get().getResources().getConfiguration());
    }

    private static void layoutResults(ListView list, int width) {
        // Give the dialog list a deterministic viewport independent of Robolectric's window size.
        list.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(240, View.MeasureSpec.EXACTLY));
        list.layout(0, 0, width, 240);
    }

    private static void exitTouchMode(View view) {
        // The global Robolectric touch-mode setting alone does not update an AlertDialog root.
        Object root = ReflectionHelpers.callInstanceMethod(view, "getViewRootImpl");
        ReflectionHelpers.callInstanceMethod(root, "ensureTouchModeLocally",
                ClassParameter.from(boolean.class, false));
        assertFalse(view.isInTouchMode());
    }

    private static String tagAt(ListView list, int position) {
        Object item = list.getItemAtPosition(position);
        assertNotNull("Expected a result at position " + position, item);
        return ((KeepADBLocaleHelper.LanguageItem) item).tag;
    }

    private static void assertFocusedResult(AlertDialog picker, String tag, int top, int width) {
        ListView list = results(picker);
        exitTouchMode(list);
        layoutResults(list, width);
        assertEquals("a", search(picker).getText().toString());
        assertTrue(list.isFocused());
        assertEquals(tag, tagAt(list, list.getSelectedItemPosition()));
        assertEquals(top, list.getSelectedView().getTop());
    }

    private static void assertLanguageUnchanged(ActivityController<SettingsActivity> controller) {
        assertEquals("", KeepADBLocaleHelper.getSelectedLanguageTag(controller.get()));
    }

    private static void assertColumnOrientation(ActivityController<SettingsActivity> controller,
            int orientation) {
        LinearLayout columns = controller.get().findViewById(R.id.settings_columns);
        assertEquals(orientation, columns.getOrientation());
    }
}
