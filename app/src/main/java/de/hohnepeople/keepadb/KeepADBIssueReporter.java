package de.hohnepeople.keepadb;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.net.Uri;

import java.util.BitSet;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Builds a user-editable, privacy-safe feedback report draft. */
final class KeepADBIssueReporter {
    static final String FEEDBACK_URL = "https://keepadb.roteson.de/feedback";
    private static final Pattern NETWORK_HOST = Pattern.compile("(?i)\\bhost=[^\\s]+");
    private static final Pattern NETWORK_PORT = Pattern.compile("(?i)\\bport=\\d+");
    // #574: the feedback report draft masks bssid=/ssid= fully, stricter than the OUI-preserving
    // KeepADBDiagnostics.maskNetworkIdentifiersForExport() the raw export already applied. Runs
    // to end-of-line (this method already processes one line at a time) rather than stopping at
    // the first space, so a value with an embedded space -- most plausibly a future free-text
    // SSID -- does not leak its remainder unmasked.
    private static final Pattern NETWORK_BSSID = Pattern.compile("(?i)\\bbssid=.*");
    private static final Pattern NETWORK_SSID = Pattern.compile("(?i)\\bssid=.*");

    // Either part identifies one event of KeepADBDiagnostics.formatEvent(), also in an edited line.
    private static final Pattern EVENT_KEY =
            Pattern.compile("ts=\\d{4}-\\S+|elapsedMs=\\d+ pid=\\d+");

    private KeepADBIssueReporter() {}

    static String buildBody(Context context, boolean includeDiagnostics) {
        String body = buildBaseBody(context);
        return includeDiagnostics
                ? addDiagnosticsSection(body, buildDiagnosticsSection(context)) : body;
    }

    private static String buildBaseBody(Context context) {
        String unavailable = context.getString(R.string.issue_report_unavailable);
        String version = unavailable;
        String versionCode = unavailable;
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(
                    context.getPackageName(), 0);
            version = info.versionName == null || info.versionName.isEmpty()
                    ? unavailable : info.versionName;
            versionCode = Long.toString(info.getLongVersionCode());
        } catch (Exception ignored) {
            // Keep the draft usable when package metadata is unavailable.
        }

        String locale = context.getResources().getConfiguration().getLocales().isEmpty()
                ? unavailable
                : context.getResources().getConfiguration().getLocales().get(0).toLanguageTag();
        String androidVersion = Build.VERSION.RELEASE == null || Build.VERSION.RELEASE.isEmpty()
                ? unavailable : Build.VERSION.RELEASE;
        String model = Build.MODEL == null || Build.MODEL.isEmpty() ? unavailable : Build.MODEL;

        String body = context.getString(R.string.issue_report_body,
                context.getString(R.string.issue_report_placeholder_problem_type), locale,
                context.getString(R.string.issue_report_placeholder_expected),
                context.getString(R.string.issue_report_placeholder_actual),
                context.getString(R.string.issue_report_placeholder_steps), version, versionCode,
                androidVersion, Integer.toString(Build.VERSION.SDK_INT), model,
                context.getString(R.string.issue_report_placeholder_logs),
                context.getString(R.string.issue_report_placeholder_screenshots),
                context.getString(R.string.issue_report_placeholder_notes));
        return body.replaceAll("\\s+##\\s+", "\n## ");
    }

    static String buildFeedbackUrl(Context context, String issueType) {
        String version = "";
        try {
            version = context.getPackageManager().getPackageInfo(context.getPackageName(), 0)
                    .versionName;
        } catch (Exception ignored) {
            // Omit unavailable metadata; the user can still complete the form.
        }
        String device = Build.MODEL + " / Android " + Build.VERSION.RELEASE
                + " (SDK " + Build.VERSION.SDK_INT + ")";
        return buildFeedbackUrl(issueType, version, device);
    }

    static String buildFeedbackUrl(String issueType, String appVersion, String deviceInfo) {
        String type = "bug".equals(issueType) || "translation".equals(issueType)
                || "suggestion".equals(issueType) ? issueType : "other";
        Uri.Builder url = Uri.parse(FEEDBACK_URL).buildUpon().appendQueryParameter("issueType", type);
        appendMetadata(url, "appVersion", appVersion, 100);
        appendMetadata(url, "deviceInfo", deviceInfo, 200);
        return url.build().toString();
    }

    private static void appendMetadata(Uri.Builder url, String key, String value, int limit) {
        if (value == null) return;
        // The website accepts valid UTF-8 without control characters, counted in code points.
        StringBuilder safe = new StringBuilder();
        value.codePoints().filter(c -> !Character.isISOControl(c)
                && (c < 0xd800 || c > 0xdfff)).limit(limit).forEach(safe::appendCodePoint);
        if (safe.length() > 0) url.appendQueryParameter(key, safe.toString());
    }

    static String buildDiagnosticsSection(Context context) {
        return context.getString(R.string.issue_report_diagnostics_section) + "\n\n"
                + redactDiagnostics(KeepADBDiagnostics.exportForIssueReport(context));
    }

    static String redactDiagnostics(String diagnostics) {
        if (diagnostics == null || diagnostics.isEmpty()) {
            return KeepADBDiagnostics.redact(diagnostics);
        }
        StringBuilder result = new StringBuilder(diagnostics.length());
        String[] lines = diagnostics.split("\\n", -1);
        for (int index = 0; index < lines.length; index++) {
            if (index > 0) result.append('\n');
            String line = lines[index];
            if (!line.isEmpty()) {
                line = KeepADBDiagnostics.redact(line);
                line = NETWORK_HOST.matcher(line).replaceAll("host=[REDACTED]");
                line = NETWORK_PORT.matcher(line).replaceAll("port=[REDACTED]");
                line = NETWORK_BSSID.matcher(line).replaceAll("bssid=[REDACTED]");
                line = NETWORK_SSID.matcher(line).replaceAll("ssid=[REDACTED]");
            }
            result.append(line);
        }
        return result.toString();
    }

    static String addDiagnosticsSection(String body, String diagnosticsSection) {
        int notesStart = body.lastIndexOf("\n\n## ");
        if (notesStart < 0) return body + "\n\n" + diagnosticsSection;
        return body.substring(0, notesStart) + "\n\n" + diagnosticsSection
                + body.substring(notesStart);
    }

    static boolean containsDiagnosticsSection(String body, String sectionTitle) {
        return body.contains("\n\n" + sectionTitle + "\n\n");
    }

    /**
     * #1359: removes the marked range and every line of the generated {@code section}, wherever it
     * is now: undo and paste put the text back without its mark. A generated line the user edited
     * goes as a whole. Words next to an unchanged generated line stay.
     *
     * @param markStart start of the marked range, or -1
     */
    static String removeGeneratedDiagnostics(
            String text, int markStart, int markEnd, String section) {
        BitSet generated = new BitSet(text.length());
        if (markStart >= 0) generated.set(markStart, markEnd);
        if (section != null) {
            Set<String> keys = new HashSet<>();
            // The first line is the heading, which removeDiagnosticsSection() handles.
            for (String line : section.substring(section.indexOf('\n') + 1).split("\n")) {
                if (line.trim().isEmpty()) continue;
                for (int at = text.indexOf(line); at >= 0;
                        at = text.indexOf(line, at + line.length())) {
                    generated.set(at, at + line.length());
                }
                Matcher key = EVENT_KEY.matcher(line);
                while (key.find()) keys.add(key.group());
            }
            for (int start = 0, end; start < text.length(); start = end + 1) {
                end = text.indexOf('\n', start);
                if (end < 0) end = text.length();
                Matcher key = EVENT_KEY.matcher(text).region(start, end);
                while (key.find()) {
                    if (!generated.get(key.start()) && keys.contains(key.group())) {
                        generated.set(start, end);
                    }
                }
                // An emptied line goes with its line break.
                if (end > start && end < text.length() && generated.nextClearBit(start) >= end) {
                    generated.set(end);
                }
            }
        }
        StringBuilder kept = new StringBuilder(text.length());
        for (int at = 0; at < text.length(); ) {
            int removed = generated.nextSetBit(at);
            if (removed < 0) return kept.append(text, at, text.length()).toString();
            kept.append(text, at, removed);
            at = generated.nextClearBit(removed);
            // Keep at most one blank line where the removed text was.
            int before = 0;
            while (before < kept.length() && kept.charAt(kept.length() - 1 - before) == '\n') before++;
            int after = 0;
            while (at + after < text.length() && text.charAt(at + after) == '\n') after++;
            if (after > 0) {
                kept.setLength(kept.length() - Math.min(before, Math.max(0, before + after - 2)));
            }
        }
        return kept.toString();
    }

    static String removeDiagnosticsSection(String body, String sectionTitle) {
        String marker = "\n\n" + sectionTitle + "\n\n";
        int start = body.indexOf(marker);
        if (start < 0) return body;
        // The marker's own line breaks may already belong to the next heading.
        int nextHeading = body.indexOf("\n\n## ", start + marker.length() - 2);
        return nextHeading < 0
                ? body.substring(0, start)
                : body.substring(0, start) + body.substring(nextHeading);
    }
}
