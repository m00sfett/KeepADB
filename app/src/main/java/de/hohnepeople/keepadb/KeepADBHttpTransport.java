package de.hohnepeople.keepadb;

import android.util.Log;

import de.hohnepeople.keepadb.privacy.KeepADBAddressMask;
import de.hohnepeople.keepadb.privacy.KeepADBUrlRedaction;

import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * #700: the default {@link RegisterTransport.HttpTransport}, the only place that opens an
 * {@link HttpURLConnection}. It bundles the HTTP configuration (no redirects, 2000 ms connect and
 * read timeout, a total deadline from {@link KeepADBHttpDeadline} (#1186), UTF-8 body with a fixed
 * length) and the release of the connection, and reports
 * success for a 2xx response only, together with how the request ended (#1049: returned, no
 * longer noted on the client). It is a stateless adapter: no executor, queue, timer, retry or
 * operation generation lives here; {@link KeepADBRegisterClient} still owns all of them and
 * decides what a result means.
 */
final class KeepADBHttpTransport implements RegisterTransport.HttpTransport {
    // Same tag as before the extraction, so existing log filters keep matching.
    private static final String TAG = "KeepADBRegisterClient";

    @Override
    public TransportResult postJson(String targetUrl, String payload, String logLabel) {
        HttpURLConnection conn = null;
        try {
            byte[] bytes = payload.getBytes(StandardCharsets.UTF_8);

            URL url = new URL(targetUrl);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setInstanceFollowRedirects(false);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setConnectTimeout(KeepADBHttpDeadline.TIMEOUT_MS);
            conn.setReadTimeout(KeepADBHttpDeadline.TIMEOUT_MS);
            conn.setDoOutput(true);
            conn.setFixedLengthStreamingMode(bytes.length);

            try (KeepADBHttpDeadline.Armed deadline = KeepADBHttpDeadline.arm(conn::disconnect)) {
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(bytes);
                    os.flush();
                }

                int code = conn.getResponseCode();
                if (deadline.fired()) throw new IOException("total request deadline exceeded");
                Log.d(TAG, "Register update for " + KeepADBAddressMask.maskEndpointForDisplay(logLabel)
                        + " returned HTTP " + code);
                return TransportResult.http(code);
            }
        } catch (IOException e) {
            // #881: the exception class only -- its message can carry the host or the URL.
            Log.w(TAG, "Could not update register at " + KeepADBUrlRedaction.forWebhookLog(targetUrl)
                    + " (" + e.getClass().getSimpleName() + ")");
            return TransportResult.error(e);
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    @Override
    public TransportResult delete(String targetUrl) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(targetUrl);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("DELETE");
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(KeepADBHttpDeadline.TIMEOUT_MS);
            conn.setReadTimeout(KeepADBHttpDeadline.TIMEOUT_MS);

            try (KeepADBHttpDeadline.Armed deadline = KeepADBHttpDeadline.arm(conn::disconnect)) {
                int code = conn.getResponseCode();
                if (deadline.fired()) throw new IOException("total request deadline exceeded");
                Log.d(TAG, "Register delete returned HTTP " + code);
                return TransportResult.http(code);
            }
        } catch (IOException e) {
            Log.w(TAG, "Could not reach register to unregister at "
                    + KeepADBUrlRedaction.forWebhookLog(targetUrl) + " (" + e.getClass().getSimpleName() + ")");
            return TransportResult.error(e);
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }
}
