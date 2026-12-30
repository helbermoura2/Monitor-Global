package top.monitorglobal.tv;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.RemoteException;

import java.util.ArrayList;

/**
 * Envia avisos do Argos Mobile para o Mosaico Mobile
 * ({@code br.com.mosaicotv.mobile}) via Messenger bound service,
 * no protocolo do MobileArgosProtocol do Mosaico: campos
 * eventId/kind/title/detail/issuedAtEpochMs/eventTimeEpochMs/
 * latitude/longitude e afins. Tipos: sismo e tsunami (push) e
 * chuva, tempo e resumo diário (avisos) — todos entram na fila
 * serial do Mosaico Mobile. Falha silenciosamente se o Mosaico
 * Mobile não estiver instalado; a notificação do Argos já saiu.
 */
final class MosaicoMobileSinkClient {
    static final String TARGET_PACKAGE = "br.com.mosaicotv.mobile";
    static final String ACTION = "br.com.mosaicotv.mobile.action.ARGOS_EVENT_SINK";
    static final int PROTOCOL_VERSION = 1;
    static final int MSG_HELLO = 1;
    static final int MSG_SHOW_EVENT = 3;
    static final int MSG_BYE = 5;
    static final long DURATION_MS = 25_000L;

    private MosaicoMobileSinkClient() {}

    static void sendNotice(Context context, PhoneNotice notice) {
        if (context == null || notice == null) return;
        dispatch(context.getApplicationContext(), buildNoticeBundle(notice));
    }

    static void sendPushAlert(Context context, Alert alert) {
        if (context == null || alert == null
                || alert.id == null || alert.id.isEmpty()) return;
        dispatch(context.getApplicationContext(), buildAlertBundle(alert));
    }

    static Bundle buildNoticeBundle(PhoneNotice n) {
        Bundle b = new Bundle();
        b.putString("eventId", n.id != null && !n.id.isEmpty()
                ? n.id : "notice-" + n.issuedAt);
        b.putString("kind", n.kind != null && !n.kind.isEmpty() ? n.kind : "weather");
        if (n.version != null) b.putString("version", n.version);
        if (n.title != null) b.putString("title", n.title);
        if (n.body != null) b.putString("detail", n.body);
        if (n.kind != null) b.putString("state", n.kind);
        if (n.issuedAt > 0) {
            b.putLong("issuedAtEpochMs", n.issuedAt);
            b.putLong("eventTimeEpochMs", n.issuedAt);
        }
        b.putLong("durationMs", DURATION_MS);
        return b;
    }

    static Bundle buildAlertBundle(Alert a) {
        Bundle b = new Bundle();
        b.putString("eventId", a.id);
        b.putString("kind", a.kind != null ? a.kind : "earthquake");
        if (a.version != null) b.putString("version", a.version);
        if (a.title != null) b.putString("title", a.title);
        if (a.detail != null) b.putString("detail", a.detail);
        if (a.state != null) b.putString("state", a.state);
        if (a.issuedAt > 0) b.putLong("issuedAtEpochMs", a.issuedAt);
        if (a.eventTime > 0) b.putLong("eventTimeEpochMs", a.eventTime);
        b.putBoolean("eligible", a.eligible);
        if (Double.isFinite(a.magnitude)) b.putDouble("magnitude", a.magnitude);
        if (Double.isFinite(a.depth)) b.putDouble("depthKm", a.depth);
        if (Double.isFinite(a.originLatitude)
                && Double.isFinite(a.originLongitude)) {
            b.putDouble("latitude", a.originLatitude);
            b.putDouble("longitude", a.originLongitude);
        }
        putText(b, "countryCode", a.countryCode);
        putText(b, "source", a.source);
        putText(b, "targetArea", a.targetArea);
        putText(b, "tsunamiSummary", a.tsunamiSummary);
        putText(b, "populationSummary", a.populationSummary);
        putText(b, "nearbySummary", a.nearbySummary);
        putText(b, "feltSummary", a.feltSummary);
        putText(b, "officialEventId", a.officialEventId);
        if (a.aliases != null && !a.aliases.isEmpty()) {
            b.putStringArrayList("aliases", new ArrayList<>(a.aliases));
        }
        b.putLong("durationMs", DURATION_MS);
        return b;
    }

    private static void putText(Bundle b, String key, String value) {
        if (value != null && !value.isEmpty()) b.putString(key, value);
    }

    private static void dispatch(Context appContext, Bundle eventBundle) {
        Intent intent = new Intent(ACTION);
        intent.setPackage(TARGET_PACKAGE);
        try {
            if (appContext.getPackageManager().resolveService(intent, 0) == null) {
                return;
            }
        } catch (Throwable ignored) {
            return;
        }

        Handler mainHandler = new Handler(Looper.getMainLooper());
        ServiceConnection conn = new ServiceConnection() {
            @Override
            public void onServiceConnected(ComponentName name, IBinder service) {
                Messenger remote = new Messenger(service);
                try {
                    Message hello = Message.obtain(null, MSG_HELLO, PROTOCOL_VERSION, 0);
                    remote.send(hello);

                    Message show = Message.obtain(null, MSG_SHOW_EVENT);
                    show.setData(eventBundle);
                    remote.send(show);

                    Message bye = Message.obtain(null, MSG_BYE);
                    remote.send(bye);
                } catch (RemoteException ignored) {
                } finally {
                    mainHandler.post(() -> {
                        try {
                            appContext.unbindService(this);
                        } catch (IllegalArgumentException ignored) {
                        }
                    });
                }
            }

            @Override
            public void onServiceDisconnected(ComponentName name) {
            }
        };

        try {
            boolean bound = appContext.bindService(intent, conn, Context.BIND_AUTO_CREATE);
            if (!bound) {
                try {
                    appContext.unbindService(conn);
                } catch (IllegalArgumentException ignored) {
                }
            }
        } catch (SecurityException ignored) {
        }
    }
}
