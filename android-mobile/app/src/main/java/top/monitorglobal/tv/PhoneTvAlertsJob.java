package top.monitorglobal.tv;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Produtor no celular de todos os alertas que a TV produz, para
 * o Mosaico Mobile desenhar em L igual à TV, sem voz (ordem do
 * Helber em 2026-12-30: "Quero tudo, não precisa de voz").
 *
 * Mesmas fontes e regras da TV, reutilizando o núcleo
 * compartilhado: Defesa Civil/CAP nacional + INMET (validade
 * total até 6 h; subconjunto local até 1 h; municipal só onde
 * ele está), CGE São Paulo todos e só quando o estado muda,
 * tempestade/granizo da Liberdade com cooldowns da TV,
 * cotações dólar/Brent no minuto 15, resumo diário estruturado
 * depois da meia-noite, previsão completa com forecastJson nos
 * slots das 11h30/23h45, boletim horário e boletim de satélite
 * GOES com frame real. Cell broadcast entra pela captura que
 * já existe (AlertProbeDiagnostics) direto no Mosaico Mobile.
 *
 * Fila serial é do host; aqui cada produtor só marca dedupe,
 * slot ou dia depois do ACK_DONE de exibição confirmada, para
 * nada se perder nem repetir. Sem Mosaico Mobile assistindo, o
 * ACK volta not_watching e a próxima consulta tenta de novo.
 * O Android pode atrasar jobs em segundo plano; a cadência
 * alvo é a da TV (civil 60 s, CGE 3 min, tempestade 5 min).
 */
public final class PhoneTvAlertsJob extends JobService {
    private static final int PERIODIC_JOB = 271130;
    private static final int CHAIN_JOB = 271131;
    private static final String WORKER =
            "https://black-sky-9ba0.terrestre.workers.dev/";
    private static final Set<String> IN_FLIGHT =
            Collections.synchronizedSet(new HashSet<>());
    private ExecutorService executor;
    private MosaicoMobileSinkClient.Frame cachedFrame;
    private boolean frameTried;

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("phone-tv-alerts", MODE_PRIVATE);
    }

    static void sync(Context context) {
        JobScheduler scheduler =
                context.getSystemService(JobScheduler.class);
        if (scheduler == null) return;
        if (scheduler.getPendingJob(PERIODIC_JOB) == null) {
            scheduler.schedule(new JobInfo.Builder(PERIODIC_JOB,
                    new ComponentName(context, PhoneTvAlertsJob.class))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(15 * 60_000L, 5 * 60_000L)
                    .setPersisted(false).build());
        }
        scheduleChain(context, 1_000L);
    }

    private static void scheduleChain(Context context, long delayMs) {
        JobScheduler scheduler =
                context.getSystemService(JobScheduler.class);
        if (scheduler == null
                || scheduler.getPendingJob(CHAIN_JOB) != null) return;
        scheduler.schedule(new JobInfo.Builder(CHAIN_JOB,
                new ComponentName(context, PhoneTvAlertsJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setMinimumLatency(Math.max(0L, delayMs))
                .setPersisted(false).build());
    }

    @Override public boolean onStartJob(JobParameters params) {
        ExecutorService work = Executors.newSingleThreadExecutor();
        executor = work;
        work.execute(() -> {
            try {
                runAll();
            } catch (Exception ignored) {
                // Fonte falhando nunca vira estado inventado;
                // a próxima consulta tenta de novo.
            } finally {
                if (!Thread.currentThread().isInterrupted()) {
                    jobFinished(params, false);
                    scheduleChain(this, 60_000L);
                }
                work.shutdown();
            }
        });
        return true;
    }

    @Override public boolean onStopJob(JobParameters params) {
        if (executor != null) executor.shutdownNow();
        return true;
    }

    private void runAll() {
        long now = System.currentTimeMillis();
        civil(now);
        cge(now);
        storm(now);
        market(now);
        summary(now);
        forecast(now);
        weatherHourly(now);
    }

    // ---------- utilidades ----------

    private String httpText(String url, int limit) throws IOException {
        HttpURLConnection c =
                (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8_000);
        c.setReadTimeout(15_000);
        c.setInstanceFollowRedirects(false);
        c.setRequestProperty("Accept", "application/json");
        c.setRequestProperty("User-Agent", "MonitorGlobalMobile");
        try {
            if (c.getResponseCode() != 200) {
                throw new IOException("HTTP " + c.getResponseCode());
            }
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    if (bytes.size() + read > limit) {
                        throw new IOException("Resposta grande demais");
                    }
                    bytes.write(buffer, 0, read);
                }
                return bytes.toString(StandardCharsets.UTF_8.name());
            }
        } finally {
            c.disconnect();
        }
    }

    private byte[] httpBytes(String url, int limit) throws IOException {
        HttpURLConnection c =
                (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8_000);
        c.setReadTimeout(15_000);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", "MonitorGlobalMobile");
        try {
            if (c.getResponseCode() != 200) {
                throw new IOException("HTTP " + c.getResponseCode());
            }
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    if (bytes.size() + read > limit) {
                        throw new IOException("Resposta grande demais");
                    }
                    bytes.write(buffer, 0, read);
                }
                return bytes.toByteArray();
            }
        } finally {
            c.disconnect();
        }
    }

    private Bundle base(String eventId, String category, String title,
                        String detail, String severity, long durationMs,
                        long now) {
        Bundle b = new Bundle();
        b.putString("eventId", eventId);
        b.putString("category", category);
        b.putString("title", title);
        b.putString("detail", detail == null ? "" : detail);
        b.putString("severity", severity == null ? "" : severity);
        b.putString("displayMode", "L");
        b.putLong("durationMs", durationMs);
        b.putLong("issuedAtEpochMs", now);
        b.putLong("eventTimeEpochMs", now);
        // Sem expiresAtEpochMs genérico: validade é do dado, não
        // do tempo de tela. Nascer vencendo em durationMs matava
        // o aviso esperando na fila serial do host (nada se
        // perde na fila, igual à TV); quem tem validade real
        // grava a dele (civil, previsão, temperatura, satélite).
        return b;
    }

    private void send(String flightKey, Bundle bundle,
                      MosaicoMobileSinkClient.Frame frame,
                      Runnable onConfirmed) {
        if (!IN_FLIGHT.add(flightKey)) return;
        MosaicoMobileSinkClient.sendEvent(this, bundle, frame, reason -> {
            IN_FLIGHT.remove(flightKey);
            if (PhoneTvAlertsPolicy.ackConfirmed(reason)
                    && onConfirmed != null) {
                onConfirmed.run();
            }
        });
    }

    // ---------- frame de satélite GOES real ----------

    private MosaicoMobileSinkClient.Frame satelliteFrame(long now) {
        if (frameTried) return cachedFrame;
        frameTried = true;
        try {
            SharedPreferences p = prefs(this);
            long cachedAt = p.getLong("satFrameAt", 0);
            String xml = httpText(InfraredPlan.domains(now), 131_072);
            List<Long> frames = InfraredPlan.frames(xml, now);
            if (frames.isEmpty()) return null;
            long at = frames.get(frames.size() - 1);
            if (now - at > InfraredPlan.MAX_AGE) return null;
            InfraredPlan.Scope scope = InfraredPlan.SOUTHEAST;
            byte[] png = httpBytes(InfraredPlan.image(scope, at),
                    4 * 1024 * 1024);
            Bitmap bitmap = BitmapFactory.decodeByteArray(png, 0, png.length);
            if (bitmap == null) return null;
            int width = Math.min(512, bitmap.getWidth());
            int height = Math.max(1,
                    bitmap.getHeight() * width / bitmap.getWidth());
            Bitmap scaled = Bitmap.createScaledBitmap(
                    bitmap, width, height, true);
            byte[] jpeg = null;
            for (int quality : new int[]{80, 70, 60, 45}) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, out);
                jpeg = out.toByteArray();
                if (jpeg.length <= 262_144) break;
            }
            if (jpeg == null || jpeg.length > 262_144) return null;
            p.edit().putLong("satFrameAt", at).apply();
            cachedFrame = new MosaicoMobileSinkClient.Frame(
                    jpeg, width, height,
                    at, "NASA", scope.name,
                    "GOES-East ABI Band 13 · NASA GIBS · "
                            + InfraredPlan.timing(at, now),
                    scope.west, scope.south, scope.east, scope.north, at);
            return cachedFrame;
        } catch (Exception unavailable) {
            // Sem frame real, o evento vai sem imagem: ausência
            // honesta, nunca caixa vazia nem horário inventado.
            return null;
        }
    }

    // ---------- 1. Defesa Civil / CAP nacional + INMET ----------

    private static final class CivilNotice {
        final String id, issuer, message, area, severity, instructions;
        final List<String> municipalities;
        final long sent, expires;
        final boolean national;

        CivilNotice(String id, String issuer, String message, String area,
                    String severity, String instructions,
                    List<String> municipalities, long sent, long expires,
                    boolean national) {
            this.id = id;
            this.issuer = issuer;
            this.message = message;
            this.area = area;
            this.severity = severity;
            this.instructions = instructions;
            this.municipalities = municipalities;
            this.sent = sent;
            this.expires = expires;
            this.national = national;
        }
    }

    private void civil(long now) {
        List<CivilNotice> notices = new ArrayList<>();
        try {
            DefesaCivilBr national = DefesaCivilBr.read();
            for (DefesaCivilBr.Notice n : national.alerts) {
                notices.add(new CivilNotice(n.id, n.issuer, n.message,
                        n.area, n.severity, n.safetyInstructions,
                        n.municipalities, n.sent, n.expires, true));
            }
        } catch (Exception ignored) {
            // Uma fonte falhando, a outra continua valendo.
        }
        PhoneLocalWeather.City manual = PhoneLocalWeather.restore(
                PhoneGpsLocation.prefs(this).getString("homeCity", ""));
        PhoneLocalWeather.City home =
                PhoneGpsLocation.effectiveCity(this, manual);
        if ("3550308".equals(home.id)) {
            try {
                DefesaCivilSp local = DefesaCivilSp.read();
                for (DefesaCivilSp.Notice n : local.notices) {
                    notices.add(new CivilNotice(n.id, n.issuer, n.message,
                            n.area, n.severity, n.safetyInstructions,
                            n.municipalities, n.sent, n.expires, false));
                }
            } catch (Exception ignored) {
            }
        }
        SharedPreferences p = prefs(this);
        Set<String> shown = new HashSet<>(
                p.getStringSet("civilShown", Collections.emptySet()));
        Set<String> seenThisRun = new HashSet<>();
        notices.sort((a, b) -> Long.compare(a.sent, b.sent));
        for (CivilNotice n : notices) {
            String key = PhoneTvAlertsPolicy.civilKey(
                    n.issuer, n.id, n.sent, n.expires);
            if (shown.contains(key) || !seenThisRun.add(key)) continue;
            if (!PhoneTvAlertsPolicy.civilEligible(
                    n.sent, n.expires, n.area, n.national, now)) continue;
            // Municipal só onde ele está; estadual/nacional/INMET
            // entram para o Brasil inteiro, como na TV.
            boolean municipal = n.issuer != null
                    && n.issuer.toLowerCase(Locale.ROOT)
                    .contains("municipal");
            if (municipal && !PhoneLocalWeather.includesCity(n.area, home)
                    && !n.municipalities.contains(home.name)) {
                continue;
            }
            long duration = PhoneTvAlertsPolicy.civilDuration(
                    n.expires, now);
            Bundle b = base("civil_defense:" + n.id + ":" + n.sent,
                    "civil_defense",
                    PhoneTvAlertsPolicy.civilTitle(n.severity),
                    n.message + " · " + n.area + " · " + n.issuer,
                    n.severity, duration, now);
            b.putString("issuer", n.issuer);
            b.putString("source", n.issuer);
            b.putString("message", n.message);
            b.putString("area", n.area);
            if (n.instructions != null && !n.instructions.isEmpty()) {
                b.putString("safetyInstructions", n.instructions);
            }
            if (n.municipalities != null && !n.municipalities.isEmpty()) {
                b.putStringArrayList("municipalities",
                        new ArrayList<>(n.municipalities));
            }
            b.putLong("issuedAtEpochMs", n.sent);
            b.putLong("eventTimeEpochMs", n.sent);
            b.putLong("civilExpiresEpochMs", n.expires);
            b.putLong("validUntilEpochMs", n.expires);
            b.putLong("expiresAtEpochMs", n.expires);
            b.putBoolean("fromPhone", false);
            b.putString("ticker", n.issuer + " · " + n.area
                    + " · " + n.message);
            send("civil:" + key, b, satelliteFrame(now), () -> {
                Set<String> updated = new HashSet<>(prefs(this)
                        .getStringSet("civilShown",
                                Collections.emptySet()));
                long cutoff = System.currentTimeMillis()
                        - 7L * 24 * 3600_000L;
                updated.removeIf(item -> {
                    int at = item.lastIndexOf('@');
                    try {
                        return at > 0 && Long.parseLong(
                                item.substring(at + 1)) < cutoff;
                    } catch (NumberFormatException e) {
                        return true;
                    }
                });
                updated.add(key);
                prefs(this).edit()
                        .putStringSet("civilShown", updated).apply();
            });
        }
    }

    /** Cell broadcast capturado: mesmo L, 20 s, uma vez só. */
    static void sendCellBroadcast(Context context, String text,
                                  String severity, long observedAt) {
        if (context == null || text == null || text.isEmpty()) return;
        long now = System.currentTimeMillis();
        String fingerprint = PhoneCivilRelayPolicy.fingerprint(text);
        SharedPreferences p = prefs(context);
        if (fingerprint.equals(p.getString("cellShownFp", ""))
                && now - p.getLong("cellShownAt", 0) < 6 * 3600_000L) {
            return;
        }
        Bundle b = new Bundle();
        b.putString("eventId", "civil_phone:fp:" + fingerprint);
        b.putString("category", "civil_phone");
        b.putString("title", PhoneTvAlertsPolicy.civilTitle(severity));
        b.putString("detail", text);
        b.putString("severity", severity);
        b.putString("displayMode", "L");
        b.putLong("durationMs", PhoneTvAlertsPolicy.CELL_MS);
        b.putString("issuer", "Defesa Civil · cell broadcast");
        b.putString("source", "Defesa Civil · cell broadcast");
        b.putString("message", text);
        b.putBoolean("fromPhone", true);
        b.putLong("issuedAtEpochMs", observedAt > 0 ? observedAt : now);
        b.putLong("eventTimeEpochMs", observedAt > 0 ? observedAt : now);
        // Sem validade inventada: cell severo/extremo sempre
        // aparece uma vez só, mesmo esperando na fila serial.
        b.putString("ticker", text);
        if (!IN_FLIGHT.add("cell:" + fingerprint)) return;
        MosaicoMobileSinkClient.sendEvent(
                context.getApplicationContext(), b, null, reason -> {
                    IN_FLIGHT.remove("cell:" + fingerprint);
                    if (PhoneTvAlertsPolicy.ackConfirmed(reason)) {
                        prefs(context).edit()
                                .putString("cellShownFp", fingerprint)
                                .putLong("cellShownAt",
                                        System.currentTimeMillis())
                                .apply();
                    }
                });
    }

    // ---------- 2. CGE São Paulo, todos, só quando muda ----------

    private void cge(long now) {
        SharedPreferences p = prefs(this);
        if (now - p.getLong("cgeCheckedAt", 0) < 3 * 60_000L) return;
        p.edit().putLong("cgeCheckedAt", now).apply();
        JSONObject data;
        try {
            data = new JSONObject(
                    httpText(WORKER + "cge-bulletins", 200_000));
        } catch (Exception unavailable) {
            p.edit().putString("cgeStatus",
                    "CGE: estados indisponíveis nesta consulta. "
                            + "Isso não confirma ausência de risco.")
                    .apply();
            return;
        }
        if (!data.optBoolean("ok")) return;
        String key = data.optString("stateKey", "");
        JSONArray states = data.optJSONArray("states");
        if (states == null || key.isEmpty()) return;
        String previous = p.getString("cgeStateKey", null);
        if (key.equals(previous)) return;
        if (previous == null
                && !PhoneTvAlertsPolicy.cgeAnyAbove(states)) {
            p.edit().putString("cgeStateKey", key).apply();
            return;
        }
        String title = PhoneTvAlertsPolicy.cgeTitle(states);
        String detail = PhoneTvAlertsPolicy.cgeDetail(states);
        Bundle b = base("cge:" + key.hashCode(), "cge", title, detail,
                "", PhoneTvAlertsPolicy.CGE_MS, now);
        b.putString("infoKind", "cge");
        b.putString("infoTitle", title);
        b.putString("infoDetail", detail);
        b.putString("source", "CGE · Prefeitura de São Paulo");
        b.putString("issuer", "CGE · Prefeitura de São Paulo");
        // CGE não publica expiração: validade ausente de propósito.
        b.putLong("validUntilEpochMs", 0L);
        String json = PhoneTvAlertsPolicy.cgeJson(
                title, states, data.optLong("consultedAt", 0));
        if (!json.isEmpty()) b.putString("cgeJson", json);
        b.putString("ticker", detail.replace('\n', ' '));
        send("cge:" + key, b, satelliteFrame(now), () ->
                prefs(this).edit().putString("cgeStateKey", key).apply());
    }

    // ---------- 3. Tempestade / granizo da Liberdade ----------

    private void storm(long now) {
        SharedPreferences p = prefs(this);
        if (now - p.getLong("stormScanAt", 0) < 5 * 60_000L) return;
        p.edit().putLong("stormScanAt", now).apply();
        long lastGlobal = p.getLong("stormNoticeAt", 0);
        if (!PhoneTvAlertsPolicy.stormCanNotify(now, lastGlobal, 0)) return;
        // Observação primeiro: METAR e raios GOES-19 GLM.
        if (stormObservation(now, p, lastGlobal)) return;
        // Depois modelo: granizo possível e potencial severo.
        stormModel(now, p);
    }

    private boolean stormObservation(long now, SharedPreferences p,
                                     long lastGlobal) {
        String bestKind = null, bestStation = "";
        long bestEnd = 0;
        int bestCount = 0, bestRank = -1;
        double bestLat = 0, bestLon = 0;
        try {
            JSONArray rows = new JSONArray(httpText(
                    "https://aviationweather.gov/api/data/metar"
                            + "?bbox=-35,-75,6,-28&format=json", 300_000));
            java.util.Map<String, JSONObject> byStation =
                    new java.util.TreeMap<>();
            for (int i = 0; i < rows.length() && i < 600; i++) {
                JSONObject row = rows.optJSONObject(i);
                if (row == null) continue;
                String station = row.optString("icaoId");
                if (!station.matches("S[BDNSW][A-Z]{2}")) continue;
                long seconds = row.optLong("obsTime", 0);
                if (seconds < now / 1000 - 3600
                        || seconds > now / 1000) continue;
                JSONObject previous = byStation.get(station);
                if (previous != null
                        && previous.optLong("obsTime", 0) > seconds) {
                    continue;
                }
                byStation.put(station, row);
            }
            for (JSONObject row : byStation.values()) {
                String kind = PhoneTvAlertsPolicy.metarPhenomenon(
                        row.optString("wxString"));
                if (kind == null) continue;
                double lat = row.optDouble("lat"), lon = row.optDouble("lon");
                if (!PhoneTvAlertsPolicy.inLiberdade(lat, lon)) continue;
                long end = row.optLong("obsTime", 0) * 1000L;
                int rank = PhoneTvAlertsPolicy.phenomenonRank(kind);
                if (rank > bestRank) {
                    bestRank = rank;
                    bestKind = kind;
                    bestStation = row.optString("icaoId");
                    bestEnd = end;
                    bestLat = lat;
                    bestLon = lon;
                    bestCount = 0;
                }
            }
        } catch (Exception ignored) {
        }
        try {
            JSONObject root = new JSONObject(httpText(
                    "https://raw.githubusercontent.com/helbermoura2/"
                            + "Monitor-Global/main/data/"
                            + "goes-19-lightning.json", 900_000));
            long start = root.optLong("start", 0);
            long end = root.optLong("end", 0);
            JSONArray cells = root.optJSONArray("cells");
            boolean valid = root.optInt("version") == 1
                    && "NOAA GOES-19 GLM".equals(root.optString("source"))
                    && root.optDouble("resolution") == .25
                    && root.optInt("expected") == 45
                    && root.optInt("files") >= 38
                    && root.optInt("files") <= 45
                    && start > 0 && end <= now
                    && now - end <= 35 * 60_000L
                    && end - start >= 11 * 60_000L
                    && end - start <= 16 * 60_000L
                    && cells != null && cells.length() <= 8000;
            if (valid && bestRank < 0) {
                for (int i = 0; i < cells.length(); i++) {
                    JSONArray cell = cells.optJSONArray(i);
                    if (cell == null || cell.length() != 3) continue;
                    double lon = cell.optDouble(0), lat = cell.optDouble(1);
                    int count = cell.optInt(2, 0);
                    if (count <= 0
                            || !PhoneTvAlertsPolicy.inLiberdade(lat, lon)) {
                        continue;
                    }
                    if (count > bestCount) {
                        bestCount = count;
                        bestKind = "lightning";
                        bestEnd = end;
                        bestLat = lat;
                        bestLon = lon;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        if (bestKind == null) return false;
        String uf = "SP";
        long previous = p.getLong("stormObservationAt:" + uf, 0);
        if (bestEnd <= p.getLong("stormObservationAtSource:" + uf, 0)
                || !PhoneTvAlertsPolicy.stormCanNotify(
                now, lastGlobal, previous)) {
            return false;
        }
        String title = PhoneTvAlertsPolicy.phenomenonTitle(bestKind);
        String detail = title + " · Liberdade · São Paulo – SP"
                + (bestStation.isEmpty() ? "" : " · estação " + bestStation)
                + (bestCount > 0 ? " · " + bestCount + " detecções" : "");
        Bundle b = base("storm_observation:" + bestKind + ":" + bestEnd,
                "storm_observation", title, detail, bestKind,
                PhoneTvAlertsPolicy.STORM_MS, now);
        putStormFields(b, "observation", title, uf, bestStation, "",
                bestLat, bestLon, bestEnd, bestCount,
                "lightning".equals(bestKind),
                "hail".equals(bestKind));
        final long endFinal = bestEnd;
        send("storm-obs:" + bestKind + ":" + bestEnd, b,
                satelliteFrame(now), () -> {
                    long at = System.currentTimeMillis();
                    prefs(this).edit()
                            .putLong("stormNoticeAt", at)
                            .putLong("stormObservationAt:" + uf, at)
                            .putLong("stormObservationAtSource:" + uf,
                                    endFinal)
                            .apply();
                });
        return true;
    }

    private void stormModel(long now, SharedPreferences p) {
        JSONObject root;
        try {
            root = new JSONObject(httpText(
                    WORKER + "national-weather-monitor", 200_000));
        } catch (Exception unavailable) {
            return;
        }
        if (!"national-meteo-v1".equals(root.optString("policy"))) return;
        JSONObject forecast = root.optJSONObject("forecast");
        if (forecast == null
                || "unavailable".equals(forecast.optString("status"))) {
            return;
        }
        long at = forecast.optLong("at", 0);
        JSONArray samples = forecast.optJSONArray("samples");
        if (at <= 0 || at > now + 60_000L || now - at > 4 * 3600_000L
                || samples == null || samples.length() > 200) return;
        // Granizo possível do modelo, janela de ±1 h, Liberdade.
        long hailAt = 0;
        String hailModels = "";
        double hailLat = 0, hailLon = 0;
        long potentialAt = 0;
        String potentialModels = "";
        double potLat = 0, potLon = 0;
        for (int i = 0; i < samples.length(); i++) {
            JSONObject sample = samples.optJSONObject(i);
            if (sample == null) continue;
            double lat = sample.optDouble("lat", Double.NaN);
            double lon = sample.optDouble("lon", Double.NaN);
            if (!PhoneTvAlertsPolicy.inLiberdade(lat, lon)) continue;
            JSONArray signals = sample.optJSONArray("signals");
            for (int j = 0; signals != null && j < signals.length(); j++) {
                JSONObject signal = signals.optJSONObject(j);
                if (signal == null) continue;
                long time = signal.optLong("at", 0);
                int code = signal.optInt("code", -1);
                if ((code == 96 || code == 99)
                        && time > now - 3600_000L
                        && time <= now + 3600_000L
                        && (hailAt == 0 || time < hailAt)) {
                    hailAt = time;
                    hailLat = lat;
                    hailLon = lon;
                    hailModels = modelNames(
                            signal.optJSONArray("hailModels"));
                }
            }
            JSONArray periods = sample.optJSONArray("potential");
            for (int j = 0; periods != null
                    && j < Math.min(6, periods.length()); j++) {
                JSONObject period = periods.optJSONObject(j);
                if (period == null) continue;
                long time = period.optLong("at", 0);
                if (time <= now - 3600_000L
                        || time > now + 3600_000L) continue;
                JSONArray profiles = period.optJSONArray("profiles");
                JSONArray models = new JSONArray();
                for (int k = 0; profiles != null
                        && k < Math.min(2, profiles.length()); k++) {
                    JSONObject profile = profiles.optJSONObject(k);
                    if (profile == null) continue;
                    String model = profile.optString("model");
                    if (!"icon_seamless".equals(model)
                            && !"ncep_gfs_seamless".equals(model)) continue;
                    double cape = profile.optDouble("cape");
                    double shear = profile.optDouble("shear850500");
                    if (Double.isFinite(cape) && cape >= 1000
                            && Double.isFinite(shear) && shear >= 15) {
                        models.put(model);
                    }
                }
                if (models.length() > 0
                        && (potentialAt == 0 || time < potentialAt)) {
                    potentialAt = time;
                    potLat = lat;
                    potLon = lon;
                    potentialModels = modelNames(models);
                }
            }
        }
        String uf = "SP";
        if (hailAt > 0 && PhoneTvAlertsPolicy.stormCanNotify(now, 0,
                p.getLong("stormHailForecastAt:" + uf, 0))) {
            String title = "POSSIBILIDADE DE GRANIZO";
            String detail = title + " · Liberdade · São Paulo – SP"
                    + " · modelo " + hailModels + " · "
                    + WeatherForecast.time(hailAt);
            Bundle b = base("storm_hail:" + uf + "-" + hailAt,
                    "storm_hail", title, detail, "hail",
                    PhoneTvAlertsPolicy.STORM_MS, now);
            putStormFields(b, "forecast", title, uf, "", hailModels,
                    hailLat, hailLon, hailAt, 0, false, true);
            send("storm-hail:" + hailAt, b, satelliteFrame(now), () -> {
                long shownAt = System.currentTimeMillis();
                prefs(this).edit()
                        .putLong("stormNoticeAt", shownAt)
                        .putLong("stormHailForecastAt:" + uf, shownAt)
                        .apply();
            });
            return;
        }
        if (potentialAt > 0 && PhoneTvAlertsPolicy.stormCanNotify(now, 0,
                p.getLong("stormPotentialAt:" + uf, 0))) {
            String title = "STORM TRACKER · POTENCIAL SEVERO";
            String detail = "POTENCIAL SEVERO · MODELO " + potentialModels
                    + " · " + WeatherForecast.time(potentialAt)
                    + " · Liberdade · São Paulo – SP";
            Bundle b = base("storm_potential:" + uf + "-" + potentialAt,
                    "storm_potential", title, detail, "severe_potential",
                    PhoneTvAlertsPolicy.STORM_MS, now);
            putStormFields(b, "forecast", title, uf, "",
                    potentialModels, potLat, potLon, potentialAt, 0,
                    false, false);
            b.putString("stormSeverePotential", detail);
            send("storm-potential:" + potentialAt, b,
                    satelliteFrame(now), () -> {
                        long shownAt = System.currentTimeMillis();
                        prefs(this).edit()
                                .putLong("stormNoticeAt", shownAt)
                                .putLong("stormPotentialAt:" + uf, shownAt)
                                .apply();
                    });
        }
    }

    private static String modelNames(JSONArray models) {
        boolean icon = false, gfs = false;
        for (int i = 0; models != null && i < models.length(); i++) {
            icon |= "icon_seamless".equals(models.optString(i));
            gfs |= "ncep_gfs_seamless".equals(models.optString(i));
        }
        return icon && gfs ? "ICON + GFS" : icon ? "ICON"
                : gfs ? "GFS" : "Open-Meteo";
    }

    private void putStormFields(Bundle b, String mode, String title,
                                String uf, String station, String models,
                                double lat, double lon, long endAt,
                                int count, boolean lightning,
                                boolean hailSignal) {
        b.putString("stormMode", mode);
        b.putString("stormTitle", title);
        b.putString("stormStateUf", uf);
        if (station != null && !station.isEmpty()) {
            b.putString("stormStation", station);
        }
        if (models != null && !models.isEmpty()) {
            b.putString("stormModels", models);
        }
        b.putString("stormPlace", "Liberdade · São Paulo – SP");
        b.putDouble("originLatitude", lat);
        b.putDouble("originLongitude", lon);
        if (endAt > 0) {
            b.putLong("stormEndEpochMs", endAt);
            b.putLong("validUntilEpochMs", endAt);
        }
        b.putInt("stormCount", count);
        b.putBoolean("stormLightning", lightning);
        b.putBoolean("stormHailSignal", hailSignal);
        b.putBoolean("stormRadarPresent", false);
        b.putString("source", "observation".equals(mode)
                ? "METAR · GOES-19 GLM" : "Open-Meteo ICON/GFS");
        b.putString("issuer", b.getString("source"));
        b.putString("ticker", b.getString("detail"));
    }

    // ---------- 4. Cotações dólar / Brent, minuto 15 ----------

    private void market(long now) {
        SharedPreferences p = prefs(this);
        long slot = BrentQuote.slot(now);
        if (now < slot || now >= slot + 45 * 60_000L) return;
        if (p.getLong("marketShownSlot", 0) == slot) return;
        boolean brentOpen = BrentQuote.marketOpen(now);
        boolean forexOpen = MarketState.forexRegular(now).value
                == MarketState.OPEN;
        if (!brentOpen && !forexOpen) return;
        BrentQuote brent = null;
        if (brentOpen) {
            try {
                brent = BrentQuote.parse(
                        new JSONObject(httpText(WORKER + "tv-brent",
                                180_000)), now);
            } catch (Exception ignored) {
            }
            if (brent == null) {
                for (String host : new String[]{
                        "query1.finance.yahoo.com",
                        "query2.finance.yahoo.com"}) {
                    try {
                        JSONObject raw = new JSONObject(httpText(
                                "https://" + host
                                        + "/v8/finance/chart/BZ=F"
                                        + "?interval=1m&range=1d", 180_000));
                        JSONObject adapted =
                                BrentQuote.adaptYahooChart(raw, now);
                        if (adapted != null) {
                            brent = BrentQuote.parse(adapted, now);
                        }
                        if (brent != null) break;
                    } catch (Exception ignored) {
                    }
                }
            }
        }
        DollarQuote dollar = null;
        if (forexOpen) {
            for (String host : new String[]{"query1.finance.yahoo.com",
                    "query2.finance.yahoo.com"}) {
                try {
                    dollar = DollarQuote.fromYahoo(new JSONObject(httpText(
                            "https://" + host
                                    + "/v8/finance/chart/BRL=X"
                                    + "?interval=1m&range=1d", 180_000)),
                            now);
                    if (dollar != null) break;
                } catch (Exception ignored) {
                }
            }
        }
        // Última conhecida real rotulada fechada, nunca preço vivo
        // inventado; painel nunca fica com um só sem explicação.
        boolean dollarClosed = false, brentClosed = false;
        if (dollar == null) {
            double price = Double.longBitsToDouble(
                    p.getLong("lastDollarPrice", 0));
            long at = p.getLong("lastDollarAt", 0);
            if (price >= 1 && price <= 15 && at > 0
                    && now - at <= 7L * 24 * 3600_000L) {
                dollar = new DollarQuote(price, null, null, at,
                        "Yahoo Finance");
                dollarClosed = true;
            }
        } else {
            p.edit().putLong("lastDollarPrice",
                            Double.doubleToLongBits(dollar.price))
                    .putLong("lastDollarAt", dollar.at).apply();
        }
        if (brent == null) {
            double price = Double.longBitsToDouble(
                    p.getLong("lastBrentPrice", 0));
            long at = p.getLong("lastBrentAt", 0);
            if (price >= 5 && price <= 400 && at > 0
                    && now - at <= 7L * 24 * 3600_000L) {
                brent = new BrentQuote(price, null, null, null, at,
                        "Yahoo Finance");
                brentClosed = true;
            }
        } else {
            p.edit().putLong("lastBrentPrice",
                            Double.doubleToLongBits(brent.price))
                    .putLong("lastBrentAt", brent.at).apply();
        }
        if (dollar == null && brent == null) return;
        ArrayList<String> labels = new ArrayList<>();
        ArrayList<String> values = new ArrayList<>();
        ArrayList<String> changes = new ArrayList<>();
        ArrayList<String> series = new ArrayList<>();
        if (dollar != null) {
            labels.add(dollarClosed ? "DÓLAR · FECHADO" : "DÓLAR USD/BRL");
            values.add(String.format(
                    Locale.forLanguageTag("pt-BR"), "R$ %.4f", dollar.price));
            changes.add(PhoneTvAlertsPolicy.marketChange(dollar.percent));
            series.add(PhoneTvAlertsPolicy.marketSeries(dollar.series));
        }
        if (brent != null) {
            labels.add(brentClosed ? "BRENT · FECHADO" : "BRENT");
            values.add(String.format(
                    Locale.forLanguageTag("pt-BR"), "US$ %.2f", brent.price));
            changes.add(PhoneTvAlertsPolicy.marketChange(brent.percent));
            series.add(PhoneTvAlertsPolicy.marketSeries(brent.series));
        }
        long asOf = Math.max(dollar == null ? 0 : dollar.at,
                brent == null ? 0 : brent.at);
        Bundle b = base("market:" + slot, "market", "COTAÇÕES", "", "",
                PhoneTvAlertsPolicy.MARKET_MS, now);
        b.putStringArrayList("marketLabels", labels);
        b.putStringArrayList("marketValues", values);
        b.putStringArrayList("marketChanges", changes);
        b.putStringArrayList("marketSeries", series);
        b.putLong("marketAsOf", asOf);
        b.putString("marketSource", "Yahoo Finance");
        b.putString("marketContext",
                MarketState.brazilDollarContext(now));
        b.putString("source", "Yahoo Finance");
        b.putString("issuer", "Yahoo Finance");
        b.putLong("issuedAtEpochMs", asOf);
        b.putLong("validUntilEpochMs", asOf);
        b.putString("ticker", MarketState.brazilDollarContext(now));
        send("market:" + slot, b, null, () ->
                prefs(this).edit().putLong("marketShownSlot", slot)
                        .apply());
    }

    // ---------- 5. Resumo diário estruturado ----------

    private void summary(long now) {
        SharedPreferences p = prefs(this);
        String yesterday = Instant.ofEpochMilli(now)
                .atZone(WeatherForecast.ZONE).toLocalDate()
                .minusDays(1).toString();
        if (yesterday.equals(p.getString("summaryDeliveredDay", ""))) {
            return;
        }
        if (now - p.getLong("summaryCheckedAt", 0) < 5 * 60_000L) return;
        p.edit().putLong("summaryCheckedAt", now).apply();
        JSONObject data;
        try {
            PhoneRepository.Response response =
                    new PhoneRepository.HttpTransport().get(
                            PhoneRepository.DAILY, "",
                            PhoneRepository.FEED_LIMIT);
            if (response.status != 200) return;
            data = new JSONObject(response.body);
        } catch (Exception unavailable) {
            return;
        }
        if (!"tv-alerts-v1".equals(data.optString("version"))
                || !"completed".equals(data.optString("view"))
                || !data.optBoolean("complete")
                || !yesterday.equals(data.optString("day"))) return;
        JSONObject sources = data.optJSONObject("sources");
        if (sources == null || !sources.optBoolean("earthquake")) return;
        JSONArray list = data.optJSONArray("alerts");
        if (list == null || list.length() > 5) return;
        if (list.length() == 0) {
            // Dia sem sismo nos catálogos: entregue sem tarja vazia.
            p.edit().putString("summaryDeliveredDay", yesterday).apply();
            return;
        }
        JSONArray alertsJson = new JSONArray();
        try {
            for (int i = 0; i < list.length(); i++) {
                Alert a = AlertCodec.read(list.getJSONObject(i));
                if (!"earthquake".equals(a.kind)) return;
                alertsJson.put(AlertCodec.write(a));
            }
        } catch (Exception invalid) {
            return;
        }
        String alertsText = alertsJson.toString();
        if (alertsText.length() > 24_000) return;
        long duration = BannerTimeline.summaryTotalDuration(
                list.length(), true);
        String dayLabel = yesterday.substring(8, 10)
                + "/" + yesterday.substring(5, 7);
        Bundle b = base("summary:" + yesterday, "summary",
                "Resumo · " + dayLabel,
                list.length() + " sismos · maiores magnitudes do dia",
                "", duration, now);
        b.putString("summaryDay", yesterday);
        b.putBoolean("summaryComplete", true);
        b.putBoolean("replay", false);
        b.putString("summaryAlertsJson", alertsText);
        try {
            JSONObject totalsJson = data.optJSONObject("dailyTotals");
            if (totalsJson != null) {
                DailySeismicTotals totals =
                        DailySeismicTotals.read(totalsJson, yesterday);
                if (totals != null) {
                    String text = totalsJson.toString();
                    if (text.length() <= 2_000) {
                        b.putString("summaryTotalsJson", text);
                    }
                }
            }
        } catch (Exception ignored) {
            // Totais parciais/inválidos nunca viram definitivos.
        }
        b.putString("source", "USGS · EMSC · GEOFON");
        b.putString("issuer", "USGS · EMSC · GEOFON");
        send("summary:" + yesterday, b, null, () ->
                prefs(this).edit()
                        .putString("summaryDeliveredDay", yesterday)
                        .apply());
    }

    // ---------- 6. Previsão completa com forecastJson ----------

    private void forecast(long now) {
        DailyWeatherBrief.Slot slot = DailyWeatherBrief.due(now);
        if (slot == null) return;
        SharedPreferences p = prefs(this);
        if (slot.key().equals(p.getString("forecastShownSlot", ""))) {
            return;
        }
        if (now - p.getLong("forecastCheckedAt", 0) < 4 * 60_000L) return;
        if (!IN_FLIGHT.add("forecast:" + slot.key())) return;
        p.edit().putLong("forecastCheckedAt", now).apply();
        try {
            DailyWeatherBrief.Forecast forecast =
                    DailyWeatherBrief.readForecast(slot, now);
            MosaicoMobileSinkClient.sendForecast(this, slot.key(),
                    slot.title(), forecast, now, satelliteFrame(now),
                    reason -> {
                        IN_FLIGHT.remove("forecast:" + slot.key());
                        if (PhoneTvAlertsPolicy.ackConfirmed(reason)) {
                            prefs(this).edit().putString(
                                    "forecastShownSlot", slot.key())
                                    .apply();
                        }
                    });
        } catch (Exception unavailable) {
            IN_FLIGHT.remove("forecast:" + slot.key());
            // Nova tentativa dentro do slot, sem inventar previsão.
        }
    }

    // ---------- 7. Boletim horário + satélite ----------

    private void weatherHourly(long now) {
        SharedPreferences p = prefs(this);
        long slot = WeatherForecast.slot(now);
        if (!WeatherForecast.due(p.getLong("weatherShownSlot", 0), now)) {
            return;
        }
        if (now - p.getLong("weatherCheckedAt", 0) < 60_000L) return;
        p.edit().putLong("weatherCheckedAt", now).apply();
        WeatherForecast.Summary summary;
        try {
            PhoneRepository.Response response =
                    new PhoneRepository.HttpTransport().get(
                            PhoneRepository.WEATHER, "",
                            PhoneRepository.WEATHER_LIMIT);
            if (response.status != 200) return;
            summary = WeatherForecast.summarize(
                    new JSONObject(response.body), now);
        } catch (Exception unavailable) {
            return;
        }
        if (summary == null
                || summary.expiresAt < now + PhoneTvAlertsPolicy.WEATHER_MS) {
            return;
        }
        String title = "Liberdade · " + summary.temperature;
        String detail = summary.condition + " · " + summary.wind
                + " · " + summary.humidity;
        Bundle b = base("weather:" + slot, "weather", title, detail, "",
                PhoneTvAlertsPolicy.WEATHER_MS, now);
        b.putString("weatherTemperature", summary.temperature);
        b.putString("weatherCondition", summary.condition);
        b.putString("weatherHumidity", summary.humidity);
        b.putString("weatherWind", summary.wind);
        b.putString("weatherTiming", summary.timing);
        b.putString("weatherTemperatureValue", summary.temperatureValue);
        b.putString("weatherFeelsValue", summary.feelsValue);
        b.putString("weatherHumidityValue", summary.humidityValue);
        b.putString("weatherWindValue", summary.windValue);
        b.putString("weatherGustValue", summary.gustValue);
        b.putString("weatherWindDirection", summary.windDirection);
        b.putString("weatherConditionKey", summary.conditionKey);
        b.putBoolean("weatherStormForecast", summary.stormForecast);
        b.putLong("weatherExpiresEpochMs", summary.expiresAt);
        b.putLong("expiresAtEpochMs", summary.expiresAt);
        b.putLong("weatherGeneratedAtEpochMs", summary.generatedAt);
        b.putLong("weatherReferenceAtEpochMs", summary.referenceAt);
        b.putLong("validUntilEpochMs", summary.expiresAt);
        b.putString("source", "Open-Meteo");
        b.putString("issuer", "Open-Meteo");
        b.putString("ticker", summary.timing);
        MosaicoMobileSinkClient.Frame frame = satelliteFrame(now);
        send("weather:" + slot, b, frame, () -> {
            prefs(this).edit().putLong("weatherShownSlot", slot).apply();
            satelliteBulletin(slot, frame);
        });
    }

    /** Boletim de satélite depois do boletim do tempo, 15 s. */
    private void satelliteBulletin(long slot,
                                   MosaicoMobileSinkClient.Frame frame) {
        if (frame == null) return;
        SharedPreferences p = prefs(this);
        if (p.getLong("satelliteShownSlot", 0) == slot) return;
        long now = System.currentTimeMillis();
        String title = "Radar e satélite · Sudeste";
        String detail = frame.credit;
        Bundle b = base("satellite:" + slot, "satellite", title, detail,
                "", PhoneTvAlertsPolicy.SATELLITE_MS, now);
        b.putString("infoKind", "satellite");
        b.putString("infoTitle", title);
        b.putString("infoDetail", detail);
        b.putString("source", "NASA GIBS · GOES-East");
        b.putString("issuer", "NASA GIBS · GOES-East");
        b.putLong("issuedAtEpochMs", frame.atEpochMs);
        b.putLong("validUntilEpochMs",
                frame.atEpochMs + InfraredPlan.MAX_AGE);
        b.putString("ticker", detail);
        send("satellite:" + slot, b, frame, () ->
                prefs(this).edit().putLong("satelliteShownSlot", slot)
                        .apply());
    }
}
