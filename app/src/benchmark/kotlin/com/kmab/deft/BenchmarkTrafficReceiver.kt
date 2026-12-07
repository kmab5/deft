package com.kmab.deft

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.TrafficStats
import android.os.Process

/** The diagnostic package reads its own network byte counters without a proxy or VPN. */
class BenchmarkTrafficReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val uid = Process.myUid()
        resultData = "rx=${TrafficStats.getUidRxBytes(uid)} tx=${TrafficStats.getUidTxBytes(uid)}"
    }
}
