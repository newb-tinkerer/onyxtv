package com.tvos.launcher;

import android.app.Activity;
import android.os.Bundle;

/**
 * Headless Assist target so the Chromecast remote's Google Assistant button
 * triggers OnyxTV's seamless Performance Reset globally from any app.
 */
public class AssistTriggerActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        RemoteButtonService.triggerPerformanceReset(null);
        finish();
        overridePendingTransition(0, 0);
    }
}
