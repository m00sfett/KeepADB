package de.hohnepeople.keepadb;

import static de.hohnepeople.keepadb.KeepADBForceTestSupport.connectTo;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Application;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.regex.Pattern;

import org.json.JSONException;
import org.json.JSONObject;
import org.robolectric.Robolectric;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowNetworkCapabilities;
import org.robolectric.shadows.ShadowNotificationManager;
import org.robolectric.shadows.ShadowSystemClock;

import de.hohnepeople.keepadb.selfpair.FixedPortResult;

/**
 * #1453: one device that updates an installed KeepADB. It takes the stored files of an older version
 * from {@code src/test/resources/upgrade}, starts this version's process on them as Android does after
 * an update, and can kill that process before any of its writes.
 *
 * <p>This runs in one JVM on synthetic data. It is no in-place update: nothing here shows that the
 * signature, the permissions, the Keystore, alarms or placed widgets survive one.
 *
 * <p>A death is placed between two preference writes, and every write before it counts as completed:
 * an {@code apply()} is stored like a {@code commit()}. A real kill can also lose an {@code apply()}
 * that has not reached the disk yet. No test here says anything about that case.
 */
final class KeepADBUpgradeTestSupport {
    static final String FILLED = "v1.18.0/filled";
    static final String FRESH = "v1.18.0/fresh";
    static final String PENDING = "v1.18.0/pending";
    /** Closing the fixed port and deleting its key both failed, in the boot of {@link #clock}. */
    static final String FIXED_PORT_OPEN = "v1.18.0/fixed-port-open";
    /** "Restart Wifi-ADB" 10 seconds ago in the same boot: the off is done, the on is owed. */
    static final String RESTART_OWED = "v1.18.0/restart-owed";
    /** Paired 30 seconds ago in the same boot: the off that ends the setup is owed. */
    static final String SELF_PAIR_OWED = "v1.18.0/selfpair-owed";
    static final String OLDER = "before-1.18.0";

    static final String PREFS = "keepadb_prefs";
    static final String EVENTS = "keepadb_diagnostics/events";
    /** As 1.18.0 makes them, 32 bytes in Base64; these say "synthetic-token-not-a-secret-118". */
    static final String TOKEN = "c3ludGhldGljLXRva2VuLW5vdC1hLXNlY3JldC0xMTg";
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
    /** Every call to the fixed port's engine, which would talk to adbd; none of them succeeds. */
    final List<String> fixedPortCalls = new ArrayList<>();
    private final Application application;
    private final List<Row> inventory = readInventory();

    KeepADBUpgradeTestSupport(Application application) {
        this.application = application;
        shadowOf(application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS,
                android.Manifest.permission.WRITE_SECURE_SETTINGS);
        // Android's clock too has run since the boot; near 0 every first switch would be debounced.
        ShadowSystemClock.advanceBy(Duration.ofMillis(clock.elapsed - SystemClock.elapsedRealtime()));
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
        KeepADBFixedPort.setForTesting(null, null);
        KeepADBTimer.resetForTesting();
        KeepADBForceMode.resetForTesting();
        KeepADBRestart.setClockForTesting(null);
        KeepADBSelfPairCleanup.setDeferrerForTesting(null);
        KeepADBResetKey.setStoreForTesting(null);
        KeepADBBuildFlags.setOverrideForTesting(null);
        deliveredNotices();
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
        requestedServices();
        deliveredNotices();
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

    /** The warnings the user hid, or empty; the rest of that value changes with every look at it. */
    String mutedWarnings() {
        try {
            return new JSONObject(prefs().getString(KeepADBWarningState.KEY, "{}")).optString("muted");
        } catch (JSONException e) {
            throw new AssertionError(e);
        }
    }

    /** The device is in this Wi-Fi. */
    void joinWifi(String ssid, String bssid, int securityType) {
        connectTo(application, ssid, bssid);
        WifiInfo info = application.getSystemService(WifiManager.class).getConnectionInfo();
        try {
            WifiInfo.class.getMethod("setCurrentSecurityType", int.class).invoke(info, securityType);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
        NetworkCapabilities wifi = ShadowNetworkCapabilities.newInstance();
        shadowOf(wifi).addTransportType(NetworkCapabilities.TRANSPORT_WIFI);
        ConnectivityManager manager = application.getSystemService(ConnectivityManager.class);
        shadowOf(manager).setNetworkCapabilities(manager.getActiveNetwork(), wifi);
    }

    // ---- Process ------------------------------------------------------------------------------------

    /** The complete first start of this version, see {@link #startAfterUpdate(int)}. */
    int startAfterUpdate() {
        return startAfterUpdate(NEVER);
    }

    /**
     * A new process gets the broadcast of the update. It dies in place of its write number
     * {@code writesBeforeDeath} (from 0).
     *
     * @return how many writes it did
     */
    int startAfterUpdate(int writesBeforeDeath) {
        return start(writesBeforeDeath, process ->
                new BootReceiver().onReceive(process, new Intent(Intent.ACTION_MY_PACKAGE_REPLACED)));
    }

    /**
     * A new process because the user opens the app. Android sends the broadcast of the update once,
     * so after a death this start has to do without it. Where the setup assistant was never closed,
     * it comes first and the user leaves it with Back.
     */
    void openHome() {
        start(NEVER, process -> {
            boolean assistantFirst = KeepADBOnboarding.shouldAutoStart(application);
            Activity shown = show(MainActivity.class, new Intent());
            if (assistantFirst) {
                if (!shown.isFinishing()) throw new AssertionError("no assistant");
                show(OnboardingActivity.class, OnboardingActivity.autoStartIntent(application));
                shown = show(MainActivity.class, new Intent());
            }
            if (shown.isFinishing()) throw new AssertionError("Home did not open");
        });
    }

    /** The user sees {@code screen}, then goes away from it; the assistant they close with Back. */
    private static Activity show(Class<? extends Activity> screen, Intent intent) {
        ActivityController<? extends Activity> controller = Robolectric.buildActivity(screen, intent).setup();
        settle();
        if (screen == OnboardingActivity.class) controller.get().onBackPressed();
        settle();
        controller.pause().stop().destroy();
        return controller.get();
    }

    /** Reads the files from disk, runs the application's start, {@code entry} and what they posted. */
    private int start(int writesBeforeDeath, Consumer<Context> entry) {
        for (String store : stores()) {
            // Waits for the writes the last process still had under way.
            prefs(store).edit().commit();
            replaceFile(store, fileOf(store));
        }
        // What the last process had posted died with it.
        shadowOf(Looper.getMainLooper().getQueue()).reset();
        resetProcessState();
        UpdatedApplication process = new UpdatedApplication(application, writesBeforeDeath);
        try {
            process.onCreate();
            entry.accept(process);
            settle();
        } catch (ProcessDeath expected) {
            // The next start finds what was stored up to here.
        }
        if (process.dead != (writesBeforeDeath != NEVER)) {
            throw new AssertionError("no death before write " + writesBeforeDeath);
        }
        joinResetKeyThread();
        process.ended = true;
        return process.writes;
    }

    static void settle() {
        ShadowLooper.idleMainLooper(5L, TimeUnit.SECONDS);
    }

    /** Records every delivery; the shadow itself keeps one notification for each id. */
    @Implements(NotificationManager.class)
    public static class CountingNotificationManager extends ShadowNotificationManager {
        /** Static: every screen has a manager of its own. */
        private static final List<Integer> DELIVERED = new ArrayList<>();

        @Implementation
        @Override
        protected void notify(String tag, int id, Notification notification) {
            DELIVERED.add(id);
            super.notify(tag, id, notification);
        }
    }

    /** The ids of the notifications delivered since the last call or {@link #install}, in order. */
    List<Integer> deliveredNotices() {
        List<Integer> ids = new ArrayList<>(CountingNotificationManager.DELIVERED);
        CountingNotificationManager.DELIVERED.clear();
        return ids;
    }

    /** Which services the starts asked for since the last call or {@link #install}. */
    List<String> requestedServices() {
        List<String> names = new ArrayList<>();
        for (Intent next; (next = shadowOf(application).getNextStartedService()) != null; ) {
            names.add(next.getComponent().getClassName());
        }
        return names;
    }

    private void resetProcessState() {
        Settings.Global.putInt(application.getContentResolver(), Settings.Global.BOOT_COUNT, clock.boot);
        KeepADBOnboarding.setAutoStartEnabledForTesting(true); // the suite's rule switches it off
        KeepADBAutomation.resetFloodStateForTesting();
        KeepADBFixedPort.setForTesting(fixedPortEngine, Runnable::run);
        KeepADBTimer.resetForTesting();
        KeepADBForceMode.resetForTesting();
        KeepADBEndpointCoordinator.resetForTesting();
        KeepADBEndpoint.resetForTesting();
        KeepADBRegisterClient.resetForTesting();
        KeepADBRegisterClient.setHttpTransport(network);
        // Its own clock, after the reset of the client, which also resets the alert.
        KeepADBWebhookAlert.setNowForTesting(clock.wall);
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

    private final KeepADBFixedPort.Engine fixedPortEngine = new KeepADBFixedPort.Engine() {
        @Override
        public FixedPortResult activate(Context app, int port, BooleanSupplier allowed) {
            fixedPortCalls.add("activate " + port);
            return FixedPortResult.activationFailed(port, FixedPortResult.Reason.NOT_ALLOWED);
        }

        @Override
        public FixedPortResult teardown(Context app, int port) {
            fixedPortCalls.add("teardown " + port);
            return FixedPortResult.teardownFailed(port, FixedPortResult.Reason.STILL_OPEN);
        }

        /** As with a key, which is still there after a failed deletion: no traffic, no answer. */
        @Override
        public FixedPortResult recheckWithoutKey(Context app, int port) {
            return null;
        }

        @Override
        public void deleteKey() {
            fixedPortCalls.add("deleteKey");
        }
    };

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
