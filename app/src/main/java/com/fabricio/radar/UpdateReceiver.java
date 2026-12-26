package com.fabricio.radar;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.widget.Toast;

/** Recebe o alarme de verificação periódica e o resultado da instalação. */
public class UpdateReceiver extends BroadcastReceiver {

    static final String ACTION_CHECK = "com.fabricio.radar.CHECK_UPDATE";
    static final String ACTION_INSTALL_RESULT = "com.fabricio.radar.INSTALL_RESULT";

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent == null ? "" : intent.getAction();
        if (ACTION_CHECK.equals(action)) {
            if (!Updater.autoEnabled(context)) return;
            final PendingResult pending = goAsync();
            Updater.checkAsync(context, false, (available, message) -> pending.finish());
        } else if (ACTION_INSTALL_RESULT.equals(action)) {
            int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS,
                    PackageInstaller.STATUS_FAILURE);
            if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                if (confirm != null) {
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    try {
                        context.startActivity(confirm);
                    } catch (Exception e) {
                        Updater.log(context, "Não consegui abrir a confirmação de instalação.");
                    }
                }
            } else if (status == PackageInstaller.STATUS_SUCCESS) {
                Updater.log(context, "Atualização instalada com sucesso.");
                Toast.makeText(context, "Radar das Ofertas atualizado.",
                        Toast.LENGTH_LONG).show();
            } else {
                String msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                Updater.log(context, "Instalação não concluída: " + (msg == null ? status : msg));
                Toast.makeText(context, "A atualização não foi instalada.",
                        Toast.LENGTH_LONG).show();
            }
        }
    }
}
