package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowToast;

/** #1358: an idea needs one text field, carries nothing but the user's words and sends nothing. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBGeneralFeedbackTest {
    private static final String IDEA = "Please add a darker widget.\n\nThanks & bye / ähm?";

    @Rule
    public final KeepADBNetworkResetRule keepADBNetworkResetRule = new KeepADBNetworkResetRule();

    private ActivityController<SettingsActivity> controller;

    @Before
    public void setUp() {
        ShadowDialog.reset();
        controller = Robolectric.buildActivity(SettingsActivity.class).setup();
        controller.get().openTopic("help");
    }

    @After
    public void tearDown() {
        controller.pause().stop().destroy();
    }

    @Test
    public void theIdeaDialogIsOneEmptyFieldWithoutTemplateTypeOrDiagnostics() {
        AlertDialog dialog = openIdea();
        assertEquals(text(R.string.feedback_idea_title), title(dialog));
        assertEquals(1, all(dialog, EditText.class).size());
        assertEquals("", field(dialog).getText().toString());
        assertEquals(List.of(), all(dialog, Spinner.class));
        assertEquals(List.of(), all(dialog, CheckBox.class));
        for (TextView view : all(dialog, TextView.class)) {
            assertFalse(view.getText().toString(), view.getText().toString().contains("##"));
        }
        assertNull("The problem report stays closed", controller.get().getActiveIssueReportDialog());
    }

    @Test
    public void nothingLeavesTheAppBeforeTheUserTapsAnAction() {
        AlertDialog dialog = openIdea();
        field(dialog).setText(IDEA);
        assertNull(shadowOf(controller.get()).getNextStartedActivity());
        assertFalse(clipboard().hasPrimaryClip());
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
        ShadowLooper.idleMainLooper();
        assertFalse(dialog.isShowing());
        assertNull(shadowOf(controller.get()).getNextStartedActivity());
        assertFalse(clipboard().hasPrimaryClip());
    }

    @Test
    public void anEmptyOrBlankIdeaCannotBeSent() {
        AlertDialog dialog = openIdea();
        Button open = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        Button share = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
        for (String blank : new String[] {"", " \n\t"}) {
            field(dialog).setText(blank);
            assertFalse(open.isEnabled());
            assertFalse(share.isEnabled());
            assertFalse(mail(dialog).isEnabled());
        }
        field(dialog).setText(IDEA);
        assertTrue(open.isEnabled());
        assertTrue(share.isEnabled());
        assertTrue(mail(dialog).isEnabled());
        field(dialog).setText("");
        assertFalse(open.isEnabled());
        assertFalse(share.isEnabled());
    }

    @Test
    public void openingCopiesOnlyTheUsersWordsAndPassesOnlyTheType() {
        AlertDialog dialog = openIdea();
        field(dialog).setText(IDEA);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();

        assertEquals(IDEA, clipboard().getPrimaryClip().getItemAt(0).getText().toString());
        assertTrue(clipboard().getPrimaryClip().getDescription().getExtras()
                .getBoolean(ClipDescription.EXTRA_IS_SENSITIVE));
        Intent opened = shadowOf(controller.get()).getNextStartedActivity();
        assertEquals(Intent.ACTION_VIEW, opened.getAction());
        Uri uri = opened.getData();
        assertEquals("https://keepadb.roteson.de/feedback",
                uri.buildUpon().clearQuery().build().toString());
        assertEquals(Set.of("issueType"), uri.getQueryParameterNames());
        assertEquals("suggestion", uri.getQueryParameter("issueType"));
        assertNull("One tap opens one page", shadowOf(controller.get()).getNextStartedActivity());
        assertTrue("The text stays until the user closes it", dialog.isShowing());
        assertEquals(IDEA, field(dialog).getText().toString());
        assertTrue("The next step is shown in the dialog", all(dialog, TextView.class).stream()
                .anyMatch(v -> text(R.string.feedback_draft_copied).contentEquals(v.getText())));
    }

    @Test
    public void sharingSendsOnlyTheUsersWords() {
        AlertDialog dialog = openIdea();
        field(dialog).setText(IDEA);
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).performClick();

        Intent chooser = shadowOf(controller.get()).getNextStartedActivity();
        assertEquals(Intent.ACTION_CHOOSER, chooser.getAction());
        Intent send = chooser.getParcelableExtra(Intent.EXTRA_INTENT, Intent.class);
        assertEquals(Intent.ACTION_SEND, send.getAction());
        assertEquals("text/plain", send.getType());
        assertEquals(IDEA, send.getStringExtra(Intent.EXTRA_TEXT));
        assertFalse(clipboard().hasPrimaryClip());
        assertTrue(dialog.isShowing());
    }

    @Test
    public void aMissingBrowserShowsAToastAndKeepsTheText() {
        AlertDialog dialog = openIdea();
        field(dialog).setText(IDEA);
        shadowOf(RuntimeEnvironment.getApplication()).checkActivities(true);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        assertEquals(text(R.string.settings_no_browser_found), ShadowToast.getTextOfLatestToast());
        assertTrue(dialog.isShowing());
        assertEquals(IDEA, field(dialog).getText().toString());
    }

    @Test
    @Config(shadows = SettingsIssueReportDialogTest.BrokenClipboard.class)
    public void aClipboardFailureKeepsTheTextAndOpensNothing() {
        AlertDialog dialog = openIdea();
        field(dialog).setText(IDEA);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        assertEquals(text(R.string.feedback_copy_failed), ShadowToast.getTextOfLatestToast());
        assertNull(shadowOf(controller.get()).getNextStartedActivity());
        assertEquals(IDEA, field(dialog).getText().toString());
    }

    @Test
    public void repeatedRotationKeepsTheUnfinishedTextAndOnlyTheIdeaDialog() {
        field(openIdea()).setText(IDEA);
        for (int i = 0; i < 2; i++) {
            rotate();
            AlertDialog dialog = latest();
            assertTrue(dialog.isShowing());
            assertEquals(text(R.string.feedback_idea_title), title(dialog));
            assertEquals(IDEA, field(dialog).getText().toString());
            assertTrue(dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled());
            assertNull(controller.get().getActiveIssueReportDialog());
            assertNull(shadowOf(controller.get()).getNextStartedActivity());
        }
        latest().cancel();
        ShadowLooper.idleMainLooper();
        ShadowDialog.reset();
        rotate();
        assertNull("A cancelled idea does not come back", ShadowDialog.getLatestDialog());
    }

    @Test
    public void leavingTheHelpPageClosesTheDialogAndItStaysClosed() {
        AlertDialog dialog = openIdea();
        field(dialog).setText(IDEA);
        controller.newIntent(SettingsActivity.entryIntent(controller.get(), "timer"));
        ShadowLooper.idleMainLooper();
        assertEquals("timer", controller.get().currentTopic());
        assertFalse(dialog.isShowing());
        ShadowDialog.reset();
        rotate();
        assertNull(ShadowDialog.getLatestDialog());

        controller.get().openTopic("help");
        assertEquals("A new idea starts empty", "", field(openIdea()).getText().toString());
    }

    @Test
    public void mailingOpensAnAddressedDraftWithOnlyTheUsersWordsAndCanBeRepeated() {
        AlertDialog dialog = openIdea();
        // The second round stands for a user who cancelled the email and edited the text.
        for (String idea : new String[] {IDEA, "1 + 1 = 100 % #sure"}) {
            field(dialog).setText(idea);
            mail(dialog).performClick();

            Intent opened = shadowOf(controller.get()).getNextStartedActivity();
            assertEquals("Only email apps, no chooser", Intent.ACTION_SENDTO, opened.getAction());
            assertNull(opened.getExtras());
            assertEquals("mailto:feedback@roteson.de?subject="
                    + Uri.encode(text(R.string.app_name) + ": " + text(R.string.feedback_idea_title))
                    + "&body=" + Uri.encode(idea.replace("\n", "\r\n")), opened.getDataString());
            assertNull("One tap opens one draft", shadowOf(controller.get()).getNextStartedActivity());
            assertFalse(clipboard().hasPrimaryClip());
            assertTrue(dialog.isShowing());
            assertEquals(idea, field(dialog).getText().toString());
        }
    }

    @Test
    public void everyLineBreakOfTheMailBodyIsCrLf() {
        AlertDialog dialog = openIdea();
        field(dialog).setText("a\nb\r\nc\rd\n\ne");
        mail(dialog).performClick();
        String uri = shadowOf(controller.get()).getNextStartedActivity().getDataString();
        assertEquals("a%0D%0Ab%0D%0Ac%0D%0Ad%0D%0A%0D%0Ae",
                uri.substring(uri.indexOf("&body=") + "&body=".length()));
    }

    @Test
    public void aLongIdeaReachesTheMailAppInFullWithoutTheClipboard() {
        // 30,000 letters fit the address; a CJK character needs nine characters there.
        AlertDialog dialog = openIdea();
        field(dialog).setText("a".repeat(30_000));
        mail(dialog).performClick();
        assertTrue(shadowOf(controller.get()).getNextStartedActivity().getDataString()
                .endsWith("&body=" + "a".repeat(30_000)));

        for (String big : new String[] {"a".repeat(70_000), "\u6f22".repeat(20_000),
                "\u6f22\n".repeat(60_000), "b".repeat(128 * 1024)}) {
            field(dialog).setText(big);
            mail(dialog).performClick();
            Intent opened = shadowOf(controller.get()).getNextStartedActivity();
            assertEquals(Intent.ACTION_SENDTO, opened.getAction());
            assertEquals("mailto:feedback@roteson.de", opened.getDataString());
            assertEquals(text(R.string.app_name) + ": " + text(R.string.feedback_idea_title),
                    opened.getStringExtra(Intent.EXTRA_SUBJECT));
            assertEquals(big, opened.getStringExtra(Intent.EXTRA_TEXT));
            assertFalse(clipboard().hasPrimaryClip());
            assertFalse(shown(dialog, text(R.string.feedback_draft_copied)));
            assertFalse(shown(dialog, text(R.string.webhook_copy_done)));
            assertEquals(big, field(dialog).getText().toString());
        }
    }

    @Test
    @Config(sdk = {31, 34})
    public void anExtremeIdeaIsCopiedInFullWithoutTheWebsiteInstruction() {
        String huge = "a".repeat(128 * 1024 + 1);
        AlertDialog dialog = openIdea();
        field(dialog).setText(huge);
        mail(dialog).performClick();
        Intent opened = shadowOf(controller.get()).getNextStartedActivity();
        assertEquals("mailto:feedback@roteson.de?subject=" + Uri.encode(
                text(R.string.app_name) + ": " + text(R.string.feedback_idea_title)),
                opened.getDataString());
        assertNull(opened.getExtras());
        assertEquals(huge, clipboard().getPrimaryClip().getItemAt(0).getText().toString());
        assertTrue(clipboard().getPrimaryClip().getDescription().getExtras()
                .getBoolean("android.content.extra.IS_SENSITIVE"));
        assertShown(dialog, text(R.string.webhook_copy_done));
        assertFalse(shown(dialog, text(R.string.feedback_draft_copied)));
        assertFalse(text(R.string.feedback_draft_copied)
                .equals(ShadowToast.getTextOfLatestToast()));
        assertEquals(huge, field(dialog).getText().toString());

        field(dialog).setText(IDEA);
        mail(dialog).performClick();
        assertFalse("An old message does not stay", shown(dialog, text(R.string.webhook_copy_done)));
    }

    @Test
    @Config(shadows = SettingsIssueReportDialogTest.BrokenClipboard.class)
    public void anExtremeIdeaThatCannotBeCopiedOpensNothingAndStays() {
        String huge = "a".repeat(128 * 1024 + 1);
        AlertDialog dialog = openIdea();
        field(dialog).setText(huge);
        mail(dialog).performClick();
        assertNull(shadowOf(controller.get()).getNextStartedActivity());
        assertShown(dialog, text(R.string.feedback_copy_failed));
        assertEquals(huge, field(dialog).getText().toString());
    }

    /** Stands for a failed binder transaction, which Android reports as a RuntimeException. */
    public static class FailingSettingsActivity extends SettingsActivity {
        @Override
        public void startActivity(Intent intent) {
            throw new RuntimeException("Failure from system");
        }
    }

    @Test
    public void anUnexpectedStartFailureKeepsTheDialogAndTheText() {
        ActivityController<FailingSettingsActivity> failing =
                Robolectric.buildActivity(FailingSettingsActivity.class).setup();
        failing.get().openTopic("help");
        failing.get().findViewById(R.id.settings_general_feedback).performClick();
        ShadowLooper.idleMainLooper();
        AlertDialog dialog = latest();
        field(dialog).setText(IDEA);
        mail(dialog).performClick();
        assertShown(dialog, controller.get().getString(
                R.string.feedback_mail_no_app, "feedback@roteson.de"));
        assertEquals(IDEA, field(dialog).getText().toString());
        failing.pause().stop().destroy();
    }

    @Test
    public void aMissingMailAppNamesTheAddressAndKeepsTheText() {
        AlertDialog dialog = openIdea();
        field(dialog).setText(IDEA);
        shadowOf(RuntimeEnvironment.getApplication()).checkActivities(true);
        String message = controller.get().getString(
                R.string.feedback_mail_no_app, "feedback@roteson.de");
        assertFalse(shown(dialog, message));
        mail(dialog).performClick();
        assertTrue(message.contains("feedback@roteson.de"));
        TextView status = assertShown(dialog, message);
        assertTrue("The address can be copied", status.isTextSelectable());
        assertEquals(View.ACCESSIBILITY_LIVE_REGION_POLITE, status.getAccessibilityLiveRegion());
        assertEquals(View.TEXT_DIRECTION_LOCALE, status.getTextDirection());
        assertNull("Android 12 cuts a toast after two lines", ShadowToast.getLatestToast());
        assertTrue(dialog.isShowing());
        assertEquals(IDEA, field(dialog).getText().toString());
    }

    @Test
    public void aMissingShareTargetKeepsTheDialogAndTheText() {
        AlertDialog dialog = openIdea();
        field(dialog).setText(IDEA);
        shadowOf(RuntimeEnvironment.getApplication()).checkActivities(true);
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
        assertTrue(dialog.isShowing());
        assertEquals(IDEA, field(dialog).getText().toString());
    }

    @Test
    public void aRepeatedHelpLinkClosesTheIdeaDialog() {
        for (String target : new String[] {"help.about", "help.report_problem"}) {
            AlertDialog dialog = openIdea();
            controller.newIntent(SettingsActivity.entryIntent(controller.get(), target));
            ShadowLooper.idleMainLooper();
            assertEquals("help", controller.get().currentTopic());
            assertFalse(target, dialog.isShowing());
        }
    }

    @Test
    public void aCancelledDialogIsNotHeldOn() throws Exception {
        openIdea().cancel();
        ShadowLooper.idleMainLooper();
        Object page = read(controller.get(), "pages", Map.class).get("help");
        Object idea = read(page, "ideaDialog", Object.class);
        assertNull(read(idea, "dialog", Object.class));
        assertNull(read(idea, "field", Object.class));
    }

    private static <T> T read(Object owner, String name, Class<T> type) throws Exception {
        java.lang.reflect.Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return type.cast(field.get(owner));
    }

    @Test
    public void aTapOutsideDoesNotThrowTheTextAway() {
        assertFalse(shadowOf(openIdea()).isCancelableOnTouchOutside());
    }

    @Test
    public void textSizesTouchTargetsLabelAndDirectionAreAccessible() {
        AlertDialog dialog = openIdea();
        float density = controller.get().getResources().getDisplayMetrics().density;
        float minText = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 14,
                controller.get().getResources().getDisplayMetrics());
        EditText field = field(dialog);
        ViewGroup content = (ViewGroup) field.getParent();
        for (TextView view : all(content, TextView.class)) {
            assertTrue(view.getText() + " is too small", view.getTextSize() >= minText);
            assertEquals(View.TEXT_DIRECTION_LOCALE, view.getTextDirection());
        }
        assertTrue(all(content, TextView.class).stream().anyMatch(v ->
                text(R.string.feedback_idea_label).contentEquals(v.getText())
                        && field.getId() != View.NO_ID && v.getLabelFor() == field.getId()));
        assertTrue(field.getMinimumHeight() >= 48 * density);
        assertTrue(mail(dialog).getMinHeight() >= 48 * density);
        for (int which : new int[] {AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEUTRAL,
                AlertDialog.BUTTON_NEGATIVE}) {
            assertTrue(dialog.getButton(which).getMinHeight() >= 48 * density);
        }
    }

    @Test
    public void theHelpPageExplainsBothWaysAndHasOnePrimaryButton() {
        for (int id : new int[] {R.string.feedback_problem_summary, R.string.feedback_idea_summary}) {
            assertEquals(1, all(controller.get().findViewById(R.id.settings_feedback_panel),
                    TextView.class).stream().filter(v -> text(id).contentEquals(v.getText())).count());
        }
        assertEquals(R.drawable.bg_btn_primary, background(R.id.settings_issue_report));
        assertEquals(R.drawable.bg_btn_secondary, background(R.id.settings_general_feedback));
    }

    private int background(int id) {
        return shadowOf(controller.get().findViewById(id).getBackground()).getCreatedFromResId();
    }

    private AlertDialog openIdea() {
        controller.get().findViewById(R.id.settings_general_feedback).performClick();
        ShadowLooper.idleMainLooper();
        AlertDialog dialog = latest();
        assertTrue(dialog.isShowing());
        return dialog;
    }

    private static AlertDialog latest() {
        Dialog dialog = ShadowDialog.getLatestDialog();
        assertNotNull("A dialog must be open", dialog);
        return (AlertDialog) dialog;
    }

    private void rotate() {
        Bundle state = new Bundle();
        controller.saveInstanceState(state);
        controller.pause().stop().destroy();
        ShadowLooper.idleMainLooper();
        controller = Robolectric.buildActivity(SettingsActivity.class).setup(state);
        ShadowLooper.idleMainLooper();
    }

    private String text(int id) {
        return controller.get().getString(id);
    }

    private ClipboardManager clipboard() {
        return controller.get().getSystemService(ClipboardManager.class);
    }

    private static String title(AlertDialog dialog) {
        return shadowOf(dialog).getTitle().toString();
    }

    private static boolean shown(AlertDialog dialog, String message) {
        return all(dialog, TextView.class).stream().anyMatch(v ->
                v.getVisibility() == View.VISIBLE && message.contentEquals(v.getText()));
    }

    private static TextView assertShown(AlertDialog dialog, String message) {
        assertTrue("Not shown in the dialog: " + message, shown(dialog, message));
        assertTrue(dialog.isShowing());
        return all(dialog, TextView.class).stream()
                .filter(v -> message.contentEquals(v.getText())).findFirst().get();
    }

    private Button mail(AlertDialog dialog) {
        return all(dialog, Button.class).stream()
                .filter(b -> text(R.string.feedback_mail_button).contentEquals(b.getText()))
                .findFirst().orElseThrow(() -> new AssertionError("No email button"));
    }

    private static EditText field(AlertDialog dialog) {
        return all(dialog, EditText.class).get(0);
    }

    private static <T extends View> List<T> all(AlertDialog dialog, Class<T> type) {
        return all(dialog.getWindow().getDecorView(), type);
    }

    private static <T extends View> List<T> all(View root, Class<T> type) {
        List<T> found = new ArrayList<>();
        if (type.isInstance(root)) found.add(type.cast(root));
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) found.addAll(all(group.getChildAt(i), type));
        }
        return found;
    }
}
