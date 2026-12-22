package com.pawprint.archive.receiver;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;

/**
 * 动态注册系统网络变化广播接收器（对应教材 8.5 系统广播 + 自定义广播联动）。
 *
 * 链路：系统 ConnectivityManager.CONNECTIVITY_ACTION → 本接收器判定联网状态
 *      → 发送包内自定义广播 ACTION_NETWORK_STATUS → 界面更新断网横幅并在恢复时自动重试。
 */
public class NetworkReceiver extends BroadcastReceiver {

    public static final String ACTION_NETWORK_STATUS =
            "com.pawprint.archive.ACTION_NETWORK_STATUS";
    public static final String EXTRA_CONNECTED = "extra_connected";

    @Override
    public void onReceive(Context context, Intent intent) {
        boolean connected = isNetworkConnected(context);
        Intent statusIntent = new Intent(ACTION_NETWORK_STATUS);
        statusIntent.setPackage(context.getPackageName());
        statusIntent.putExtra(EXTRA_CONNECTED, connected);
        context.sendBroadcast(statusIntent);
    }

    public static boolean isNetworkConnected(Context context) {
        ConnectivityManager cm =
                (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) {
            return false;
        }
        Network active = cm.getActiveNetwork();
        if (active == null) {
            return false;
        }
        NetworkCapabilities caps = cm.getNetworkCapabilities(active);
        return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
    }
}
