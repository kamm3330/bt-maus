package de.btmaus;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.os.IBinder;

/** Hält die Verbindung, wenn man kurz in eine andere App wechselt; mit Knopf zum Trennen. */
public class LinkService extends Service {
    static final String STOP = "de.btmaus.TRENNEN";

    @Override public int onStartCommand(Intent i, int flags, int id) {
        Link link = Link.get(this);
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("link", "Verbindung", NotificationManager.IMPORTANCE_LOW));
        String name = "Gerät";
        if (link.tv != null) name = link.tv.dev.name;
        else if (link.connected != null) {
            Store.Dev d = link.store.find(link.connected.getAddress());
            if (d != null) name = d.name;
        }
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 1, new Intent(this, LinkService.class).setAction(STOP), PendingIntent.FLAG_IMMUTABLE);
        startForeground(1, new Notification.Builder(this, "link")
                .setSmallIcon(R.drawable.ic_note)
                .setContentTitle("Verbunden mit " + name)
                .setContentText("Handy ist Tastatur und Maus")
                .setContentIntent(open).setOngoing(true)
                .addAction(new Notification.Action.Builder(null, "Trennen", stop).build())
                .build());
        if (i != null && STOP.equals(i.getAction())) link.disconnect();
        if (link.connected == null && link.tv == null) stopSelf();
        return START_NOT_STICKY;
    }

    @Override public void onTaskRemoved(Intent i) { Link.get(this).disconnect(); }

    @Override public IBinder onBind(Intent i) { return null; }
}
