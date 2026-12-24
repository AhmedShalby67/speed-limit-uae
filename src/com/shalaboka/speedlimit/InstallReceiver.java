package com.shalaboka.speedlimit;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.widget.Toast;

/** Android answers an install here: first to ask the driver, then with the result. Closed to other apps. */
public final class InstallReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent status) {
        int code = status.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (code == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent ask = status.getParcelableExtra(Intent.EXTRA_INTENT);
            if (ask != null) context.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } else if (code != PackageInstaller.STATUS_SUCCESS && code != PackageInstaller.STATUS_FAILURE_ABORTED) {
            Toast.makeText(context, Language.wrap(context).getString(R.string.not_installed,
                    status.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)), Toast.LENGTH_LONG).show();
        }
    }
}
