package top.monitorglobal.tv;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Regras puras dos produtores de alertas da TV no celular
 * (ordem do Helber em 2026-12-30: "Quero tudo, não precisa de
 * voz"). Mesmas fontes, elegibilidade, tempos e antirrepetição
 * da TV; sem narração nenhuma. Lógica pura para teste unitário:
 * nenhum dado é inventado aqui, ausência continua ausência.
 */
final class PhoneTvAlertsPolicy {
    private PhoneTvAlertsPolicy() {}

    // Tempos firmados da TV, sem mexer.
    static final long CIVIL_MAX_MS = 17_000L;
    static final long CELL_MS = 20_000L;
    static final long CGE_MS = 15_000L;
    static final long STORM_MS = 15_000L;
    static final long MARKET_MS = 12_000L;
    static final long FORECAST_MS = 15_000L;
    static final long WEATHER_MS = 15_000L;
    // Sem tempo de boletim de satélite solto: na TV ele nunca
    // aparece (sequência nunca armada), então no celular também
    // não — o mapa mora na lateral das rotas com mapa.

    static final double LIBERDADE_LAT = -23.555;
    static final double LIBERDADE_LON = -46.635;
    static final double LOCAL_RADIUS_KM = 2.0;

    static double distanceKm(double lat1, double lon1,
                             double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1))
                * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 6371.0 * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    static boolean inLiberdade(double lat, double lon) {
        return Double.isFinite(lat) && Double.isFinite(lon)
                && distanceKm(LIBERDADE_LAT, LIBERDADE_LON, lat, lon)
                <= LOCAL_RADIUS_KM;
    }

    /**
     * Elegibilidade Defesa Civil igual à TV: validade total até
     * 6 h no catálogo nacional e até 1 h no subconjunto local,
     * enviado no passado, pelo menos 5 s restantes, área presente
     * ou emissão recente (30 min). Municipal de fora da cidade
     * configurada não entra: quem chama filtra a área antes.
     */
    static boolean civilEligible(long sent, long expires, String area,
                                 boolean national, long now) {
        if (sent <= 0 || sent > now || expires <= now + 5_000L) return false;
        long window = expires - sent;
        if (window <= 0) return false;
        if (window > (national ? 6L : 1L) * 3600_000L) return false;
        boolean hasArea = area != null && !area.trim().isEmpty();
        return hasArea || now - sent <= 30 * 60_000L;
    }

    static long civilDuration(long expires, long now) {
        return Math.max(1_000L, Math.min(CIVIL_MAX_MS, expires - now));
    }

    /** Chave de dedupe persistida, mesma forma da TV. */
    static String civilKey(String issuer, String id, long sent,
                           long expires) {
        if (issuer != null && issuer.contains("São Paulo")) {
            return id + "@" + sent;
        }
        return issuer + "|" + id + "|" + sent + "@" + expires;
    }

    static String civilTitle(String severity) {
        return "Extreme".equals(severity)
                ? "Alerta extremo · Defesa Civil"
                : "Alerta severo · Defesa Civil";
    }

    // ---- CGE São Paulo: título/detalhe/cgeJson como a TV monta ----

    private static String levelLabel(String level) {
        switch (level == null ? "" : level) {
            case "emergencia": return "EMERGÊNCIA";
            case "alerta_maximo": return "ALERTA MÁXIMO";
            case "alerta": return "ALERTA";
            case "atencao": return "ATENÇÃO";
            default: return "OBSERVAÇÃO";
        }
    }

    private static String kindLabel(String kind) {
        switch (kind == null ? "" : kind) {
            case "deslizamento": return "deslizamentos";
            case "temperatura": return "altas temperaturas";
            case "temperatura_baixa": return "baixas temperaturas";
            case "umidade": return "baixa umidade do ar";
            default: return "alagamentos";
        }
    }

    private static int rank(String level) {
        switch (level == null ? "" : level) {
            case "emergencia": return 0;
            case "alerta_maximo": return 1;
            case "alerta": return 2;
            case "atencao": return 3;
            default: return 4;
        }
    }

    static boolean cgeAnyAbove(JSONArray states) {
        for (int i = 0; states != null && i < states.length(); i++) {
            JSONObject s = states.optJSONObject(i);
            if (s != null && !"observacao".equals(s.optString("level"))) {
                return true;
            }
        }
        return false;
    }

    static String cgeTitle(JSONArray states) {
        String best = "observacao", kind = "alagamento";
        for (int i = 0; states != null && i < states.length(); i++) {
            JSONObject s = states.optJSONObject(i);
            if (s == null) continue;
            if (rank(s.optString("level")) < rank(best)) {
                best = s.optString("level");
                kind = s.optString("kind");
            }
        }
        if ("observacao".equals(best)) {
            return "CGE · São Paulo volta à observação";
        }
        return "CGE · " + levelLabel(best) + " para " + kindLabel(kind)
                + " em São Paulo";
    }

    static String cgeDetail(JSONArray states) {
        Map<String, List<String>> groups = new LinkedHashMap<>();
        for (String level : new String[]{"emergencia", "alerta_maximo",
                "alerta", "atencao", "observacao"}) {
            groups.put(level, new ArrayList<>());
        }
        for (int i = 0; states != null && i < states.length(); i++) {
            JSONObject s = states.optJSONObject(i);
            if (s == null) continue;
            String area = s.optString("area"), since = s.optString("since");
            String kind = s.optString("kind");
            String line = area + ("temperatura".equals(kind)
                    ? " (altas temperaturas)"
                    : "temperatura_baixa".equals(kind)
                    ? " (baixas temperaturas)"
                    : "umidade".equals(kind)
                    ? " (baixa umidade do ar)" : "")
                    + (since.isEmpty() ? "" : " · desde " + since);
            List<String> group = groups.get(s.optString("level"));
            if (group != null && !area.isEmpty()) group.add(line);
        }
        StringBuilder out = new StringBuilder();
        for (Map.Entry<String, List<String>> e : groups.entrySet()) {
            if (e.getValue().isEmpty()) continue;
            if (out.length() > 0) out.append('\n');
            out.append(levelLabel(e.getKey())).append(": ")
                    .append(String.join(" · ", e.getValue()));
        }
        if (out.length() == 0) {
            out.append("Sem estado acima de observação no boletim vigente.");
        }
        out.append("\nFonte: CGE · Prefeitura de São Paulo");
        return out.toString();
    }

    static String cgeJson(String title, JSONArray states, long consultedAt) {
        try {
            JSONObject out = new JSONObject();
            out.put("title", title);
            out.put("source", "CGE · Prefeitura de São Paulo");
            if (consultedAt > 0) out.put("consultedAt", consultedAt);
            JSONArray clean = new JSONArray();
            for (int i = 0; states != null && i < states.length()
                    && clean.length() < 40; i++) {
                JSONObject s = states.optJSONObject(i);
                if (s == null) continue;
                JSONObject o = new JSONObject();
                o.put("kind", s.optString("kind"));
                o.put("area", s.optString("area"));
                o.put("level", s.optString("level"));
                if (!s.optString("since").isEmpty()) {
                    o.put("since", s.optString("since"));
                }
                clean.put(o);
            }
            out.put("states", clean);
            String json = out.toString();
            return json.length() <= 4000 ? json : "";
        } catch (Exception e) {
            return "";
        }
    }

    // ---- Tempestade: cooldowns iguais aos da TV ----

    static final long STORM_GLOBAL_GAP_MS = 5 * 60_000L;
    static final long STORM_COOLDOWN_MS = 60 * 60_000L;

    static boolean stormCanNotify(long now, long lastGlobal, long lastKey) {
        if (lastGlobal > 0 && lastGlobal <= now
                && now - lastGlobal < STORM_GLOBAL_GAP_MS) return false;
        return !(lastKey > 0 && lastKey <= now
                && now - lastKey < STORM_COOLDOWN_MS);
    }

    /** Fenômeno METAR como na TV: granizo, trovoada, proximidades. */
    static String metarPhenomenon(String weather) {
        if (weather == null) return null;
        String result = null;
        for (String token : weather.trim().split("\\s+")) {
            if (token.matches("[+-]?(TS|SH)?(?:DZ|RA|SN|SG|IC|PL|GR|GS|UP)*GR(?:DZ|RA|SN|SG|IC|PL|GR|GS|UP)*")) {
                return "hail";
            }
            if (token.matches("[+-]?TS(?:DZ|RA|SN|SG|IC|PL|GS|UP)*")) {
                result = "thunder";
            } else if (token.equals("VCTS") && result == null) {
                result = "vicinity_thunder";
            }
        }
        return result;
    }

    static String phenomenonTitle(String kind) {
        switch (kind == null ? "" : kind) {
            case "hail": return "GRANIZO REGISTRADO";
            case "thunder": return "TROVOADA REGISTRADA";
            case "vicinity_thunder": return "TROVOADA NAS PROXIMIDADES";
            default: return "RAIOS DETECTADOS";
        }
    }

    static int phenomenonRank(String kind) {
        switch (kind == null ? "" : kind) {
            case "hail": return 3;
            case "thunder": return 2;
            case "vicinity_thunder": return 1;
            default: return 0;
        }
    }

    // ---- Cotações: formatação do painel como na TV ----

    static String marketSeries(double[] series) {
        if (series == null || series.length < 2) return "";
        StringBuilder out = new StringBuilder();
        int count = Math.min(48, series.length);
        for (int i = 0; i < count; i++) {
            if (out.length() > 0) out.append(',');
            out.append(String.format(java.util.Locale.US, "%.4f", series[i]));
        }
        return out.toString();
    }

    static String marketChange(Double percent) {
        if (percent == null || !Double.isFinite(percent)) return "";
        return String.format(java.util.Locale.forLanguageTag("pt-BR"),
                "%+.2f%%", percent);
    }

    /**
     * Categoria da TV para aviso push legado encaminhado ao
     * Mosaico Mobile; null = não encaminhar. O boletim horário
     * de temperatura (kind weather) NÃO vai pelo push: ele não
     * carrega os campos weather* estruturados e caía na tarja
     * PREVISÃO (daily_weather) sem temperatura — foto do Helber
     * em 2026-12-31 à 01h00. Quem produz a tarja TEMPERATURA
     * igual à da TV é o produtor local estruturado
     * (PhoneTvAlertsJob.weatherHourly, mesma fonte tv-weather);
     * a notificação push continua saindo normalmente.
     */
    static String noticeCategory(String kind) {
        if ("rain".equals(kind)) return "rain";
        if ("daily".equals(kind)) return "summary";
        return null;
    }

    /** ACK que confirma exibição inteira; os demais não marcam dedupe. */
    static boolean ackConfirmed(String reason) {
        return "finished".equals(reason) || "dismissed".equals(reason)
                || "duplicate".equals(reason);
    }
}
