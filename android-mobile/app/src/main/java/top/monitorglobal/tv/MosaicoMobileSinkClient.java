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
 * Todas as categorias da TV são produzidas no celular sem voz
 * (ordem do Helber em 2026-12-30: "Quero tudo, não precisa de
 * voz"): Defesa Civil/cell, CGE, tempestade/granizo, cotações,
 * satélite, resumo estruturado e previsão completa, nos tempos
 * firmados da TV e com dedupe marcado só na exibição confirmada
 * (callback de ACK_DONE). Frame de satélite real viaja em
 * EVENT_FRAME só com a capacidade anunciada no HELLO_ACK.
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
    static final int MSG_HELLO_ACK = 101;
    static final int CAP_RADAR_FRAME = 16;
    static final long DURATION_MS = 25_000L;

    /** Fim do evento no host; reason do ACK_DONE. */
    interface DoneCallback {
        void onDone(String reason);
    }

    /** Frame real de satélite/radar para a lateral do L. */
    static final class Frame {
        final byte[] jpeg;
        final int width, height;
        final long atEpochMs;
        final String source, scopeName, credit;
        final double west, south, east, north;
        final long satelliteAtEpochMs;

        Frame(byte[] jpeg, int width, int height, long atEpochMs,
              String source, String scopeName, String credit,
              double west, double south, double east, double north,
              long satelliteAtEpochMs) {
            this.jpeg = jpeg;
            this.width = width;
            this.height = height;
            this.atEpochMs = atEpochMs;
            this.source = source;
            this.scopeName = scopeName;
            this.credit = credit;
            this.west = west;
            this.south = south;
            this.east = east;
            this.north = north;
            this.satelliteAtEpochMs = satelliteAtEpochMs;
        }
    }

    /** Envio genérico estruturado dos produtores da TV no celular. */
    static void sendEvent(Context context, Bundle bundle, Frame frame,
                          DoneCallback callback) {
        if (context == null || bundle == null) {
            if (callback != null) callback.onDone("error");
            return;
        }
        dispatch(context.getApplicationContext(), bundle, frame, callback);
    }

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

    /** Previsão completa com forecastJson, igual à TV (15 s). */
    static void sendForecast(Context context, String slotKey, String title,
                             DailyWeatherBrief.Forecast forecast, long now,
                             Frame frame, DoneCallback callback) {
        if (context == null || forecast == null) {
            if (callback != null) callback.onDone("error");
            return;
        }
        Bundle b = new Bundle();
        b.putString("eventId", "weather-brief-" + slotKey);
        b.putString("kind", "daily_weather");
        b.putString("category", "daily_weather");
        b.putString("title", title);
        b.putString("detail", forecast.summary);
        b.putString("infoKind", "daily_weather");
        b.putString("infoTitle", title);
        b.putString("infoDetail", forecast.detailText());
        b.putString("ticker", DailyWeatherBrief.sideColumnTicker(forecast));
        b.putString("source", "Open-Meteo");
        b.putString("issuer", "Open-Meteo");
        try {
            b.putString("forecastJson", DailyWeatherBrief.json(forecast));
        } catch (org.json.JSONException ignored) {
            // Sem JSON válido vai o texto fiel; nada inventado.
        }
        b.putString("displayMode", "L");
        if (now > 0) {
            b.putLong("issuedAtEpochMs", now);
            b.putLong("eventTimeEpochMs", now);
        }
        if (forecast.validUntil > 0) {
            b.putLong("validUntilEpochMs", forecast.validUntil);
            b.putLong("expiresAtEpochMs", forecast.validUntil);
        }
        b.putDouble("originLatitude", PhoneTvAlertsPolicy.LIBERDADE_LAT);
        b.putDouble("originLongitude", PhoneTvAlertsPolicy.LIBERDADE_LON);
        b.putLong("durationMs", PhoneTvAlertsPolicy.FORECAST_MS);
        dispatch(context.getApplicationContext(), b, frame, callback);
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

    private static void putFrameMeta(Bundle b, Frame frame) {
        b.putBoolean("framePresent", true);
        b.putBoolean("frameExpected", true);
        if (frame.atEpochMs > 0) {
            b.putLong("frameAtEpochMs", frame.atEpochMs);
        }
        putText(b, "frameSource", frame.source);
        putText(b, "frameScopeName", frame.scopeName);
        putText(b, "frameCredit", frame.credit);
        b.putDouble("frameScopeWest", frame.west);
        b.putDouble("frameScopeSouth", frame.south);
        b.putDouble("frameScopeEast", frame.east);
        b.putDouble("frameScopeNorth", frame.north);
        if (frame.satelliteAtEpochMs > 0) {
            b.putString("satelliteBase", "GOES-East ABI Band 13");
            b.putLong("satelliteAt", frame.satelliteAtEpochMs);
        }
    }

    private static void dispatch(Context appContext, Bundle eventBundle) {
        dispatch(appContext, eventBundle, null, null);
    }

    private static void dispatch(Context appContext, Bundle eventBundle,
                                 Frame frame, DoneCallback callback) {
        Intent intent = new Intent(ACTION);
        intent.setPackage(TARGET_PACKAGE);
        try {
            if (appContext.getPackageManager().resolveService(intent, 0) == null) {
                if (callback != null) callback.onDone("not_watching");
                return;
            }
        } catch (Throwable ignored) {
            if (callback != null) callback.onDone("error");
            return;
        }

        Handler mainHandler = new Handler(Looper.getMainLooper());
        ServiceConnection conn = new ServiceConnection() {
            private boolean closed;
            private boolean sent;
            private int capabilities;

            @Override
            public void onServiceConnected(ComponentName name, IBinder service) {
                Messenger remote = new Messenger(service);
                // replyTo de verdade: os acks voltam por aqui e a
                // ligação só fecha no ACK_DONE (fim do tempo
                // inteiro, duplicate, not_watching ou error).
                Messenger[] replyHolder = new Messenger[1];
                Messenger replyTo = new Messenger(new Handler(
                        Looper.getMainLooper(), message -> {
                            if (message.what == MSG_HELLO_ACK) {
                                capabilities = message.arg2;
                                sendShow(remote, replyHolder[0]);
                            } else if (message.what == MSG_ACK_DONE) {
                                String reason = message.getData() == null
                                        ? "" : message.getData()
                                        .getString("reason", "");
                                close();
                                if (callback != null) {
                                    callback.onDone(reason);
                                }
                            }
                            return true;
                        }));
                replyHolder[0] = replyTo;
                try {
                    Message hello = Message.obtain(null, MSG_HELLO, PROTOCOL_VERSION, 0);
                    hello.replyTo = replyTo;
                    remote.send(hello);
                    // Host antigo sem HELLO_ACK: mostra sem frame.
                    mainHandler.postDelayed(
                            () -> sendShow(remote, replyTo), 800L);
                } catch (RemoteException ignored) {
                    close();
                    if (callback != null) callback.onDone("error");
                    return;
                }
                // Teto de sanidade da ligação: fila serial longa
                // não segura o bind para sempre; o aviso continua
                // no host mesmo se a ligação fechar aqui.
                mainHandler.postDelayed(this::close, 30L * 60_000L);
            }

            private void sendShow(Messenger remote, Messenger replyTo) {
                if (sent || closed) return;
                sent = true;
                try {
                    if (frame != null) putFrameMeta(eventBundle, frame);
                    Message show = Message.obtain(null, MSG_SHOW_EVENT);
                    show.replyTo = replyTo;
                    show.setData(eventBundle);
                    remote.send(show);
                    // Frame só com capacidade anunciada; sem o bit,
                    // o evento vai sem imagem, nunca com caixa vazia.
                    if (frame != null && frame.jpeg != null
                            && frame.jpeg.length > 0
                            && frame.jpeg.length <= 262_144
                            && (capabilities & CAP_RADAR_FRAME) != 0) {
                        Bundle data = new Bundle(eventBundle);
                        data.putBoolean("framePresent", true);
                        data.putString("frameMime", "image/jpeg");
                        data.putInt("frameWidth", frame.width);
                        data.putInt("frameHeight", frame.height);
                        data.putByteArray("frameBytes", frame.jpeg);
                        Message eventFrame = Message.obtain(
                                null, MSG_EVENT_FRAME);
                        eventFrame.replyTo = replyTo;
                        eventFrame.setData(data);
                        remote.send(eventFrame);
                    }
                } catch (RemoteException ignored) {
                    close();
                    if (callback != null) callback.onDone("error");
                }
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
