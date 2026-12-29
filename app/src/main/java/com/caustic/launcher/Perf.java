package com.caustic.launcher;

import android.os.SystemClock;
import android.util.Log;

final class Perf {
    static long start() { return BuildConfig.TIMINGS ? SystemClock.elapsedRealtimeNanos() : 0; }
    static void end(String event,long start) {
        if(BuildConfig.TIMINGS) Log.i("CausticPerf",event+" ms="+(SystemClock.elapsedRealtimeNanos()-start)/1_000_000.0);
    }
}
