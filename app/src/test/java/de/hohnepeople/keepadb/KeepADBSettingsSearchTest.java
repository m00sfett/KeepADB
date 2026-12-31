package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import androidx.test.platform.app.InstrumentationRegistry;

import de.hohnepeople.keepadb.catalog.Catalog;
import de.hohnepeople.keepadb.ui.KeepADBUiKit;
import de.hohnepeople.keepadb.ui.KeepADBValueRow;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.ArrayList;
import java.util.List;

/** #1442: the settings search on its own, with a small catalog of framework strings. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "en-w360dp-h200dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE) // real heights, so the page scrolls
public class KeepADBSettingsSearchTest {
    // English texts: "Copy", "Paste", "Cancel", "Select all", "Cut".
    private static final int COPY = android.R.string.copy;
    private static final int PASTE = android.R.string.paste;
    private static final int CANCEL = android.R.string.cancel;
    private static final int SELECT_ALL = android.R.string.selectAll;
    private static final int CUT = android.R.string.cut;

    private static boolean parentOn;
    private static boolean lockOn;
    private static boolean copyAvailable;
    private static final List<String> opened = new ArrayList<>();

    private static final Catalog CATALOG = new Catalog(new Catalog.Group("g", 0,
            new Catalog.Topic("a", CUT,
                    entry("a.copy", COPY).availableWhen(c -> copyAvailable),
                    entry("a.parent", SELECT_ALL).satisfiedWhen(c -> parentOn),
                    entry("a.lock", CANCEL).satisfiedWhen(c -> lockOn)),
            new Catalog.Topic("b", 0,
                    entry("b.child", PASTE).requires("a.parent").requiresOff("a.lock"),
                    entry("b.last", CUT).describedBy(COPY))));

    private static Catalog.Entry entry(String id, int title) {
        return new Catalog.Entry(id, title, c -> new Intent("test"), 0);
    }

    /** A scrolling page with the search first, as Settings embeds it. */
    public static final class Page extends Activity {
        KeepADBSettingsSearch search;
        View overview;
        ScrollView scroll;

        @Override
        protected void onCreate(Bundle state) {
            setTheme(R.style.Theme_KeepADB);
            super.onCreate(state);
            overview = new View(this);
            overview.setMinimumHeight(2000);
            search = new KeepADBSettingsSearch(this, CATALOG, overview,
                    (entry, row) -> opened.add(entry.id));
            LinearLayout column = new LinearLayout(this);
            column.setOrientation(LinearLayout.VERTICAL);
            column.addView(search);
            column.addView(overview);
            scroll = new ScrollView(this);
            scroll.setId(R.id.settings_scroll_view);
            scroll.addView(column);
            setContentView(scroll);
        }
    }

    private ActivityController<Page> controller;
    private Page page;

    @Before
    public void setUp() {
        parentOn = false;
        lockOn = false;
        copyAvailable = true;
        opened.clear();
        // A keyboard or a remote: rows take the focus.
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false);
        controller = Robolectric.buildActivity(Page.class).setup();
        page = controller.get();
    }

    private EditText field() {
        return page.findViewById(R.id.settings_search_field);
    }

    private void type(String query) {
        field().setText(query);
        layout();
    }

    private void layout() {
        View root = page.getWindow().getDecorView();
        root.measure(View.MeasureSpec.makeMeasureSpec(root.getWidth(), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(root.getHeight(), View.MeasureSpec.EXACTLY));
        root.layout(0, 0, root.getWidth(), root.getHeight());
    }

    private static <T extends View> List<T> shown(View root, Class<T> type) {
        List<T> found = new ArrayList<>();
        if (root.getVisibility() != View.VISIBLE) return found;
        if (type.isInstance(root)) found.add(type.cast(root));
        if (root instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) root).getChildCount(); i++) {
                found.addAll(shown(((ViewGroup) root).getChildAt(i), type));
            }
        }
        return found;
    }

    private List<KeepADBValueRow> rows() {
        return shown(page.search, KeepADBValueRow.class);
    }

    /** What TalkBack reads for each result. */
    private List<String> results() {
        List<String> texts = new ArrayList<>();
        for (View row : rows()) texts.add(row.getContentDescription().toString());
        return texts;
    }

    private boolean overviewShown() {
        return page.overview.getVisibility() == View.VISIBLE;
    }

    @Test
    public void aQueryReplacesTheOverviewWithResultsThatNameTheirTopic() {
        assertTrue(overviewShown());
        assertEquals(List.of(), results());
        type("copy");
        assertFalse(overviewShown());
        assertEquals(List.of("Copy, Cut", "Cut"), results());
        assertEquals("typing opens nothing", List.of(), opened);
        for (String blank : new String[]{"", "  ", " - "}) {
            type("copy");
            type(blank);
            assertTrue(overviewShown());
            assertEquals(List.of(), results());
            assertEquals("no empty state without a query", List.of(),
                    shown(page.search, Button.class));
        }
    }

    @Test
    public void resultsFollowTheOrderOfTheNewQuery() {
        type("cut"); // b.last by its title, then the topic of the others
        assertEquals(List.of("Cut", "Copy, Cut", "Select all, Cut", "Cancel, Cut"), results());
        type("c");
        assertEquals(List.of("Copy, Cut", "Select all, Cut", "Cancel, Cut", "Cut"), results()
                .stream().filter(text -> !text.startsWith("Paste")).toList());
        type("copy");
        assertEquals(List.of("Copy, Cut", "Cut"), results());
    }

    @Test
    public void aResultOpensExactlyItsEntry() {
        type("copy");
        rows().get(1).performClick();
        assertEquals(List.of("b.last"), opened);
        assertEquals("the query stays for the way back", "copy", field().getText().toString());
    }

    @Test
    public void anUnmetPrerequisiteIsNamedAndOpenedInstead() {
        type("paste");
        assertEquals(List.of("Paste, Required first: Select all"), results());
        rows().get(0).performClick();
        parentOn = true;
        lockOn = true;
        page.search.refresh();
        assertEquals(List.of("Paste, Turn off first: Cancel"), results());
        rows().get(0).performClick();
        lockOn = false;
        rows().get(0).performClick(); // nobody refreshed: the state at the tap counts
        assertEquals(List.of("a.parent", "a.lock", "b.child"), opened);
        assertEquals(List.of("Paste"), results());
    }

    /** S-4: Back finds the row that was used, not the prerequisite it led to. */
    @Test
    public void backNavigationCanIdentifyTheOriginalResultEvenWhenItOpensAPrerequisite() {
        type("paste");
        KeepADBValueRow row = rows().get(0);
        row.performClick();
        assertEquals(List.of("a.parent"), opened);
        assertEquals("search:b.child", row.getTag());
        assertSame(row, page.scroll.findViewWithTag("search:b.child"));
    }

    @Test
    public void aResultThatBecameUnusableOpensNothing() {
        type("copy");
        copyAvailable = false;
        rows().get(0).performClick();
        assertEquals(List.of(), opened);
        assertEquals(List.of("Cut"), results());
    }

    @Test
    public void anEmptyResultLeadsBackToTheOverview() {
        type("nonsense");
        assertFalse(overviewShown());
        List<Button> buttons = shown(page.search, Button.class);
        assertEquals(1, buttons.size());
        assertEquals(page.getString(R.string.settings_search_show_all),
                buttons.get(0).getText().toString());
        buttons.get(0).performClick();
        assertTrue(overviewShown());
        assertEquals("", field().getText().toString());
        assertTrue(field().isFocused());
        assertEquals(List.of(), shown(page.search, Button.class));
    }

    @Test
    public void clearingTellsWhetherThereWasAQuery() {
        assertFalse(page.search.clear());
        type("copy");
        assertTrue(page.search.clear());
        assertTrue(overviewShown());
        assertFalse(page.search.clear());
    }

    /** Coming back to the page: only what changed is redrawn. */
    @Test
    public void refreshingKeepsFocusAndScrollPosition() {
        type("c");
        KeepADBValueRow last = rows().get(rows().size() - 1);
        assertTrue(last.requestFocus());
        layout();
        int scrolled = page.scroll.getScrollY();
        assertTrue("the page has to scroll for this test", scrolled > 0);
        parentOn = true;
        controller.pause().stop().restart().start().resume();
        page.search.refresh();
        layout();
        assertSame(last, rows().get(rows().size() - 1));
        assertTrue(last.isFocused());
        assertEquals(scrolled, page.scroll.getScrollY());
    }

    /** S-5: rotation, a theme change or a killed process. */
    @Test
    public void recreationRestoresQueryResultsScrollAndFocus() {
        type("c");
        List<String> before = results();
        rows().get(rows().size() - 2).requestFocus(); // not the last: focusing alone scrolls less
        layout();
        page.scroll.scrollBy(0, 10);
        int scrolled = page.scroll.getScrollY();
        assertTrue("the page has to scroll for this test", scrolled > 0);
        Bundle state = new Bundle();
        controller.pause().stop().saveInstanceState(state).destroy();

        controller = Robolectric.buildActivity(Page.class).setup(state);
        page = controller.get();
        layout();
        assertEquals("c", field().getText().toString());
        assertEquals(before, results());
        assertFalse(overviewShown());
        assertTrue(rows().get(rows().size() - 2).isFocused());
        assertEquals(scrolled, page.scroll.getScrollY());
        assertEquals("restoring opens nothing", List.of(), opened);
    }

    @Test
    public void theFieldNamesItselfAndStaysPrivate() {
        assertEquals(page.getString(R.string.settings_search_hint),
                String.valueOf(field().getHint()));
        assertEquals(View.IMPORTANT_FOR_AUTOFILL_NO, field().getImportantForAutofill());
        assertTrue(field().getMinimumHeight() >= KeepADBUiKit.dp(page, 48));
        assertNotNull(field().getBackground());
    }

    /** S-4: with only spaces or a hyphen the overview is shown, so Back must leave at once. */
    @Test
    public void clearingABlankFieldIsNoSearchThatEnds() {
        for (String blank : new String[]{"   ", "-"}) {
            type(blank);
            field().clearFocus();
            page.overview.setFocusable(true);
            assertTrue(page.overview.requestFocus());
            assertFalse(blank, page.search.clear());
            assertEquals("", field().getText().toString());
            assertTrue("the focus stays", page.overview.isFocused());
        }
    }
}
