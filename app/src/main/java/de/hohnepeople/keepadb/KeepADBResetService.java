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
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;

import de.hohnepeople.keepadb.KeepADBSelfPairService.Phase;
import de.hohnepeople.keepadb.selfpair.RevokeItem;
import de.hohnepeople.keepadb.selfpair.SelfPairSession;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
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
 * <p>All fields are confined to the main thread; the worker gets what it needs handed in.
 */
public final class KeepADBResetService extends Service {
    /** A snapshot for the dialog; in memory only. */
    static final class Status {
        /** {@code FAILED} with {@link #pairing}: still waiting for another code. */
        final Phase phase;
        final boolean pairing;
        final SelfPairSession.Failure failure;
        /** After a failure: what was to be taken back and is still active. */
        final Set<RevokeItem> left;

        Status(Phase phase, boolean pairing, SelfPairSession.Failure failure,
                Set<RevokeItem> left) {
            this.phase = phase;
            this.pairing = pairing;
            this.failure = failure;
            this.left = Collections.unmodifiableSet(left);
        }

        /** The service is at work or waits for the user. */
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
        SelfPairSession.Result revoke(String code, Set<RevokeItem> items)
                throws InterruptedException;
    }

    interface RunnerFactory {
        Runner create(Context context, SelfPairSession.Listener onDialogChanged);
    }

    private static final String TAG = "KeepADBReset";
    private static final String ACTION_START = "de.hohnepeople.keepadb.reset.START";
    private static final String ACTION_CODE = "de.hohnepeople.keepadb.reset.CODE";
    private static final String ACTION_CANCEL = "de.hohnepeople.keepadb.reset.CANCEL";
    private static final String EXTRA_ITEMS = "items";
    private static final String EXTRA_PAIRING = "pairing";
    private static final String EXTRA_CODE = "code";
    static final int NOTIFICATION_ID = 1268;
    /** Nobody leaves a pairing dialog open this long; do not hold a foreground service for it. */
    private static final long IDLE_TIMEOUT_MS = 10 * 60 * 1000;
    /** Android shows a change a moment after the command; and adbd may drop before it reports. */
    private static final long VERIFY_MS = 5_000;
    private static final long VERIFY_STEP_MS = 250;
    /** Android's uid layout: the user id is the uid without its last five digits. */
    private static final int UIDS_PER_USER = 100_000;

    private static final Status IDLE =
            new Status(Phase.IDLE, false, null, EnumSet.noneOf(RevokeItem.class));
    private static final RunnerFactory REAL_RUNNERS = (context, onDialogChanged) -> {
        SelfPairSession session = new SelfPairSession(context.getSystemService(NsdManager.class),
                context.getPackageName(), onDialogChanged);
        int userId = userId();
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
            public SelfPairSession.Result revoke(String code, Set<RevokeItem> items)
                    throws InterruptedException {
                return code == null ? session.revokeWithKeptKey(userId, items)
                        : session.revokeAfterPairing(code, userId, items);
            }
        };
    };

    private static volatile Status status = IDLE;
    private static final CopyOnWriteArraySet<Runnable> OBSERVERS = new CopyOnWriteArraySet<>();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static RunnerFactory runnerFactory = REAL_RUNNERS;
    /** One for the process, so a cancelled attempt has tidied up before the next one starts. */
    private static ExecutorService worker = Executors.newSingleThreadExecutor();

    private final Runnable idleTimeout = this::cancel;
    private Runner runner;
    private Set<RevokeItem> items = EnumSet.noneOf(RevokeItem.class);
    private boolean pairing;
    private boolean working;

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
     * Takes {@code items} back and then resets the app: with the kept key at once, or with
     * {@code pairing} once the user entered a code.
     */
    static void start(Context context, Set<RevokeItem> items, boolean pairing) {
        ArrayList<String> names = new ArrayList<>();
        for (RevokeItem item : items) names.add(item.name());
        // Only one of the pairing flows can use Android's pairing window.
        KeepADBSelfPairService.cancel(context);
        KeepADBFixedPortPairService.cancel(context);
        context.startForegroundService(new Intent(context, KeepADBResetService.class)
                .setAction(ACTION_START)
                .putStringArrayListExtra(EXTRA_ITEMS, names)
                .putExtra(EXTRA_PAIRING, pairing));
    }

    /** Ends a run without deleting anything, and forgets the result of an ended one. */
    static void cancel(Context context) {
        if (status.isActive()) {
            context.startService(new Intent(context, KeepADBResetService.class)
                    .setAction(ACTION_CANCEL));
        } else {
            publish(IDLE);
        }
    }

    static void publishForTesting(Status next) {
        publish(next);
    }

    /** Tests: fake sessions and a controlled executor; {@code null} restores the real ones. */
    static void setSeamsForTesting(RunnerFactory runners, ExecutorService executor) {
        runnerFactory = runners == null ? REAL_RUNNERS : runners;
        worker = executor == null ? Executors.newSingleThreadExecutor() : executor;
        status = IDLE;
    }

    private static void publish(Status next) {
        status = next;
        for (Runnable observer : OBSERVERS) MAIN.post(observer);
    }

    /** The Android user or work profile this app runs in; each has its own grant. */
    static int userId() {
        return Process.myUid() / UIDS_PER_USER;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_START.equals(action)) {
            begin(parse(intent.getStringArrayListExtra(EXTRA_ITEMS)),
                    intent.getBooleanExtra(EXTRA_PAIRING, false));
        } else if (ACTION_CODE.equals(action) && runner != null && pairing) {
            Bundle reply = RemoteInput.getResultsFromIntent(intent);
            CharSequence code = reply == null ? null : reply.getCharSequence(EXTRA_CODE);
            onCode(code == null ? "" : code.toString().trim());
        } else {
            cancel();
        }
        return START_NOT_STICKY;
    }

    /** Unknown names are dropped: only the enum's fixed items can ever be sent. */
    private static Set<RevokeItem> parse(List<String> names) {
        Set<RevokeItem> parsed = EnumSet.noneOf(RevokeItem.class);
        for (RevokeItem item : RevokeItem.values()) {
            if (names != null && names.contains(item.name())) parsed.add(item);
        }
        return parsed;
    }

    private void begin(Set<RevokeItem> ticked, boolean withPairing) {
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(KeepADBSelfPairService.CHANNEL_ID,
                        getString(R.string.selfpair_channel_name),
                        NotificationManager.IMPORTANCE_HIGH));
        if (runner != null) {
            // Already running: a second start changes nothing.
            KeepADBLockScreen.startForeground(this, NOTIFICATION_ID, notification(status),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
            return;
        }
        items = ticked;
        pairing = withPairing;
        Status first = new Status(withPairing ? Phase.WAITING : Phase.WORKING, withPairing, null,
                EnumSet.noneOf(RevokeItem.class));
        KeepADBLockScreen.startForeground(this, NOTIFICATION_ID, notification(first),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
        publish(first);
        runner = runnerFactory.create(this,
                visible -> MAIN.post(() -> onDialogChanged(visible)));
        runner.start();
        if (withPairing) {
            MAIN.postDelayed(idleTimeout, IDLE_TIMEOUT_MS);
        } else {
            attempt(null);
        }
    }

    private void onDialogChanged(boolean visible) {
        if (runner == null || !pairing || working) return;
        Phase phase = status.phase;
        if (visible && (phase == Phase.WAITING || phase == Phase.NO_DIALOG)) {
            show(Phase.DIALOG_FOUND);
        } else if (!visible && phase == Phase.DIALOG_FOUND) {
            show(Phase.WAITING);
        }
    }

    void onCode(String code) {
        if (working || runner == null) return;
        if (!SelfPairSession.isCode(code)) {
            show(Phase.WRONG_CODE);
            return;
        }
        attempt(code);
    }

    private void attempt(String code) {
        working = true;
        MAIN.removeCallbacks(idleTimeout);
        show(Phase.WORKING);
        Runner running = runner;
        Set<RevokeItem> ticked = items;
        Context app = getApplicationContext();
        worker.execute(() -> {
            Outcome outcome = takeBack(app, running, code, ticked);
            MAIN.post(() -> onFinished(running, outcome));
        });
    }

    private static final class Outcome {
        final SelfPairSession.Failure failure;
        final Set<RevokeItem> left;

        Outcome(SelfPairSession.Failure failure, Set<RevokeItem> left) {
            this.failure = failure;
            this.left = left;
        }
    }

    /** On the worker. Leaves Wifi-ADB and the user's last choice as found unless all worked. */
    private static Outcome takeBack(Context app, Runner running, String code,
            Set<RevokeItem> ticked) {
        boolean intentBefore = KeepADBPreferences.getLastDesiredOn(app);
        boolean switchedOn = false;
        if (code == null && Boolean.FALSE.equals(
                KeepADB.isEnabledOrNull(app, KeepADB.SOURCE_SELF_PAIRING))) {
            switchedOn = KeepADB.setEnabled(app, true, KeepADB.SOURCE_SELF_PAIRING).isSuccess();
        }
        if (ticked.contains(RevokeItem.WIFI_ADB_OFF)) {
            // Keep-Alive must not switch it on again between the command and the reset.
            KeepADB.recordExplicitIntent(app, false);
        }
        SelfPairSession.Failure failure = SelfPairSession.Failure.GRANT_UNCONFIRMED;
        Set<RevokeItem> left = ticked;
        try {
            SelfPairSession.Result result = running.revoke(code, ticked);
            failure = result.failure;
        } catch (InterruptedException e) {
            failure = SelfPairSession.Failure.CANCELLED;
        } catch (RuntimeException e) {
            Log.w(TAG, "taking the access back failed unexpectedly", e);
        }
        // The commands may have run although the connection broke, or not have run although it
        // did not: only what Android shows now counts.
        boolean mayHaveRun = failure == null
                || failure == SelfPairSession.Failure.GRANT_UNCONFIRMED;
        long until = SystemClock.elapsedRealtime() + (mayHaveRun ? VERIFY_MS : 0);
        left = KeepADBReset.remaining(app, ticked);
        while (!left.isEmpty() && SystemClock.elapsedRealtime() < until) {
            SystemClock.sleep(VERIFY_STEP_MS);
            left = KeepADBReset.remaining(app, ticked);
        }
        if (!left.isEmpty()) {
            if (switchedOn && KeepADB.hasPermission(app)) {
                KeepADB.setEnabled(app, false, KeepADB.SOURCE_SELF_PAIRING);
                left = KeepADBReset.remaining(app, ticked);
            }
            KeepADB.recordExplicitIntent(app, intentBefore);
        }
        return new Outcome(failure, left);
    }

    private void onFinished(Runner finished, Outcome outcome) {
        if (runner != finished) {
            // Cancelled or destroyed meanwhile: never delete anything then.
            return;
        }
        working = false;
        if (outcome.left.isEmpty() && KeepADBReset.clearAppData(getApplicationContext())) {
            return; // Android ends the process.
        }
        Status failed = new Status(phaseOf(outcome.failure), pairing, outcome.failure,
                outcome.left);
        if (pairing) {
            // The pairing window can be opened again; the next code starts another attempt.
            publish(failed);
            post(failed);
            MAIN.postDelayed(idleTimeout, IDLE_TIMEOUT_MS);
        } else {
            finish(failed);
        }
    }

    private static Phase phaseOf(SelfPairSession.Failure failure) {
        if (failure == SelfPairSession.Failure.WRONG_CODE) return Phase.WRONG_CODE;
        if (failure == SelfPairSession.Failure.NO_PAIRING_DIALOG) return Phase.NO_DIALOG;
        return Phase.FAILED;
    }

    /** What the dialog and the notification say about {@code status}. */
    static int text(Status status) {
        if (status.phase == Phase.WORKING) return R.string.reset_status_working;
        if (status.phase != Phase.FAILED) return KeepADBSelfPairService.text(status.phase);
        if (status.failure == SelfPairSession.Failure.KEY_REFUSED && !status.pairing) {
            return R.string.reset_failed_key;
        }
        return status.failure == SelfPairSession.Failure.PAIRING_FAILED
                ? R.string.fixed_port_pair_failed : R.string.reset_failed_connection;
    }

    private void show(Phase phase) {
        Status next = new Status(phase, pairing, null, EnumSet.noneOf(RevokeItem.class));
        publish(next);
        post(next);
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
                            new Intent(this, KeepADBResetService.class).setAction(ACTION_CODE),
                            flags))
                    .addRemoteInput(new RemoteInput.Builder(EXTRA_CODE)
                            .setLabel(getString(R.string.selfpair_code_label)).build())
                    .build());
        }
        builder.addAction(new Notification.Action.Builder(null,
                getString(android.R.string.cancel), PendingIntent.getService(this, 2,
                        new Intent(this, KeepADBResetService.class).setAction(ACTION_CANCEL),
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE))
                .build());
        return builder.build();
    }

    private void cancel() {
        finish(IDLE);
    }

    /** Ends the run and the service. A cancelled attempt still puts Wifi-ADB back on the worker. */
    private void finish(Status last) {
        release();
        publish(last);
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    private void release() {
        MAIN.removeCallbacks(idleTimeout);
        if (runner != null) {
            runner.stop();
            runner = null;
        }
        working = false;
    }

    @Override
    public void onDestroy() {
        release();
        if (status.isActive()) publish(IDLE);
        super.onDestroy();
    }
}
