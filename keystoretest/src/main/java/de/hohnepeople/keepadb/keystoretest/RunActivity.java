package de.hohnepeople.keepadb.keystoretest;

import android.app.Activity;
import android.os.Bundle;
import android.widget.ScrollView;
import android.widget.TextView;

/** #1075: runs the Keystore checks off the main thread and shows the report. */
public class RunActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        TextView text = new TextView(this);
        text.setTextIsSelectable(true);
        text.setPadding(32, 32, 32, 32);
        text.setText("Running...");
        ScrollView scroll = new ScrollView(this);
        scroll.addView(text);
        setContentView(scroll);
        new Thread(() -> {
            KeystoreChecks checks = new KeystoreChecks();
            checks.runAll();
            String report = checks.report();
            runOnUiThread(() -> text.setText(report));
        }, "keystore-checks").start();
    }
}
