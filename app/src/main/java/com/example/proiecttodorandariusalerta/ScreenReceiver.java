package com.example.proiecttodorandariusalerta;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class ScreenReceiver extends BroadcastReceiver {
    private static int count = 0;
    private static long lastTime = 0;

    @Override
    public void onReceive(Context context, Intent intent) {
        long now = System.currentTimeMillis();
        if (now - lastTime > 2000) count = 0;

        count++;
        lastTime = now;

        if (count >= 3) {
            count = 0;
            if (context instanceof MainActivity) {
                ((MainActivity) context).startSOSCountDown();
            } else {
                Intent i = new Intent(context, MainActivity.class);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                i.putExtra("TRIGGER_SOS", true);
                context.startActivity(i);
            }
        }
    }
}