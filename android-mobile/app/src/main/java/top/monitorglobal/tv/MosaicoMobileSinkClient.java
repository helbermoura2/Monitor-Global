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
 * no conjunto inteiro de alertas igual ao da TV (beta14 do
 * Mosaico Mobile, ordem do Helber em 2026-12-30: "Quero o
 * celular igual ao da tv"): SHOW_EVENT com category/severity/
 * displayMode/expiresAtEpochMs e os campos opcionais do fio da
 * TV que este app realmente tem — sismo/tsunami de push (com
 * mapa, identidade, companion e resumos reais do Alert), chuva/
 * tempo/resumo de aviso, alarme de chuva local com os fatos
 * rainAlarm* do eco de radar e boletim do dia como previsão.
 * Categoria que o Argos celular não produz (Defesa Civil/cell,
 * CGE, storm, cotações, satélite, voz) não é inventada aqui: o
 * host do Mosaico Mobile já aceita e desenha todas elas quando
 * o Argos mandar, igual à TV.
 *
 * Acks de verdade, como na TV: cada envio leva replyTo e a
 * ligação fica aberta até o ACK_DONE (ou duplicate/
 * not_watching/error). ACK_RECEIVED é só aceito/enfileirado na
 * fila serial do host — demora do ACK_SHOWING depois dele não é
 * falha nem motivo de aviso duplicado; ACK_SHOWING só vem do
 * primeiro quadro exibido em primeiro plano, que é o sinal para
 * a narração casada. Falha silenciosamente se o Mosaico Mobile
 * não estiver instalado; a notificação do Argos já saiu.
 */
final class MosaicoMobileSinkClient {
    static final String TARGET_PACKAGE = "br.com.mosaicotv.mobile";
    static final String ACTION = "br.com.mosaicotv.mobile.action.ARGOS_EVENT_SINK";
    static final int PROTOCOL_VERSION = 1;
    static final int MSG_HELLO = 1;
    static final int MSG_SHOW_EVENT = 3;
    static final int MSG_BYE = 5;
    static final int MSG_EVENT_FRAME = 6;
    static final int MSG_ACK_RECEIVED = 103;
    static final int MSG_ACK_SHOWING = 104;
    static final int MSG_ACK_DONE = 105;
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

    /** Boletim de hoje/amanhã como previsão do dia da TV. */
    static void sendWeatherBrief(Context context, String slotKey,
                                 String title, String message, long now) {
        if (context == null || title == null || title.isEmpty()
                || message == null || message.isEmpty()) return;
        Bundle b = new Bundle();
        b.putString("eventId", "weather-brief-" + slotKey);
        b.putString("kind", "weather");
        b.putString("category", "daily_weather");
        b.putString("title", title);
        b.putString("detail", message);
        b.putString("infoKind", "daily_weather");
        b.putString("infoTitle", title);
        b.putString("infoDetail", message);
        b.putString("displayMode", "L");
        if (now > 0) {
            b.putLong("issuedAtEpochMs", now);
            b.putLong("eventTimeEpochMs", now);
        }
        b.putLong("durationMs", DURATION_MS);
        dispatch(context.getApplicationContext(), b);
    }

    /**
     * Alarme de chuva local com os fatos rainAlarm* reais do eco
     * de radar (mesmos campos do alarme da Liberdade da TV):
     * distância/direção, intensidade/área, pico, deslocamento,
     * ETA só com trajetória confiável e o epoch real do quadro.
     * Fato ausente não viaja — nada inventado.
     */
    static void sendRainAlarm(Context context, String placeTitle,
                              PhoneRainAlarmModel.Result result,
                              String body, long now, long frameAtEpochMs) {
        if (context == null || result == null || !result.echoFound) return;
        String title = result.rainNow
                ? "Chuva sobre " + placeTitle
                : "Chuva " + PhoneRainAlarmModel.distanceText(result.nearestKm)
                        + " · " + placeTitle;
        Bundle b = new Bundle();
        b.putString("eventId", "rain-alarm-" + frameAtEpochMs);
        b.putString("kind", "rain");
        b.putString("category", "rain");
        b.putString("title", title);
        b.putString("detail", body == null ? "" : body);
        b.putString("displayMode", "L");
        b.putString("rainTitle", title);
        b.putBoolean("rainLiquid", result.rainNow);
        if (now > 0) {
            b.putLong("issuedAtEpochMs", now);
            b.putLong("eventTimeEpochMs", now);
            b.putLong("rainAtEpochMs", frameAtEpochMs > 0
                    ? frameAtEpochMs : now);
        }
        b.putBoolean("rainAlarm", true);
        b.putBoolean("rainAlarmRainNow", result.rainNow);
        b.putBoolean("rainAlarmPartial", result.partial);
        if (Double.isFinite(result.nearestKm)) {
            b.putDouble("rainAlarmDistanceKm",
                    Math.max(0.0, Math.min(60.0, result.nearestKm)));
        }
        b.putString("rainAlarmDirection",
                PhoneRainAlarmModel.bearingTo(
                        result.nearestXKm, result.nearestYKm));
        if (result.motion != null) {
            if (Double.isFinite(result.motion.speedKmh)) {
                b.putDouble("rainAlarmSpeedKmh",
                        Math.max(0.0, Math.min(120.0, result.motion.speedKmh)));
            }
            b.putString("rainAlarmMotionDirection",
                    PhoneRainAlarmModel.cardinal(result.motion.headingDeg));
        }
        if (Double.isFinite(result.peakRateMmH)) {
            b.putDouble("rainAlarmPeakRateMmH",
                    Math.max(0.0, Math.min(1000.0, result.peakRateMmH)));
        }
        b.putInt("rainAlarmIntensityScore", result.intensityScore);
        b.putInt("rainAlarmAreaScore", result.areaScore);
        if (result.etaMinutes != null
                && Double.isFinite(result.etaMinutes)) {
            b.putInt("rainAlarmEtaMinutes",
                    (int) Math.round(result.etaMinutes));
        }
        if (frameAtEpochMs > 0) {
            b.putLong("rainAlarmFrameAtEpochMs", frameAtEpochMs);
        }
        b.putLong("durationMs", DURATION_MS);
        dispatch(context.getApplicationContext(), b);
    }

    static Bundle buildNoticeBundle(PhoneNotice n) {
        Bundle b = new Bundle();
        b.putString("eventId", n.id != null && !n.id.isEmpty()
                ? n.id : "notice-" + n.issuedAt);
        b.putString("kind", n.kind != null && !n.kind.isEmpty() ? n.kind : "weather");
        // Categoria da TV para o aviso: chuva vai para a tarja de
        // chuva, tempo sem campos weather* vira a info fiel de
        // previsão do dia e resumo diário vai para a rota summary.
        String category = "rain".equals(n.kind) ? "rain"
                : "daily".equals(n.kind) ? "summary" : "daily_weather";
        b.putString("category", category);
        b.putString("displayMode", "L");
        if (n.version != null) b.putString("version", n.version);
        if (n.title != null) b.putString("title", n.title);
        if (n.body != null) b.putString("detail", n.body);
        if (n.kind != null) b.putString("state", n.kind);
        if ("daily_weather".equals(category)) {
            b.putString("infoKind", "daily_weather");
            if (n.title != null) b.putString("infoTitle", n.title);
            if (n.body != null) b.putString("infoDetail", n.body);
        }
        if ("rain".equals(category) && n.title != null) {
            b.putString("rainTitle", n.title);
        }
        if (n.issuedAt > 0) {
            b.putLong("issuedAtEpochMs", n.issuedAt);
            b.putLong("eventTimeEpochMs", n.issuedAt);
            if ("rain".equals(category)) {
                b.putLong("rainAtEpochMs", n.issuedAt);
            }
        }
        if (n.expiresAt > 0) b.putLong("expiresAtEpochMs", n.expiresAt);
        b.putLong("durationMs", DURATION_MS);
        return b;
    }

    static Bundle buildAlertBundle(Alert a) {
        Bundle b = new Bundle();
        b.putString("eventId", a.id);
        b.putString("kind", a.kind != null ? a.kind : "earthquake");
        // Categoria da TV: sismo no Brasil é a tarja SISMO NO
        // BRASIL; tsunami e demais sismos vão para a página
        // sísmica (o Breaking News M6+ é da tarja pronta).
        String category = "tsunami".equals(a.kind) ? "tsunami"
                : "BR".equalsIgnoreCase(a.countryCode == null
                        ? "" : a.countryCode)
                        ? "brazil_earthquake" : "earthquake";
        b.putString("category", category);
        b.putString("displayMode", "L");
        if (a.version != null) b.putString("version", a.version);
        if (a.title != null) b.putString("title", a.displayTitle());
        if (a.detail != null) b.putString("detail", a.detail);
        if (a.state != null) b.putString("state", a.state);
        if (a.issuedAt > 0) b.putLong("issuedAtEpochMs", a.issuedAt);
        if (a.eventTime > 0) b.putLong("eventTimeEpochMs", a.eventTime);
        if (a.originTime > 0) b.putLong("originTimeEpochMs", a.originTime);
        b.putBoolean("eligible", a.eligible);
        if (Double.isFinite(a.magnitude)) b.putDouble("magnitude", a.magnitude);
        if (Double.isFinite(a.previousMagnitude)) {
            b.putDouble("previousMagnitude", a.previousMagnitude);
        }
        if (Double.isFinite(a.depth)) b.putDouble("depthKm", a.depth);
        if (Double.isFinite(a.originLatitude)
                && Double.isFinite(a.originLongitude)) {
            b.putDouble("latitude", a.originLatitude);
            b.putDouble("longitude", a.originLongitude);
            b.putDouble("originLatitude", a.originLatitude);
            b.putDouble("originLongitude", a.originLongitude);
        }
        putText(b, "countryCode", a.countryCode);
        putText(b, "source", a.source);
        putText(b, "targetArea", a.targetArea);
        putText(b, "tsunamiSummary", a.tsunamiSummary);
        putText(b, "populationSummary", a.populationSummary);
        putText(b, "nearbySummary", a.nearbySummary);
        putText(b, "feltSummary", a.feltSummary);
        putText(b, "officialEventId", a.officialEventId);
        putText(b, "provider", a.provider);
        putText(b, "catalog", a.catalog);
        putText(b, "revision", a.revision);
        putText(b, "mapJson", a.mapJson);
        if (a.aliases != null && !a.aliases.isEmpty()) {
            b.putStringArrayList("aliases", new ArrayList<>(a.aliases));
        }
        if (a.companion != null) {
            Alert c = a.companion;
            putText(b, "companionId", c.id);
            putText(b, "companionKind", c.kind);
            putText(b, "companionState", c.state);
            putText(b, "companionTitle", c.title);
            putText(b, "companionDetail", c.detail);
            putText(b, "companionSource", c.source);
            putText(b, "companionCountryCode", c.countryCode);
            putText(b, "companionTargetArea", c.targetArea);
            putText(b, "companionTsunamiSummary", c.tsunamiSummary);
            putText(b, "companionRevision", c.revision);
            putText(b, "companionPopulationSummary", c.populationSummary);
            putText(b, "companionNearbySummary", c.nearbySummary);
            putText(b, "companionFeltSummary", c.feltSummary);
            putText(b, "companionProvider", c.provider);
            putText(b, "companionCatalog", c.catalog);
            putText(b, "companionOfficialEventId", c.officialEventId);
            putText(b, "companionMapJson", c.mapJson);
            if (c.issuedAt > 0) b.putLong("companionIssuedAtEpochMs", c.issuedAt);
            if (c.eventTime > 0) {
                b.putLong("companionEventTimeEpochMs", c.eventTime);
            }
            if (c.originTime > 0) {
                b.putLong("companionOriginTimeEpochMs", c.originTime);
            }
            if (Double.isFinite(c.magnitude)) {
                b.putDouble("companionMagnitude", c.magnitude);
            }
            if (Double.isFinite(c.previousMagnitude)) {
                b.putDouble("companionPreviousMagnitude", c.previousMagnitude);
            }
            if (Double.isFinite(c.depth)) {
                b.putDouble("companionDepthKm", c.depth);
            }
            if (Double.isFinite(c.originLatitude)
                    && Double.isFinite(c.originLongitude)) {
                b.putDouble("companionOriginLatitude", c.originLatitude);
                b.putDouble("companionOriginLongitude", c.originLongitude);
            }
            if (c.aliases != null && !c.aliases.isEmpty()) {
                b.putStringArrayList("companionAliases",
                        new ArrayList<>(c.aliases));
            }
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
            private boolean closed;

            @Override
            public void onServiceConnected(ComponentName name, IBinder service) {
                Messenger remote = new Messenger(service);
                // replyTo de verdade: os acks voltam por aqui e a
                // ligação só fecha no ACK_DONE (fim do tempo
                // inteiro, duplicate, not_watching ou error).
                Messenger replyTo = new Messenger(new Handler(
                        Looper.getMainLooper(), message -> {
                            if (message.what == MSG_ACK_DONE) close();
                            return true;
                        }));
                try {
                    Message hello = Message.obtain(null, MSG_HELLO, PROTOCOL_VERSION, 0);
                    hello.replyTo = replyTo;
                    remote.send(hello);

                    Message show = Message.obtain(null, MSG_SHOW_EVENT);
                    show.replyTo = replyTo;
                    show.setData(eventBundle);
                    remote.send(show);
                } catch (RemoteException ignored) {
                    close();
                    return;
                }
                // Teto de sanidade da ligação: fila serial longa
                // não segura o bind para sempre; o aviso continua
                // no host mesmo se a ligação fechar aqui.
                mainHandler.postDelayed(this::close, 30L * 60_000L);
            }

            @Override
            public void onServiceDisconnected(ComponentName name) {
                closed = true;
            }

            private void close() {
                if (closed) return;
                closed = true;
                mainHandler.post(() -> {
                    try {
                        appContext.unbindService(this);
                    } catch (IllegalArgumentException ignored) {
                    }
                });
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
