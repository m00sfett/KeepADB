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
import android.util.Log;

import de.hohnepeople.keepadb.selfpair.SelfPairSession;


/**
 * #1069: the guided one-time pairing of the fixed-port key. As in the self-pairing of #962 the
 * user opens Android's "Pair device with pairing code" dialog and types the six digits into a
 * notification reply (the dialog must stay open, so the app cannot be in front). The session pairs
 * the persistent Keystore key instead of an ephemeral one and sends no command; the grant flow of
 * {@link KeepADBSelfPairService} is not involved. A successful pairing requests fixed-port activation.
 *
 * <p>Each run belongs to one pairing generation of {@link KeepADBFixedPort}. "Delete key &amp;
 * disable" or switching the feature off starts a new generation and cancels the run: replies and
 * results of the old one are rejected, and the attempt itself runs on the coordinator's key thread,
 * so it can never overlap the deletion.
 */
public final class KeepADBFixedPortPairService extends Service {
    /** The part of {@link SelfPairSession} this service uses; a seam for tests. */
    interface Pairing {
        void start();

        void stop();

        SelfPairSession.Result pair(String code);
    }

    interface PairingFactory {
        Pairing create(Context context);
    }

    private static final String TAG = "KeepADBFixedPortPair";
    private static final String ACTION_START = "de.hohnepeople.keepadb.fixedport.PAIR";
    private static final String ACTION_CODE = "de.hohnepeople.keepadb.fixedport.CODE";
    private static final String ACTION_CANCEL = "de.hohnepeople.keepadb.fixedport.CANCEL";
    private static final String EXTRA_CODE = "code";
    /** The pairing generation of the user's tap (#1294). */
    private static final String EXTRA_GENERATION = "generation";
    static final int NOTIFICATION_ID = 1069;
    // A successful retry must never dismiss another run's code prompt or key details.
    static final int SKIPPED_ID = 1379;
    /** Nobody leaves a pairing dialog open this long; do not hold a foreground service for it. */
    private static final long IDLE_TIMEOUT_MS = 10 * 60 * 1000;

    private static final PairingFactory REAL_PAIRING = context -> {
        SelfPairSession session = new SelfPairSession(context.getSystemService(NsdManager.class),
                context.getPackageName(), KeepADB.userId(), visible -> { });
        return new Pairing() {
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
            public SelfPairSession.Result pair(String code) {
                return session.pairFixedPortKey(code);
            }
        };
    };

    private static PairingFactory pairingFactory = REAL_PAIRING;
    /** Whether an instance holds a run; main thread only. */
    private static boolean running;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable idleTimeout = this::finish;
    private Pairing pairing;
    private long generation;
    private boolean working;
    /** Ending names it, so a newer start still on its way is not stopped along. */
    private int lastStartId;

    static void start(Context context) {
        Context app = context.getApplicationContext();
        long asked = KeepADBFixedPort.pairingGeneration();
        KeepADBResetService.cancelThen(() -> {
            if (asked != KeepADBFixedPort.pairingGeneration()) return; // switched off meanwhile
            app.startForegroundService(
                    new Intent(app, KeepADBFixedPortPairService.class).setAction(ACTION_START)
                            .putExtra(EXTRA_GENERATION, asked));
        });
    }

    /** Until a cancelled attempt has ended, too. */
    static boolean isRunning() {
        return running;
    }

    /** Ends a run, if there is one, with its notification; a running attempt is cancelled. */
    static void cancel(Context context) {
        if (!running) return;
        try {
            context.startService(new Intent(context, KeepADBFixedPortPairService.class)
                    .setAction(ACTION_CANCEL));
        } catch (RuntimeException e) {
            // The run still ends: its generation is stale, so every reply and result is rejected.
            Log.w(TAG, "cannot cancel the fixed-port pairing", e);
        }
    }

    /** Tests: a fake session; {@code null} restores the real one. */
    static void setSeamsForTesting(PairingFactory factory) {
        pairingFactory = factory == null ? REAL_PAIRING : factory;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        lastStartId = startId;
        String action = intent == null ? null : intent.getAction();
        if (ACTION_START.equals(action)) {
            begin(intent.getLongExtra(EXTRA_GENERATION, -1));
        } else if (ACTION_CODE.equals(action) && pairing != null) {
            Bundle reply = RemoteInput.getResultsFromIntent(intent);
            CharSequence code = reply == null ? null : reply.getCharSequence(EXTRA_CODE);
            onCode(code == null ? "" : code.toString().trim());
        } else {
            // Cancel, or a reply from a notification of a run that already ended.
            finish();
        }
        return START_NOT_STICKY;
    }

    static void dismissSkipped(Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager != null) manager.cancel(SKIPPED_ID);
    }

    private void begin(long asked) {
        getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(
                KeepADBSelfPairService.CHANNEL_ID, getString(R.string.selfpair_channel_name),
                NotificationManager.IMPORTANCE_HIGH));
        boolean stale = asked != KeepADBFixedPort.pairingGeneration();
        // Switched off before Android delivered the start: it still wants a notification.
        KeepADBLockScreen.startForeground(this, NOTIFICATION_ID, stale
                        ? notification(R.string.fixed_port_title, false)
                        : notification(R.string.fixed_port_pair_waiting, true),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
        if (stale) {
            finish(); // an earlier run is stale as well
            return;
        }
        if (pairing == null) {
            dismissSkipped(this);
            generation = asked;
            running = true;
            pairing = pairingFactory.create(this);
            pairing.start();
        }
        main.removeCallbacks(idleTimeout);
        main.postDelayed(idleTimeout, IDLE_TIMEOUT_MS);
    }

    void onCode(String code) {
        if (working || pairing == null) return;
        if (generation != KeepADBFixedPort.pairingGeneration()) {
            finish(); // the key was deleted or the feature switched off meanwhile
            return;
        }
        if (!SelfPairSession.isCode(code)) {
            show(R.string.selfpair_status_wrong_code, true);
            return;
        }
        working = true;
        main.removeCallbacks(idleTimeout);
        show(R.string.fixed_port_pair_working, false);
        Pairing attempt = pairing;
        KeepADBFixedPort.pair(this, generation, () -> attempt.pair(code),
                (result, accepted) -> main.post(() -> onResult(result, accepted)));
    }

    private void onResult(SelfPairSession.Result result, boolean accepted) {
        working = false;
        if (pairing == null || generation != KeepADBFixedPort.pairingGeneration()) {
            finish(); // cancelled or stale: the coordinator already took the key away again
            return;
        }
        if (accepted) {
            // An accepted request can still fail on the worker. Only the key is confirmed here.
            String skipped = KeepADBFixedPort.requestActivation(this);
            int next = skipped == null ? R.string.fixed_port_pair_check : R.string.fixed_port_pair_skipped;
            String text = getString(R.string.fixed_port_pair_done, getString(next), result.fingerprint);
            release();
            Notification done = builder(text).setAutoCancel(true).build();
            if (skipped == null) {
                KeepADBLockScreen.startForeground(this, NOTIFICATION_ID, done,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
                stopForeground(STOP_FOREGROUND_DETACH);
            } else {
                stopForeground(STOP_FOREGROUND_REMOVE);
            }
            KeepADBLockScreen.post(this, getSystemService(NotificationManager.class),
                    skipped == null ? NOTIFICATION_ID : SKIPPED_ID, done);
            running = false;
            stopSelf(lastStartId);
            return;
        }
        if (result.failure == SelfPairSession.Failure.WRONG_CODE) {
            show(R.string.selfpair_status_wrong_code, true);
        } else if (result.failure == SelfPairSession.Failure.NO_PAIRING_DIALOG) {
            show(R.string.selfpair_status_no_dialog, true);
        } else if (result.failure == SelfPairSession.Failure.DISCOVERY_BUSY) {
            show(R.string.selfpair_status_discovery_busy, true);
        } else {
            show(R.string.fixed_port_pair_failed, true);
        }
        main.postDelayed(idleTimeout, IDLE_TIMEOUT_MS);
    }

    private void show(int textRes, boolean reply) {
        KeepADBLockScreen.post(this, getSystemService(NotificationManager.class), NOTIFICATION_ID,
                notification(textRes, reply));
    }

    private Notification notification(int textRes, boolean reply) {
        Notification.Builder builder = builder(getString(textRes));
        if (reply) {
            int flags = PendingIntent.FLAG_UPDATE_CURRENT
                    | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                            ? PendingIntent.FLAG_MUTABLE : 0);
            PendingIntent code = PendingIntent.getService(this, 1,
                    new Intent(this, KeepADBFixedPortPairService.class).setAction(ACTION_CODE),
                    flags);
            builder.addAction(new Notification.Action.Builder(null,
                    getString(R.string.selfpair_enter_code), code)
                    .addRemoteInput(new RemoteInput.Builder(EXTRA_CODE)
                            .setLabel(getString(R.string.selfpair_code_label)).build())
                    .build());
            PendingIntent cancel = PendingIntent.getService(this, 2,
                    new Intent(this, KeepADBFixedPortPairService.class).setAction(ACTION_CANCEL),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            builder.addAction(new Notification.Action.Builder(null,
                    getString(android.R.string.cancel), cancel).build());
        }
        return builder.build();
    }

    private Notification.Builder builder(String text) {
        PendingIntent open = PendingIntent.getActivity(this, NOTIFICATION_ID,
                new Intent(this, SettingsActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        .putExtra(SettingsActivity.EXTRA_FOCUS_FIXED_PORT, true),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder = new Notification.Builder(this,
                KeepADBSelfPairService.CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_keepadb)
                .setContentTitle(getString(R.string.fixed_port_title))
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                // Its own group, like the self-pairing: grouped, the reply ends up two taps deep.
                .setGroup(KeepADBSelfPairService.CHANNEL_ID + "_fixed_port")
                .setContentIntent(open);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }
        return builder;
    }

    private void release() {
        main.removeCallbacks(idleTimeout);
        if (pairing != null) {
            pairing.stop();
            pairing = null;
        }
    }

    private void finish() {
        if (working) {
            // Cancel the attempt; its result comes back and ends the run then.
            if (pairing != null) pairing.stop();
            pairing = null;
            return;
        }
        release();
        running = false;
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf(lastStartId);
    }

    @Override
    public void onDestroy() {
        release();
        running = false;
        super.onDestroy();
    }
}
