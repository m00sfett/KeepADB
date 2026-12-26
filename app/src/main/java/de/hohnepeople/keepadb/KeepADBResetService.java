package de.hohnepeople.keepadb;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.nsd.NsdManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import de.hohnepeople.keepadb.KeepADBSelfPairService.Phase;
import de.hohnepeople.keepadb.selfpair.RevokeItem;
import de.hohnepeople.keepadb.selfpair.SelfPairSession;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * #1268: "Reset App" with taking back what survives clearing the app's data. An app cannot give up
 * {@code WRITE_SECURE_SETTINGS} on its own, so this goes over the phone's own Wifi-ADB: with the
 * pairing key the user kept, or after one new pairing whose code comes in through a notification
 * reply, as in {@link KeepADBSelfPairService}.
 *
 * <p>The order is what makes it safe: first the commands, then a look at Android's real state, and
 * only when everything the user ticked is really gone the app's data. After a failure or a cancel
 * nothing was deleted, and the dialog offers how to go on.
 *
 * <p>A run is known by its id: a cancel takes effect at once in this process, not when Android
 * delivers it, and an action of an earlier run's notification does nothing. All fields are
 * confined to the main thread; the worker gets what it needs handed in.
 */
public final class KeepADBResetService extends Service {
    /** A snapshot for the dialog; in memory only. */
    static final class Status {
        /** {@code FAILED} with {@link #pairing}: still waiting for another code. */
        final Phase phase;
        final boolean pairing;
        final SelfPairSession.Failure failure;
        /** After a failure: what is still active. Empty: only the app's data is still there. */
        final Set<RevokeItem> left;
        /** At work: closing the fixed port. After a failure: that did not work (#1293). */
        final boolean port;

        Status(Phase phase, boolean pairing, SelfPairSession.Failure failure,
                Set<RevokeItem> left) {
            this(phase, pairing, failure, left, false);
        }

        Status(Phase phase, boolean pairing, SelfPairSession.Failure failure,
                Set<RevokeItem> left, boolean port) {
            this.port = port;
            this.phase = phase;
            this.pairing = pairing;
            this.failure = failure;
            this.left = Collections.unmodifiableSet(left);
        }

        /** A run is at work or waits for the user. */
        boolean isActive() {
            return phase != Phase.IDLE && (pairing || phase != Phase.FAILED);
        }
    }

    /** The part of {@link SelfPairSession} the service uses; a seam for tests. */
    interface Runner {
        void start();

        /** Cancels a running attempt and stops looking. */
        void stop();

        /** {@code code} is {@code null} for the kept key. */
        SelfPairSession.Result revoke(String code, Set<RevokeItem> items, BooleanSupplier maySwitchOff)
                throws InterruptedException;
    }

    interface RunnerFactory {
        Runner create(Context context, SelfPairSession.Listener onDialogChanged);
    }

    private static final String TAG = "KeepADBReset";
    private static final String ACTION_START = "de.hohnepeople.keepadb.reset.START";
    private static final String ACTION_CODE = "de.hohnepeople.keepadb.reset.CODE";
    private static final String ACTION_CANCEL = "de.hohnepeople.keepadb.reset.CANCEL";
    private static final String EXTRA_CODE = "code";
    static final int NOTIFICATION_ID = 1268;
    /** Nobody leaves a pairing dialog open this long; do not hold a foreground service for it. */
    private static final long IDLE_TIMEOUT_MS = 10 * 60 * 1000;
    /** Android shows a change a moment after the command; and adbd may drop before it reports. */
    private static final long VERIFY_MS = 5_000;
    /** After a cancel, which may have come a moment after a command was sent. */
    private static final long VERIFY_CANCELLED_MS = 2_000;
    private static final long VERIFY_STEP_MS = 250;
    /** How often a start looks whether a cancelled attempt of another pairing flow has ended. */
    private static final long BUSY_STEP_MS = 250;

    private static final Status IDLE =
            new Status(Phase.IDLE, false, null, EnumSet.noneOf(RevokeItem.class));
    private static final RunnerFactory REAL_RUNNERS = (context, onDialogChanged) -> {
        SelfPairSession session = new SelfPairSession(context.getSystemService(NsdManager.class),
                context.getPackageName(), KeepADB.userId(), onDialogChanged);
        return new Runner() {
            @Override
            public void start() {
                session.start();
            }

            @Override
            public void stop() {
                session.cancel();
                session.stop();
            }

            @Override
            public SelfPairSession.Result revoke(String code, Set<RevokeItem> items, BooleanSupplier maySwitchOff)
                    throws InterruptedException {
                return code == null ? session.revokeWithKeptKey(items, maySwitchOff)
                        : session.revokeAfterPairing(code, items, maySwitchOff);
            }
        };
    };

    private static volatile Status status = IDLE;
    private static final CopyOnWriteArraySet<Runnable> OBSERVERS = new CopyOnWriteArraySet<>();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static RunnerFactory runnerFactory = REAL_RUNNERS;
    /** One for the process, so a cancelled attempt has tidied up before the next one starts. */
    private static ExecutorService worker = Executors.newSingleThreadExecutor();

    /** One tap on "Reset"; from there to its end nothing else can start. */
    private static final class Run {
        final String id = UUID.randomUUID().toString();
        final Set<RevokeItem> items;
        /** Selected items plus any temporary activation that must end before data deletion. */
        final Set<RevokeItem> required;
        final boolean pairing;
        boolean cleanupOnly;
        /** A failed claim can still own the run. Only a successful start allows deletion. */
        volatile boolean accepted;
        volatile long epoch = KeepADBSelfPairCleanup.decisionEpoch();
        /** Read by the worker too: nothing is changed, let alone deleted, from here on. */
        volatile boolean cancelled;
        /** The user's decisions about Wifi-ADB up to their last tap here; a newer one wins. */
        volatile long generation = KeepADB.explicitIntentGeneration();
        /** Set by the worker: the fixed port could not be closed (#1293). */
        volatile boolean portLeft;
        boolean working;
        Runner runner;
        KeepADBResetService service;

        Run(Set<RevokeItem> items, boolean pairing) {
            this.items = items;
            this.required = EnumSet.copyOf(items);
            this.pairing = pairing;
        }
    }

    private static final Runnable IDLE_TIMEOUT = KeepADBResetService::cancel;
    private static Run current;
    /** What waits for the end of a cancelled run, see {@link #cancelThen}. */
    private static Runnable afterwards;

    static Status status() {
        return status;
    }

    /** {@code observer} runs on the main thread after every change. */
    static void observe(Runnable observer) {
        OBSERVERS.add(observer);
    }

    static void stopObserving(Runnable observer) {
        OBSERVERS.remove(observer);
    }

    /**
     * Takes {@code items} back and then resets the app: with the kept key or, if no ADB is needed,
     * without one at once, or with {@code pairing} after the user entered a code. A fixed port that
     * may be open is closed before the deletion; without {@code items} that is all there is to do.
     */
    static void start(Context context, Set<RevokeItem> items, boolean pairing) {
        start(context, items, pairing, false);
    }

    static void start(Context context, Set<RevokeItem> items, boolean pairing, boolean cleanupOnly) {
        if (current != null) return;
        // Only one of the pairing flows can use Android's pairing window.
        KeepADBSelfPairService.cancel(context);
        KeepADBFixedPortPairService.cancel(context);
        Run run = new Run(EnumSet.copyOf(items), pairing);
        run.cleanupOnly = cleanupOnly;
        context.startForegroundService(new Intent(context, KeepADBResetService.class)
                .setAction(ACTION_START).setIdentifier(run.id));
        current = run;
        publish(new Status(pairing ? Phase.WAITING : Phase.WORKING, pairing, null,
                EnumSet.noneOf(RevokeItem.class), items.isEmpty()));
    }

    /**
     * Ends a run without deleting anything, and forgets the result of an ended one. An attempt
     * under way still puts back what it changed and reports what it took back: then the first
     * cancel returns {@code true} and the run stays active until that is done.
     */
    static boolean cancel() {
        Run run = current;
        if (run == null) {
            publish(IDLE);
            return false;
        }
        boolean first = !run.cancelled;
        run.cancelled = true;
        if (!run.working) {
            end(run, IDLE);
            return false;
        }
        run.runner.stop();
        return first;
    }

    /** For the other pairing flows: {@code next} starts once a reset has put everything back. */
    static void cancelThen(Runnable next) {
        cancel();
        if (current == null) {
            next.run();
        } else {
            afterwards = next;
        }
    }

    /** Switching Wifi-ADB off is the one thing the app can do itself, while it may. */
    static boolean needsAdb(Context context, Set<RevokeItem> items) {
        return !items.isEmpty() && !items.equals(EnumSet.of(RevokeItem.WIFI_ADB_OFF))
                || !KeepADB.hasPermission(context);
    }

    static void publishForTesting(Status next) {
        publish(next);
    }

    /** Tests: fake sessions and a controlled executor; {@code null} restores the real ones. */
    static void setSeamsForTesting(RunnerFactory runners, ExecutorService executor) {
        runnerFactory = runners == null ? REAL_RUNNERS : runners;
        worker = executor == null ? Executors.newSingleThreadExecutor() : executor;
        status = IDLE;
        current = null;
        afterwards = null;
        MAIN.removeCallbacks(IDLE_TIMEOUT);
    }

    private static void publish(Status next) {
        status = next;
        for (Runnable observer : OBSERVERS) MAIN.post(observer);
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        Run run = current != null && intent != null && current.id.equals(intent.getIdentifier())
                ? current : null;
        if (ACTION_START.equals(action)) {
            begin(run);
        } else if (run != null && ACTION_CODE.equals(action)) {
            Bundle reply = RemoteInput.getResultsFromIntent(intent);
            CharSequence code = reply == null ? null : reply.getCharSequence(EXTRA_CODE);
            onCode(code == null ? "" : code.toString().trim());
        } else if (run != null && ACTION_CANCEL.equals(action)) {
            cancel();
        }
        if (current == null || current.service != this) {
            // A run that is over. A newer start still on its way has a newer id and goes on.
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf(startId);
        }
        return START_NOT_STICKY;
    }

    /** {@code null}: cancelled before it began; Android still wants its notification. */
    private void begin(Run run) {
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(KeepADBSelfPairService.CHANNEL_ID,
                        getString(R.string.selfpair_channel_name),
                        NotificationManager.IMPORTANCE_HIGH));
        KeepADBLockScreen.startForeground(this, NOTIFICATION_ID, notification(status),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
        if (run == null) return;
        run.service = this;
        launch(run);
    }

    /** Waits for the other pairing flows: their grant must not land after the taking back. */
    private void launch(Run run) {
        if (run != current) return;
        if (KeepADBSelfPairService.status().isActive() || KeepADBFixedPortPairService.isRunning()) {
            MAIN.postDelayed(() -> launch(run), BUSY_STEP_MS);
            return;
        }
        run.runner = runnerFactory.create(this,
                visible -> MAIN.post(() -> onDialogChanged(run, visible)));
        run.runner.start();
        if (run.pairing) {
            MAIN.postDelayed(IDLE_TIMEOUT, IDLE_TIMEOUT_MS);
        } else {
            attempt(run, null);
        }
    }

    private static void onDialogChanged(Run run, boolean visible) {
        if (run != current || !run.pairing || run.working) return;
        Phase phase = status.phase;
        if (visible && (phase == Phase.WAITING || phase == Phase.NO_DIALOG)) {
            show(run, Phase.DIALOG_FOUND);
        } else if (!visible && phase == Phase.DIALOG_FOUND) {
            show(run, Phase.WAITING);
        }
    }

    static void onCode(String code) {
        Run run = current;
        if (run == null || !run.pairing || run.working || run.runner == null) return;
        if (!SelfPairSession.isCode(code)) {
            show(run, Phase.WRONG_CODE);
            return;
        }
        // Until here the user may well have switched Wifi-ADB on in KeepADB for the pairing.
        run.generation = KeepADB.explicitIntentGeneration();
        run.epoch = KeepADBSelfPairCleanup.decisionEpoch();
        attempt(run, code);
    }

    private static void attempt(Run run, String code) {
        run.working = true;
        MAIN.removeCallbacks(IDLE_TIMEOUT);
        show(run, Phase.WORKING);
        Runner runner = run.runner;
        Context app = run.service.getApplicationContext();
        worker.execute(() -> {
            run.accepted = run.items.isEmpty(); // A port-only reset has no revocation attempt.
            Set<RevokeItem> before = KeepADBReset.remaining(app, run.items);
            SelfPairSession.Failure failure = run.items.isEmpty()
                    ? null : takeBack(app, run, runner, code);
            if (run.accepted) closePort(app, run);
            MAIN.post(() -> onTakenBack(app, run, before, failure));
        });
    }

    /**
     * On the worker, last: closing the port restarts adbd, which would end a pairing or the
     * connection for the commands. Not while other access is left, as nothing is deleted then.
     */
    private static void closePort(Context app, Run run) {
        run.portLeft = false;
        if (run.cancelled || !KeepADBFixedPort.blocksReset(app)
                || !KeepADBReset.remaining(app, run.required).isEmpty()) return;
        try {
            run.portLeft = !KeepADBFixedPort.closeForReset(app);
        } catch (InterruptedException e) {
            run.portLeft = true;
        }
    }

    /** On the worker. What it changes besides, {@link KeepADBSelfPairCleanup#endReset} puts back. */
    private static SelfPairSession.Failure takeBack(Context app, Run run, Runner runner, String code) {
        boolean needsAdb = needsAdb(app, run.items);
        boolean switchOn = needsAdb && code == null && Boolean.FALSE.equals(
                KeepADB.isEnabledOrNull(app, KeepADB.SOURCE_SELF_PAIRING));
        // #1326: clearing data destroys the cleanup record. Ask adbd to switch off last,
        // even if the user did not ask to turn off an already active connection.
        run.required.clear();
        run.required.addAll(run.items);
        SelfPairSession.Failure failure = SelfPairSession.Failure.GRANT_UNCONFIRMED;
        if (run.cancelled) return failure;
        KeepADBSelfPairCleanup.ResetStart start = KeepADBSelfPairCleanup.beginReset(app, run.id,
                run.generation, switchOn, run.items.contains(RevokeItem.WIFI_ADB_OFF), run.epoch,
                run.cleanupOnly);
        if (start == KeepADBSelfPairCleanup.ResetStart.EXPIRED) {
            run.cancelled = true;
            return SelfPairSession.Failure.CANCELLED;
        }
        if (start == KeepADBSelfPairCleanup.ResetStart.REFUSED) return failure;
        run.accepted = true;
        if (start == KeepADBSelfPairCleanup.ResetStart.SWITCH_OFF) {
            run.required.add(RevokeItem.WIFI_ADB_OFF);
        }
        try {
            if (needsAdb) {
                // Keep the final write under the local toggle lock when permission stays.
                // A network command already in flight cannot be recalled by a newer ON.
                Set<RevokeItem> commands = EnumSet.copyOf(run.required);
                boolean localOff = !commands.contains(RevokeItem.SYSTEM_PERMISSION)
                        && KeepADB.hasPermission(app) && commands.remove(RevokeItem.WIFI_ADB_OFF);
                failure = runner.revoke(code, commands, () -> currentDecision(run)).failure;
                if (localOff && failure == null) {
                    KeepADBSelfPairCleanup.switchOffForReset(app, () -> !currentDecision(run));
                }
            } else {
                KeepADBSelfPairCleanup.switchOffForReset(app, () -> !currentDecision(run));
                failure = null;
            }
        } catch (InterruptedException e) {
            failure = SelfPairSession.Failure.CANCELLED;
        } catch (RuntimeException e) {
            Log.w(TAG, "taking the access back failed unexpectedly", e);
        }
        // The commands may have run although the connection broke, or not have run although it
        // did not: only what Android shows now counts.
        boolean mayHaveRun = failure == null
                || failure == SelfPairSession.Failure.GRANT_UNCONFIRMED;
        long until = SystemClock.elapsedRealtime() + (run.cancelled ? VERIFY_CANCELLED_MS
                : mayHaveRun ? VERIFY_MS : 0);
        while (SystemClock.elapsedRealtime() < until
                && !KeepADBReset.remaining(app, run.required).isEmpty()) {
            SystemClock.sleep(VERIFY_STEP_MS);
        }
        return failure;
    }

    private static boolean currentDecision(Run run) {
        return !run.cancelled && KeepADB.explicitIntentGeneration() == run.generation
                && (run.items.isEmpty() || KeepADBSelfPairCleanup.ownsReset(run.id));
    }

    /**
     * The only place a run deletes the data. On the main thread, like every cancel, so none can
     * come in between, and with what Android shows right now, not what the worker saw.
     */
    private static boolean clear(Context app, Run run) {
        return run.accepted && currentDecision(run)
                && KeepADBReset.remaining(app, run.required).isEmpty()
                && !KeepADBFixedPort.blocksReset(app)
                && KeepADBReset.clearAppData(app);
    }

    private static void onTakenBack(Context app, Run run, Set<RevokeItem> before,
            SelfPairSession.Failure failure) {
        if (clear(app, run)) return; // Android ends the process.
        worker.execute(() -> {
            boolean putBack = KeepADBSelfPairCleanup.endReset(app, run.id);
            MAIN.post(() -> onSettled(app, run, before, failure, putBack));
        });
    }

    private static void onSettled(Context app, Run run, Set<RevokeItem> before,
            SelfPairSession.Failure failure, boolean putBack) {
        if (run != current || clear(app, run)) return;
        run.working = false;
        Set<RevokeItem> left = KeepADBReset.remaining(app, run.items);
        boolean onlyPort = run.items.isEmpty() && !run.portLeft; // nothing to report
        if (onlyPort || run.cancelled && putBack && left.containsAll(before)) {
            end(run, IDLE);
            return;
        }
        // On only because of this reset, and out of the app's reach now.
        if (!putBack) left.add(RevokeItem.WIFI_ADB_OFF);
        boolean again = run.pairing && !run.cancelled && !left.isEmpty();
        Status failed = new Status(again ? phaseOf(failure) : Phase.FAILED, again, failure, left,
                run.portLeft && left.isEmpty());
        if (again) {
            // The pairing window can be opened again; the next code starts another attempt.
            publish(failed);
            run.service.post(failed);
            MAIN.postDelayed(IDLE_TIMEOUT, IDLE_TIMEOUT_MS);
        } else {
            end(run, failed);
        }
    }

    private static Phase phaseOf(SelfPairSession.Failure failure) {
        if (failure == SelfPairSession.Failure.WRONG_CODE) return Phase.WRONG_CODE;
        if (failure == SelfPairSession.Failure.NO_PAIRING_DIALOG) return Phase.NO_DIALOG;
        return Phase.FAILED;
    }

    /** What the dialog and the notification say about {@code status}. */
    static int text(Status status) {
        if (status.phase == Phase.WORKING) {
            return status.port ? R.string.reset_status_closing_port : R.string.reset_status_working;
        }
        if (status.phase != Phase.FAILED) return KeepADBSelfPairService.text(status.phase);
        if (status.failure == SelfPairSession.Failure.KEY_REFUSED && !status.pairing) {
            return R.string.reset_failed_key;
        }
        return status.failure == SelfPairSession.Failure.PAIRING_FAILED
                ? R.string.fixed_port_pair_failed : R.string.reset_failed_connection;
    }

    private static void show(Run run, Phase phase) {
        Status next = new Status(phase, run.pairing, null, EnumSet.noneOf(RevokeItem.class),
                run.items.isEmpty());
        publish(next);
        run.service.post(next);
    }

    private void post(Status shown) {
        KeepADBLockScreen.post(this, getSystemService(NotificationManager.class), NOTIFICATION_ID,
                notification(shown));
    }

    private Notification notification(Status shown) {
        PendingIntent open = PendingIntent.getActivity(this, NOTIFICATION_ID,
                new Intent(this, SettingsActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        .putExtra(SettingsActivity.EXTRA_SHOW_RESET, true),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        String text = getString(text(shown));
        Notification.Builder builder = new Notification.Builder(this,
                KeepADBSelfPairService.CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_keepadb)
                .setContentTitle(getString(R.string.settings_reset_app))
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                // Its own group, like the self-pairing: grouped, the reply ends up two taps deep.
                .setGroup(KeepADBSelfPairService.CHANNEL_ID + "_reset")
                .setContentIntent(open);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }
        if (shown.pairing && shown.phase != Phase.WORKING) {
            int flags = PendingIntent.FLAG_UPDATE_CURRENT
                    | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                            ? PendingIntent.FLAG_MUTABLE : 0);
            builder.addAction(new Notification.Action.Builder(null,
                    getString(R.string.selfpair_enter_code), PendingIntent.getService(this, 1,
                            action(ACTION_CODE), flags))
                    .addRemoteInput(new RemoteInput.Builder(EXTRA_CODE)
                            .setLabel(getString(R.string.selfpair_code_label)).build())
                    .build());
        }
        builder.addAction(new Notification.Action.Builder(null,
                getString(android.R.string.cancel), PendingIntent.getService(this, 2,
                        action(ACTION_CANCEL),
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE))
                .build());
        return builder.build();
    }

    /** The id makes it another action than that of an earlier run, not an update of it. */
    private Intent action(String name) {
        return new Intent(this, KeepADBResetService.class).setAction(name)
                .setIdentifier(current == null ? null : current.id);
    }

    private static void end(Run run, Status last) {
        MAIN.removeCallbacks(IDLE_TIMEOUT);
        if (run.runner != null) run.runner.stop();
        current = null;
        publish(last);
        if (run.service != null) {
            run.service.stopForeground(STOP_FOREGROUND_REMOVE);
            run.service.stopSelf();
        }
        Runnable next = afterwards;
        afterwards = null;
        if (next == null) return;
        try {
            next.run();
        } catch (IllegalStateException e) {
            // The app went to the background meanwhile; the user can start it again there.
            Log.w(TAG, "cannot start the pairing that waited for the reset", e);
        }
    }

    @Override
    public void onDestroy() {
        if (current != null && current.service == this) cancel();
        super.onDestroy();
    }
}
