package com.fieldsbowls.boards;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/** Opens the board after the box boots, after an update, and when the relaunch alarm fires. */
public class StartReceiver extends BroadcastReceiver {
    static final String ACTION_RELAUNCH = "com.fieldsbowls.boards.RELAUNCH";

    @Override
    public void onReceive(Context context, Intent intent) {
        // A box that was never set up stays on the home screen.
        if (Boards.url(context) == null) return;
        Log.i("FieldsBoards", "start: " + intent.getAction());
        Intent open = new Intent(context, BoardActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        try {
            // Allowed from the background only with "display over other apps" (README.md).
            context.startActivity(open);
        } catch (RuntimeException e) {
            Log.w("FieldsBoards", "could not open the board", e);
        }
    }
}
