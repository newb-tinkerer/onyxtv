package com.tvos.launcher;

import android.app.Activity;
import android.os.Bundle;

/**
 * No-UI activity registered for android.intent.action.ASSIST so the remote's
 * Google Assistant button triggers Refresh Performance from any app.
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
