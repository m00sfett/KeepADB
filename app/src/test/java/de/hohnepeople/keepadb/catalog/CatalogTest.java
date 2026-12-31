package de.hohnepeople.keepadb.catalog;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** #1441: the catalog types on their own, without the entries of KeepADB. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class CatalogTest {
    // Framework strings stand in for the app's, because these types must not need the app.
    private static final int CANCEL = android.R.string.cancel;
    private static final int COPY = android.R.string.copy;
    private static final int PASTE = android.R.string.paste;

    private Context context;
    private boolean parentOn;
    private boolean grandparentOn;
    private boolean available = true;
    private Catalog catalog;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        catalog = new Catalog(new Catalog.Group("g", 0,
                new Catalog.Topic("a", 0,
                        entry("a.grandparent", COPY).satisfiedWhen(c -> grandparentOn),
                        entry("a.parent", COPY).requires("a.grandparent")
                                .satisfiedWhen(c -> parentOn)),
                new Catalog.Topic("b", PASTE,
                        entry("b.child", CANCEL).describedBy(COPY).requires("a.parent")
                                .availableWhen(c -> available))));
    }

    private static Catalog.Entry entry(String id, int title) {
        return new Catalog.Entry(id, title, c -> new Intent("test"), 0);
    }

    private List<String> search(String query) {
        return catalog.search(context, query).stream().map(e -> e.id).collect(Collectors.toList());
    }

    @Test
    public void findsAnEntryAndItsTopicById() {
        assertEquals("b.child", catalog.entry("b.child").id);
        assertEquals("b", catalog.topicOf(catalog.entry("b.child")).id);
        assertNull("a stored ID may be gone after an update", catalog.entry("b.gone"));
    }

    @Test
    public void titleMatchesComeBeforeMatchesInTermsAndTopic() {
        assertEquals(List.of("a.grandparent", "a.parent", "b.child"), search("copy"));
        assertEquals("the topic title counts", List.of("b.child"), search("paste"));
        assertEquals("every word must match", List.of("b.child"), search("  copy   CANCEL "));
        assertEquals(List.of(), search("copy nonsense"));
    }

    @Test
    public void anEmptyQueryFindsNothing() {
        assertEquals(List.of(), search(""));
        assertEquals(List.of(), search("  \u3000 "));
        assertEquals("a lone hyphen is no search word", List.of(), search(" - "));
    }

    @Test
    public void unavailableEntriesAreNotFound() {
        available = false;
        assertEquals(List.of(), search("cancel"));
    }

    /** #1442: reading a state can write diagnostics or tidy up, so typing reads as few as possible. */
    @Test
    public void onlyEntriesWithMatchingTextHaveTheirStateRead() {
        List<String> read = new ArrayList<>();
        catalog = new Catalog(new Catalog.Group("g", 0, new Catalog.Topic("t", 0,
                entry("t.parent", COPY)
                        .satisfiedWhen(c -> read.add("parent satisfied"))
                        .availableWhen(c -> read.add("parent available")),
                entry("t.child", CANCEL).requires("t.parent")
                        .availableWhen(c -> read.add("child available")))));
        assertEquals(List.of(), search("nonsense"));
        assertEquals(List.of(), read);
        assertEquals(List.of("t.child"), search("cancel"));
        assertEquals(List.of("child available", "parent satisfied"), read);
    }

    @Test
    public void namesTheOutermostUnmetPrerequisite() {
        Catalog.Entry child = catalog.entry("b.child");
        assertUnmet("a.grandparent", false, child);
        grandparentOn = true;
        assertUnmet("a.parent", false, child);
        parentOn = true;
        assertNull(catalog.unmetPrerequisite(context, child));
        assertEquals("an unmet prerequisite does not hide the entry",
                List.of("b.child"), search("cancel"));
    }

    private void assertUnmet(String id, boolean mustBeOff, Catalog.Entry entry) {
        Catalog.Prerequisite unmet = catalog.unmetPrerequisite(context, entry);
        assertNotNull(entry.id, unmet);
        assertEquals(id, unmet.entry.id);
        assertEquals(id + " must be off", mustBeOff, unmet.mustBeOff);
    }

    @Test
    public void tellsAnEntryThatMustBeOffFromOneThatMustBeOn() {
        catalog = new Catalog(new Catalog.Group("g", 0, new Catalog.Topic("t", 0,
                entry("t.grant", COPY).satisfiedWhen(c -> grandparentOn),
                entry("t.lock", COPY).requires("t.grant").satisfiedWhen(c -> parentOn),
                entry("t.locked", CANCEL).requiresOff("t.lock"),
                entry("t.needing", CANCEL).requires("t.lock"))));
        Catalog.Entry locked = catalog.entry("t.locked");
        Catalog.Entry needing = catalog.entry("t.needing");
        grandparentOn = true;
        assertNull(catalog.unmetPrerequisite(context, locked));
        assertUnmet("t.lock", false, needing);
        parentOn = true;
        assertUnmet("t.lock", true, locked);
        assertNull(catalog.unmetPrerequisite(context, needing));
        grandparentOn = false;
        assertUnmet("t.grant", false, locked);
        assertRejected(entry("t.a", COPY).satisfiedWhen(c -> true).requiresOff("t.b"),
                entry("t.b", COPY).satisfiedWhen(c -> true).requires("t.a"));
    }

    @Test
    public void aResultNeverLeadsToAnUnusablePrerequisite() {
        catalog = new Catalog(new Catalog.Group("g", 0, new Catalog.Topic("t", 0,
                entry("t.lock", COPY).satisfiedWhen(c -> parentOn).availableWhen(c -> available),
                entry("t.needing", CANCEL).requires("t.lock"))));
        available = false;
        assertEquals(List.of(), search("cancel"));
        available = true;
        assertEquals(List.of("t.needing"), search("cancel"));
        available = false;
        parentOn = true;
        assertEquals(List.of("t.needing"), search("cancel"));
    }

    @Test
    public void rejectsBrokenRegistrations() {
        assertRejected(entry("t.a", COPY), entry("t.a", CANCEL));
        assertRejected(entry("other.a", COPY));
        assertRejected(entry("t.a", COPY).requires("t.missing"));
        assertRejected(entry("t.a", COPY), entry("t.b", COPY).requires("t.a"));
    }

    @Test
    public void rejectsPrerequisitesThatRequireEachOther() {
        Catalog.Condition no = c -> false;
        // Two ways to the same prerequisite are fine.
        new Catalog(new Catalog.Group("g", 0, new Catalog.Topic("t", 0,
                entry("t.a", COPY).satisfiedWhen(no),
                entry("t.b", COPY).satisfiedWhen(no).requires("t.a"),
                entry("t.c", COPY).requires("t.a", "t.b"))));
        assertRejected(entry("t.a", COPY).satisfiedWhen(no).requires("t.a"));
        assertRejected(entry("t.a", COPY).satisfiedWhen(no).requires("t.c"),
                entry("t.b", COPY).satisfiedWhen(no).requires("t.a"),
                entry("t.c", COPY).satisfiedWhen(no).requires("t.b"));
    }

    private static void assertRejected(Catalog.Entry... entries) {
        assertThrows(IllegalArgumentException.class, () -> new Catalog(
                new Catalog.Group("g", 0, new Catalog.Topic("t", 0, entries))));
    }

    /** What people type differs from the stored text in case, accents, hyphens and spacing. */
    @Test
    public void foldingIgnoresHowAWordIsTyped() {
        assertEquals(Catalog.fold("Wi-Fi"), Catalog.fold("wifi"));
        assertEquals(Catalog.fold("Keep\u2011Alive"), Catalog.fold("keepalive"));
        assertEquals(Catalog.fold("Minuterie prolongée"), Catalog.fold("minuterie PROLONGEE"));
        assertEquals("German sharp s", Catalog.fold("schließen"), Catalog.fold("SCHLIESSEN"));
        assertEquals("Turkish dotted I", Catalog.fold("İzin"), Catalog.fold("izin"));
        assertEquals("Turkish dotless i", Catalog.fold("Işık"), Catalog.fold("ışık"));
        assertEquals("Arabic hamza", Catalog.fold("أمان"), Catalog.fold("امان"));
        assertEquals("Persian joiner", Catalog.fold("می\u200cشود"), Catalog.fold("میشود"));
        assertTrue("Greek final sigma",
                Catalog.fold("ρυθμίσεις").contains(Catalog.fold("ρυθμίς")));
        assertFalse("Japanese voicing marks distinguish words",
                Catalog.fold("ガス").equals(Catalog.fold("カス")));
    }

    @Test
    public void typesDoNotDependOnTheRootPackage() throws IOException {
        Path root = Paths.get("").toAbsolutePath();
        if (!Files.isDirectory(root.resolve("src/main"))) root = root.resolve("app");
        Path sources = root.resolve("src/main/java/de/hohnepeople/keepadb/catalog");
        try (java.util.stream.Stream<Path> files = Files.list(sources)) {
            for (Path file : files.toArray(Path[]::new)) {
                String own = "package de.hohnepeople.keepadb.catalog;";
                String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
                assertTrue(file.toString(), text.startsWith(own));
                assertFalse(file.toString(),
                        text.substring(own.length()).contains("de.hohnepeople.keepadb"));
            }
        }
    }
}
