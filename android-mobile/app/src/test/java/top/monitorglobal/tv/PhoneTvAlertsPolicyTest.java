package top.monitorglobal.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/** Regras dos produtores da TV no celular, sem voz. */
public class PhoneTvAlertsPolicyTest {
    private static final long NOW = 1_800_000_000_000L;

    @Test public void civilNationalWindowUpToSixHours() {
        assertTrue(PhoneTvAlertsPolicy.civilEligible(
                NOW - 3600_000L, NOW + 5 * 3600_000L, "São Paulo/SP",
                true, NOW));
        assertFalse(PhoneTvAlertsPolicy.civilEligible(
                NOW - 3600_000L, NOW + 6 * 3600_000L, "São Paulo/SP",
                true, NOW));
    }

    @Test public void civilLocalWindowUpToOneHour() {
        assertTrue(PhoneTvAlertsPolicy.civilEligible(
                NOW - 600_000L, NOW + 1800_000L, "São Paulo/SP",
                false, NOW));
        assertFalse(PhoneTvAlertsPolicy.civilEligible(
                NOW - 600_000L, NOW + 2 * 3600_000L, "São Paulo/SP",
                false, NOW));
    }

    @Test public void civilNeedsAreaOrRecentEmission() {
        assertFalse(PhoneTvAlertsPolicy.civilEligible(
                NOW - 3600_000L, NOW + 3600_000L, "", true, NOW));
        assertTrue(PhoneTvAlertsPolicy.civilEligible(
                NOW - 600_000L, NOW + 3600_000L, "", true, NOW));
        assertFalse(PhoneTvAlertsPolicy.civilEligible(
                NOW + 1000L, NOW + 3600_000L, "Área", true, NOW));
    }

    @Test public void civilDurationCappedAtSeventeenSeconds() {
        assertEquals(17_000L,
                PhoneTvAlertsPolicy.civilDuration(NOW + 3600_000L, NOW));
        assertEquals(20_000L, PhoneTvAlertsPolicy.CELL_MS);
        assertEquals(15_000L, PhoneTvAlertsPolicy.CGE_MS);
        assertEquals(12_000L, PhoneTvAlertsPolicy.MARKET_MS);
    }

    @Test public void cgeTitleDetailAndJson() throws Exception {
        JSONArray states = new JSONArray()
                .put(new JSONObject().put("kind", "alagamento")
                        .put("area", "Zona Leste")
                        .put("level", "alerta")
                        .put("since", "16h57"))
                .put(new JSONObject().put("kind", "temperatura")
                        .put("area", "São Paulo (cidade toda)")
                        .put("level", "atencao"));
        assertTrue(PhoneTvAlertsPolicy.cgeAnyAbove(states));
        assertEquals("CGE · ALERTA para alagamentos em São Paulo",
                PhoneTvAlertsPolicy.cgeTitle(states));
        assertTrue(PhoneTvAlertsPolicy.cgeDetail(states)
                .contains("Zona Leste · desde 16h57"));
        JSONObject json = new JSONObject(PhoneTvAlertsPolicy.cgeJson(
                "título", states, NOW));
        assertEquals(2, json.getJSONArray("states").length());
        assertEquals(NOW, json.getLong("consultedAt"));
    }

    @Test public void cgeObservationOnlySeeds() throws Exception {
        JSONArray states = new JSONArray()
                .put(new JSONObject().put("kind", "alagamento")
                        .put("area", "Zona Sul")
                        .put("level", "observacao"));
        assertFalse(PhoneTvAlertsPolicy.cgeAnyAbove(states));
        assertEquals("CGE · São Paulo volta à observação",
                PhoneTvAlertsPolicy.cgeTitle(states));
    }

    @Test public void hourlyWeatherPushNeverBecomesForecastTarja() {
        // Foto 2026-12-31 01h00: push horario sem campos
        // weather* virava PREVISAO sem temperatura.
        assertNull(PhoneTvAlertsPolicy.noticeCategory("weather"));
        assertNull(PhoneTvAlertsPolicy.noticeCategory("desconhecido"));
        assertNull(PhoneTvAlertsPolicy.noticeCategory(null));
        assertEquals("rain", PhoneTvAlertsPolicy.noticeCategory("rain"));
        assertEquals("summary",
                PhoneTvAlertsPolicy.noticeCategory("daily"));
        // Foto 2026-12-31 01h43: boletim de satelite solto nao
        // existe na TV, entao nao entra no celular desse jeito;
        // o mapa mora na lateral das rotas com mapa.
        assertNull(PhoneTvAlertsPolicy.noticeCategory("satellite"));
    }

    @Test public void stormCooldownsLikeTv() {
        assertFalse(PhoneTvAlertsPolicy.stormCanNotify(
                NOW, NOW - 60_000L, 0));
        assertFalse(PhoneTvAlertsPolicy.stormCanNotify(
                NOW, 0, NOW - 30 * 60_000L));
        assertTrue(PhoneTvAlertsPolicy.stormCanNotify(
                NOW, NOW - 6 * 60_000L, NOW - 61 * 60_000L));
    }

    @Test public void metarPhenomenonAndLiberdade() {
        assertEquals("hail",
                PhoneTvAlertsPolicy.metarPhenomenon("+TSGR RA"));
        assertEquals("thunder",
                PhoneTvAlertsPolicy.metarPhenomenon("TSRA"));
        assertEquals("vicinity_thunder",
                PhoneTvAlertsPolicy.metarPhenomenon("VCTS"));
        assertTrue(PhoneTvAlertsPolicy.inLiberdade(-23.555, -46.635));
        assertFalse(PhoneTvAlertsPolicy.inLiberdade(-22.9, -43.2));
    }

    @Test public void ackOnlyConfirmedMarksDedupe() {
        assertTrue(PhoneTvAlertsPolicy.ackConfirmed("finished"));
        assertTrue(PhoneTvAlertsPolicy.ackConfirmed("duplicate"));
        assertFalse(PhoneTvAlertsPolicy.ackConfirmed("not_watching"));
        assertFalse(PhoneTvAlertsPolicy.ackConfirmed("error"));
        assertFalse(PhoneTvAlertsPolicy.ackConfirmed("hidden"));
    }

    @Test public void marketSeriesAndChangeHonest() {
        assertEquals("", PhoneTvAlertsPolicy.marketSeries(new double[]{5.1}));
        assertEquals("5.1000,5.2000", PhoneTvAlertsPolicy.marketSeries(
                new double[]{5.1, 5.2}));
        assertEquals("", PhoneTvAlertsPolicy.marketChange(null));
    }

    @Test public void exactAlarmWakesOnMinuteBoundaryOfEverySlot() {
        // Temperatura :00, cotações :15, previsão 11h30/23h45 e
        // resumo à meia-noite caem em virada de minuto: o
        // despertar exato tem que ser a próxima virada, nunca
        // minutos depois como o JobScheduler fazia (04h00
        // aparecendo às 04h09).
        long slot = NOW - NOW % 60_000L;
        assertEquals(slot + 60_000L,
                PhoneTvAlertsAlarm.nextMinute(slot));
        assertEquals(slot + 60_000L,
                PhoneTvAlertsAlarm.nextMinute(slot + 1));
        assertEquals(slot + 60_000L,
                PhoneTvAlertsAlarm.nextMinute(slot + 59_999L));
        assertEquals(slot + 120_000L,
                PhoneTvAlertsAlarm.nextMinute(slot + 60_000L));
    }
}
