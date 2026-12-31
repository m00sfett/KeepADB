package de.hohnepeople.keepadb;

import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.provider.Settings;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * #1453: one device that updates an installed KeepADB. It takes the stored files of an older version
 * from {@code src/test/resources/upgrade}, starts this version's process on them as Android does after
 * an update, and can kill that process before any of its writes.
 *
 * <p>This runs in one JVM on synthetic data. It is no in-place update: nothing here shows that the
 * signature, the permissions, the Keystore, alarms or placed widgets survive one.
 */
final class KeepADBUpgradeTestSupport {
    static final String FILLED = "v1.18.0/filled";
    static final String FRESH = "v1.18.0/fresh";
    static final String PENDING = "v1.18.0/pending";
    static final String OLDER = "before-1.18.0";

    static final String PREFS = "keepadb_prefs";
    static final String EVENTS = "keepadb_diagnostics/events";
    static final int NEVER = Integer.MAX_VALUE;

    /** One line of inventory.tsv. */
    static final class Row {
        final String store;
        final Pattern key;
        final String type;
        final String kind;

        Row(String[] columns) {
            store = columns[0];
            key = Pattern.compile(columns[1]);
            type = columns[2];
            kind = columns[3];
        }

        boolean matches(String path) {
            return path.startsWith(store + "/")
                    && key.matcher(path.substring(store.length() + 1)).matches();
        }

        @Override
        public String toString() {
            return store + "/" + key;
        }
    }

    /** Ends the simulated process; an Error, so no production catch block survives it. */
    private static final class ProcessDeath extends Error {
        ProcessDeath() {
            super("process death", null, false, false);
        }
    }

    final KeepADBForceTestSupport.TestClock clock = new KeepADBForceTestSupport.TestClock();
    /** The system switch: it outlives the app's process and counts what the app wrote to it. */
    KeepADBFakeSettingsGateway gateway = new KeepADBFakeSettingsGateway(false);
    /** Every webhook request the app tried to send. */
    final KeepADBFakeHttpTransport network = new KeepADBFakeHttpTransport();
    private final Application application;
    private final List<Row> inventory = readInventory();

    KeepADBUpgradeTestSupport(Application application) {
        this.application = application;
        shadowOf(application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS,
                android.Manifest.permission.WRITE_SECURE_SETTINGS);
        Settings.Global.putInt(application.getContentResolver(), Settings.Global.BOOT_COUNT, clock.boot);
        // As in the published app; the debug build keeps a journal file instead of the events.
        KeepADBBuildFlags.setOverrideForTesting(false);
        KeepADBResetKey.setStoreForTesting(new KeepADBResetKey.Store() {
            @Override
            public String fingerprint() {
                return "00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF";
            }

            @Override
            public void delete() {
                throw new AssertionError("an update must not delete the kept key");
            }
        });
    }

    void close() {
        for (String store : stores()) prefs(store).edit().clear().commit();
        resetProcessState();
        KeepADBRegisterClient.resetForTesting();
        KeepADB.resetForTesting();
        KeepADBTimer.resetForTesting();
        KeepADBForceMode.resetForTesting();
        KeepADBRestart.setClockForTesting(null);
        KeepADBSelfPairCleanup.setDeferrerForTesting(null);
        KeepADBResetKey.setStoreForTesting(null);
        KeepADBBuildFlags.setOverrideForTesting(null);
    }

    // ---- Stored data ------------------------------------------------------------------------------

    List<Row> inventory() {
        return inventory;
    }

    /** The stored files of {@code snapshot} replace everything; {@code wifiAdbOn} is the system's. */
    void install(String snapshot, boolean wifiAdbOn) {
        for (String store : stores()) {
            byte[] file = read(snapshot + "/" + store + ".xml");
            replaceFile(store, file);
        }
        gateway = new KeepADBFakeSettingsGateway(wifiAdbOn);
        resetProcessState();
        application.getSystemService(NotificationManager.class).cancelAll();
        while (shadowOf(application).getNextStartedService() != null) { /* drain */ }
    }

    SharedPreferences prefs() {
        return prefs(PREFS);
    }

    private SharedPreferences prefs(String store) {
        return application.getSharedPreferences(store, Context.MODE_PRIVATE);
    }

    /** Every stored value of every file as {@code file/key}. */
    Map<String, Object> stored() {
        Map<String, Object> all = new TreeMap<>();
        for (String store : stores()) {
            for (Map.Entry<String, ?> entry : prefs(store).getAll().entrySet()) {
                all.put(store + "/" + entry.getKey(), entry.getValue());
            }
        }
        return all;
    }

    Map<String, Object> stored(String kind) {
        Map<String, Object> all = stored();
        all.keySet().removeIf(path -> inventory.stream()
                .noneMatch(row -> row.kind.equals(kind) && row.matches(path)));
        return all;
    }

    /** Key by key; the diagnostics grow with every start, so for them only a loss counts. */
    static Set<String> changes(Map<String, Object> before, Map<String, Object> after) {
        Set<String> changes = new TreeSet<>();
        Set<String> paths = new TreeSet<>(before.keySet());
        paths.addAll(after.keySet());
        for (String path : paths) {
            Object old = before.get(path);
            Object now = after.get(path);
            if (EVENTS.equals(path)) {
                if (old != null && (now == null || !((String) now).startsWith((String) old))) {
                    changes.add("lost " + path);
                }
            } else if (now == null) {
                changes.add("lost " + path);
            } else if (old == null) {
                changes.add("added " + path + "=" + now);
            } else if (!old.equals(now)) {
                changes.add("changed " + path + "=" + now);
            }
        }
        return changes;
    }

    // ---- Process ------------------------------------------------------------------------------------

    /** The complete first start of this version, see {@link #startAfterUpdate(int)}. */
    int startAfterUpdate() {
        return startAfterUpdate(NEVER);
    }

    /**
     * A new process reads the files from disk, runs the application's start and gets the broadcast
     * of the update. It dies in place of its write number {@code writesBeforeDeath} (from 0).
     *
     * @return how many writes it did
     */
    int startAfterUpdate(int writesBeforeDeath) {
        for (String store : stores()) {
            // Waits for the writes the last process still had under way.
            prefs(store).edit().commit();
            replaceFile(store, fileOf(store));
        }
        resetProcessState();
        UpdatedApplication process = new UpdatedApplication(application, writesBeforeDeath);
        try {
            process.onCreate();
            new BootReceiver().onReceive(process, new Intent(Intent.ACTION_MY_PACKAGE_REPLACED));
        } catch (ProcessDeath expected) {
            // The next start finds what was stored up to here.
        }
        joinResetKeyThread();
        process.ended = true;
        return process.writes;
    }

    /** Which services the starts asked for since the last {@link #install}. */
    List<String> requestedServices() {
        List<String> names = new ArrayList<>();
        for (Intent next; (next = shadowOf(application).getNextStartedService()) != null; ) {
            names.add(next.getComponent().getClassName());
        }
        return names;
    }

    private void resetProcessState() {
        KeepADBTimer.resetForTesting();
        KeepADBForceMode.resetForTesting();
        KeepADBEndpointCoordinator.resetForTesting();
        KeepADBEndpoint.resetForTesting();
        KeepADBRegisterClient.resetForTesting();
        KeepADBRegisterClient.setHttpTransport(network);
        KeepADBNetwork.resetForTesting();
        KeepADBNetworkTrustPrompt.resetForTesting();
        KeepADBService.resetStartPendingForTests();
        KeepADB.resetForTesting();
        KeepADB.setGatewayForTesting(gateway);
        KeepADBTimer.setClockForTesting(clock);
        KeepADBForceMode.setClockForTesting(clock);
        KeepADBRestart.setClockForTesting(clock);
        // Also forgets which run the last process looked after.
        KeepADBSelfPairCleanup.setDeferrerForTesting(new KeepADBSelfPairCleanup.Deferrer() {
            @Override
            public void run(Runnable task) {
                task.run();
            }

            @Override
            public void later(long delayMs, Runnable task) {}
        });
    }

    private static void joinResetKeyThread() {
        for (Thread thread : Thread.getAllStackTraces().keySet()) {
            if (!"keepadb-reset-key".equals(thread.getName())) continue;
            try {
                thread.join(10_000L);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    /** The real application object, whose preference writes can be the last thing it does. */
    private static final class UpdatedApplication extends KeepADBApplication {
        private final Thread main = Thread.currentThread();
        private final int writesBeforeDeath;
        private int writes;
        private boolean dead;
        private volatile boolean ended;

        UpdatedApplication(Context base, int writesBeforeDeath) {
            this.writesBeforeDeath = writesBeforeDeath;
            attachBaseContext(base);
        }

        @Override
        public Context getApplicationContext() {
            return this;
        }

        @Override
        public SharedPreferences getSharedPreferences(String name, int mode) {
            SharedPreferences real = super.getSharedPreferences(name, mode);
            // Losing a log line is no interesting death.
            if (name.equals("keepadb_diagnostics")) return real;
            return proxy(SharedPreferences.class, real, method -> true);
        }

        private <T> T proxy(Class<T> type, T real, Predicate<String> mayRun) {
            return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type},
                    (self, method, args) -> {
                        if (!mayRun.test(method.getName())) {
                            return method.getReturnType() == boolean.class ? false : null;
                        }
                        Object result;
                        try {
                            result = method.invoke(real, args);
                        } catch (InvocationTargetException e) {
                            throw e.getCause();
                        }
                        if (result == real) return self;
                        return result instanceof SharedPreferences.Editor
                                ? proxy(SharedPreferences.Editor.class,
                                        (SharedPreferences.Editor) result, this::mayWrite)
                                : result;
                    }));
        }

        private boolean mayWrite(String method) {
            if (!method.equals("commit") && !method.equals("apply")) return true;
            // What a dead process left in a queue or on another thread writes nothing any more.
            if (Thread.currentThread() != main || ended) return !dead;
            if (writes == writesBeforeDeath) dead = true;
            if (dead) throw new ProcessDeath();
            writes++;
            return true;
        }
    }

    // ---- Files --------------------------------------------------------------------------------------

    private Set<String> stores() {
        Set<String> stores = new LinkedHashSet<>();
        for (Row row : inventory) stores.add(row.store);
        return stores;
    }

    private File path(String store) {
        return new File(application.getDataDir(), "shared_prefs/" + store + ".xml");
    }

    private byte[] fileOf(String store) {
        try {
            File file = path(store);
            return file.exists() ? Files.readAllBytes(file.toPath()) : null;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Also drops Android's copy in memory, so the next read parses the file. */
    private void replaceFile(String store, byte[] content) {
        prefs(store).edit().commit();
        application.deleteSharedPreferences(store);
        if (content == null) return;
        try {
            Files.write(path(store).toPath(), content);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static byte[] read(String resource) {
        try (InputStream in = KeepADBUpgradeTestSupport.class.getResourceAsStream("/upgrade/" + resource)) {
            return in == null ? null : in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<Row> readInventory() {
        List<Row> rows = new ArrayList<>();
        for (String line : new String(read("v1.18.0/inventory.tsv"), StandardCharsets.UTF_8).split("\n")) {
            if (!line.isEmpty() && !line.startsWith("#")) rows.add(new Row(line.split("\t", -1)));
        }
        return rows;
    }
}
