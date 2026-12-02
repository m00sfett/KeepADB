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

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/**
 * #1069: the guided one-time pairing of the fixed-port key. As in the self-pairing of #962 the
 * user opens Android's "Pair device with pairing code" dialog and types the six digits into a
 * notification reply (the dialog must stay open, so the app cannot be in front). The session pairs
 * the persistent Keystore key instead of an ephemeral one and sends no command; the grant flow of
 * {@link KeepADBSelfPairService} is not involved. A successful pairing activates the fixed port.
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
    static final int NOTIFICATION_ID = 1069;
    /** Nobody leaves a pairing dialog open this long; do not hold a foreground service for it. */
    private static final long IDLE_TIMEOUT_MS = 10 * 60 * 1000;

    private static final PairingFactory REAL_PAIRING = context -> {
        SelfPairSession session = new SelfPairSession(context.getSystemService(NsdManager.class),
                context.getPackageName(), visible -> { });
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
    private static ExecutorService executorForTesting;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable idleTimeout = this::finish;
    private ExecutorService worker;
    private Pairing pairing;
    private boolean working;

    static void start(Context context) {
        context.startForegroundService(new Intent(context, KeepADBFixedPortPairService.class)
                .setAction(ACTION_START));
    }

    /** Tests: a fake session and a controlled executor; {@code null} restores the real ones. */
    static void setSeamsForTesting(PairingFactory factory, ExecutorService executor) {
        pairingFactory = factory == null ? REAL_PAIRING : factory;
        executorForTesting = executor;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        worker = executorForTesting != null ? executorForTesting : Executors.newSingleThreadExecutor();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_START.equals(action)) {
            begin();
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

    private void begin() {
        getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(
                KeepADBSelfPairService.CHANNEL_ID, getString(R.string.selfpair_channel_name),
                NotificationManager.IMPORTANCE_HIGH));
        KeepADBLockScreen.startForeground(this, NOTIFICATION_ID,
                notification(R.string.fixed_port_pair_waiting, true),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
        if (pairing == null) {
            pairing = pairingFactory.create(this);
            pairing.start();
        }
        main.removeCallbacks(idleTimeout);
        main.postDelayed(idleTimeout, IDLE_TIMEOUT_MS);
    }

    void onCode(String code) {
        if (working || pairing == null) return;
        if (!SelfPairSession.isCode(code)) {
            show(R.string.selfpair_status_wrong_code, true);
            return;
        }
        working = true;
        main.removeCallbacks(idleTimeout);
        show(R.string.fixed_port_pair_working, false);
        Pairing running = pairing;
        try {
            worker.execute(() -> {
                SelfPairSession.Result result;
                try {
                    result = running.pair(code);
                } catch (RuntimeException e) {
                    Log.w(TAG, "fixed-port pairing failed unexpectedly", e);
                    result = new SelfPairSession.Result(SelfPairSession.Failure.PAIRING_FAILED, null);
                }
                SelfPairSession.Result finished = result;
                main.post(() -> onResult(finished));
            });
        } catch (RejectedExecutionException e) {
            working = false;
            finish();
        }
    }

    private void onResult(SelfPairSession.Result result) {
        working = false;
        if (pairing == null) return; // the service ended meanwhile
        if (result.failure == null) {
            KeepADBFixedPort.onPaired(this);
            // The pairing entry stays listed under Android's paired devices; say which one it is.
            String text = getString(R.string.fixed_port_pair_done, result.fingerprint);
            release();
            Notification done = builder(text).build();
            KeepADBLockScreen.startForeground(this, NOTIFICATION_ID, done,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
            stopForeground(STOP_FOREGROUND_DETACH);
            KeepADBLockScreen.post(this, getSystemService(NotificationManager.class),
                    NOTIFICATION_ID, done);
            stopSelf();
            return;
        }
        if (result.failure == SelfPairSession.Failure.WRONG_CODE) {
            show(R.string.selfpair_status_wrong_code, true);
        } else if (result.failure == SelfPairSession.Failure.NO_PAIRING_DIALOG) {
            show(R.string.selfpair_status_no_dialog, true);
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
        if (working) return; // the attempt reports back and ends the run then
        release();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        release();
        worker.shutdownNow();
        super.onDestroy();
    }
}
