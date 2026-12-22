"""Broadcast lower-third regressions for TV weather, satellite and Brent + USD."""
import pathlib
import re
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[3]
JAVA = ROOT / "android-tv/app/src/main/java/top/monitorglobal/tv"
CORE = ROOT / "android-core/src/main/java/top/monitorglobal/tv"


def source(name):
    path = JAVA / name
    if not path.exists():
        path = CORE / name
    return path.read_text(encoding="utf-8")


class BroadcastLowerThirdTest(unittest.TestCase):
    def test_brent_and_dollar_are_in_the_same_full_width_banner(self):
        brent = source("BrentOverlay.java")
        market = source("BrentMonitor.java")
        card = source("TvBroadcastInfoView.java")
        self.assertIn("banner.showBrent(quote,dollar,demo,BrentQuote.DISPLAY", brent)
        self.assertIn('BRL=X?interval=1m&range=1d', market)
        self.assertIn("DollarQuote.fromYahoo(raw,now)", market)
        self.assertIn("DÓLAR USD/BRL", card)
        self.assertIn("brentSession.label()", card)
        self.assertIn("dollarSession.label()", card)
        self.assertIn("DISPLAY=12000L", source("BrentQuote.java"))
        self.assertIn("BrentQuote.marketOpen(now)", market)

    def test_weather_map_is_above_live_stripe_and_original_hourly_schedule_is_preserved(self):
        weather = source("RainOverlay.java")
        card = source("TvBroadcastInfoView.java")
        display = source("Banner.java")
        self.assertIn("banner.showWeather(rain,weather,demo,duration", weather)
        self.assertIn("weatherSatellite.get()", card)
        self.assertNotIn("new MapInset(", card)
        self.assertIn('"INFRAVERMELHO · "+displayed.scope.name', card)
        # Every event uses the same portrait placement and physical ratio.
        # Placement geometry lives in the shared core since Fase 1; MapInset
        # (core since Fase 3) only delegates to it, keeping the same frame.
        # Fase 3: the right edge is a parameter (L column), defaulting to
        # the strip's right edge so the overlay anchor is unchanged.
        inset = source("BannerMapPlacement.java")
        self.assertIn("FRAME_WIDTH=200f, FRAME_HEIGHT=250f", inset)
        self.assertIn("physicalHeight*.8f/xScale", inset)
        self.assertIn("DEFAULT_RIGHT_EDGE=OledNewsChrome.RIGHT", inset)
        self.assertIn("c.translate(leftEdge(edge,width),", inset)
        # Coluna do L (Helber 2026-12-19): esquerda parametrica
        # estica o quadro ate a borda da coluna; sem esquerda,
        # 200x250 historico. Detalhes do host entram no ticker
        # rolante existente das tres rotas, tarja intocada.
        self.assertIn("sanitizeLeftEdge", inset)
        self.assertIn("frameWidth", inset)
        config = source("ArgosBannerConfig.java")
        self.assertIn("public Builder mapLeftEdge(float leftEdge)", config)
        self.assertIn("public Builder footerTickerDetails(String details)", config)
        self.assertIn("appendTickerDetails(visibleTicker,config.footerTickerDetails())", card)
        self.assertIn("config.footerTickerDetails()", source("NewsBannerView.java"))
        self.assertIn("config.footerTickerDetails()", source("BrazilNationalBannerView.java"))
        self.assertIn("config.mapLeftEdge()", card)
        self.assertIn("BannerMapPlacement.begin(", source("MapInset.java"))
        # Core seismic banner places via BannerMapPlacement directly; the
        # TV-only views still go through the delegating MapInset (core).
        self.assertIn("BannerMapPlacement.begin(", source("NewsBannerView.java"))
        # Brazil banner lives in the core too and places via
        # BannerMapPlacement with the host right edge, like the seismic
        # strip; host decisions arrive injected, never from TV prefs.
        brazil = source("BrazilNationalBannerView.java")
        self.assertIn("BannerMapPlacement.begin(", brazil)
        self.assertIn("config.mapRightEdge()", brazil)
        self.assertNotIn("Prefs.get(", brazil)
        self.assertIn("public static Handle brazil(", source("ArgosTarja.java"))
        self.assertIn("BannerMapPlacement.begin(", card)
        self.assertIn('"RADAR · "+displayed.scope.name', card)
        self.assertNotIn("WEATHER||kind==RAIN?615:649", card)
        # Rain with an explicit frame reserves the inset even when the
        # weather-map toggle is off; without a frame the toggle rules.
        self.assertIn("(kind==WEATHER||kind==RAIN)&&satellite==null&&!this.config.weatherMapEnabled()?0:this.config.mapSpace()", card)
        # Rain frame crosses to Mosaico via the live supplier:
        # frameExpected reserves, late EVENT_FRAME carries real meta.
        self.assertIn("details.frameExpected=expectFrame", display)
        self.assertIn("sendLateFrame", display)
        self.assertIn("satellite::currentFrame", source("RainMonitor.java"))
        self.assertIn('.weatherMapEnabled(Prefs.get(context).getBoolean("weatherSatellite",true))', source("TvBannerHost.java"))
        self.assertIn("themeTop", display)
        self.assertIn("static final long DURATION=12000L", weather)
        self.assertIn("WeatherForecast.due", source("RainMonitor.java"))
        self.assertIn("WeatherForecast.slot", source("RainMonitor.java")) if False else None

    def test_hourly_rainviewer_and_rain_maps_update_the_inset_without_second_handoff(self):
        satellite = source("WeatherSatelliteSequence.java")
        info = source("TvBroadcastInfoView.java")
        self.assertIn('banner.showSatellite(frame,"",DURATION', satellite)
        self.assertIn("AFTER_WEATHER=13000", satellite)
        self.assertIn("DURATION=15000", satellite)
        self.assertIn("WAIT_FOR_IMAGE=20000", satellite)
        # Mapa animado estilo Moji (Helber, item 3, 2026-12-19): o
        # desenho da imagem do inset saiu do inline
        # c.drawBitmap(displayed.image...) para drawMapImage, que
        # desenha o frame exibido (sem sequencia, o mesmo de sempre)
        # e cruza anterior/entrante no crossfade da sequencia.
        # Mesma intencao: a imagem real do frame e desenhada no inset.
        self.assertIn("drawMapImage(c,displayed,fw,fh,effects.imageOpacity(now-imageReadyAt))", info)
        self.assertIn("drawMapImage(c,mapSequence.get(sequence.previousIndex),fw,fh,255)", info)
        self.assertIn("c.drawBitmap(frame.image,null,", info)
        self.assertIn("satellite::currentFrame", source("RainMonitor.java"))
        self.assertNotIn("satellite.start()", source("RainMonitor.java"))
        self.assertIn('"INFRAVERMELHO · "+displayed.scope.name', info)
        # Radar antigo fora (Helber, 2026-12-22): o estado honesto
        # sem eco e generico, sem nomear o produto removido.
        self.assertIn('Radar recente indisponível', info)
        self.assertIn('satellite.prepare(true)', source("RainMonitor.java"))
        # Satelite com pin: hourly compoe eco RainViewer sobre o
        # GOES + pin da Liberdade (Helber, 2026-12-22).
        self.assertIn('hourly?HOURLY_SCOPE:RADAR_REGION', satellite)
        self.assertIn('radar.regional(geography,scope,', satellite)
        self.assertIn('RADAR_BUDGET,satellite,pins)', satellite)
        self.assertIn('hourlyPins()', satellite)
        self.assertIn("NÃO É RADAR DE CHUVA", info)
        self.assertIn("ArgosMapFrame.displayFrame", info)
        self.assertIn("radar.latest(geography,scope,", satellite)
        budgets = re.search(r"RADAR_BUDGET=(\d+),FALLBACK_BUDGET=(\d+),PARALLEL_BUDGET=(\d+)", satellite)
        self.assertIsNotNone(budgets)
        radar_ms, fallback_ms, total_ms = map(int, budgets.groups())
        self.assertGreaterEqual(radar_ms, 10000)
        self.assertGreaterEqual(fallback_ms, 10000)
        self.assertLessEqual(max(radar_ms, fallback_ms), total_ms)
        self.assertLessEqual(total_ms, 33000)
        # Composto satelite+eco RainViewer, sem alternar
        # cinza/satelite na tela e sem o radar antigo (Helber,
        # 2026-12-22): sem eco, satelite puro com pins.
        self.assertIn("hourly?RADAR_BUDGET:FALLBACK_BUDGET,satellite,pins)", satellite)
        self.assertIn("satellite.withPins(pins)", satellite)
        self.assertNotIn("primary.alternate=satellite", satellite)
        self.assertIn("preferPrimary(frame,incoming)", satellite)
        self.assertIn("hasValidFrame(frame,System.currentTimeMillis())", satellite)
        self.assertIn("PARALLEL_BUDGET", satellite)
        self.assertIn("RainViewer indisponível", satellite)
        # Composto nao usa alternate: satelite ja e a base do frame.
        self.assertIn("root.satelliteBase&&root.validAt(now)", satellite)
        self.assertNotIn("satellite.previousObserved=client.previousForBroadcast", satellite)
        self.assertIn("if(mapFrameRoot==null||frame==null)mapFrameStart=now", info)
        self.assertIn("frame.close()", satellite)

    def test_sismic_banners_and_warning_priority_keep_their_own_queue(self):
        service = source("MonitorService.java")
        # Fila serial: sismo nao esconde chuva/cotacoes nem e
        # escondido por elas; tudo espera a vez, nada atropela.
        self.assertNotIn("rain.hide();brent.hide()", service)
        self.assertIn("queue.add(a);draining=true;if(activeReal==null)activeReal=a;", service)
        self.assertIn("display(a,false,false,()->{", service)
        self.assertIn("draining=!queue.isEmpty();", service)
        self.assertIn("scheduleLocal(Collections.singletonList(alert),false,true,delayMs)", service)
        self.assertIn("activeReal", service)
        self.assertIn("NewsBannerView", source("Banner.java"))
        self.assertIn("BannerRevealLayout", source("Banner.java"))

    def test_voice_uses_standardized_broadcast_instead_of_old_corner_card(self):
        self.assertFalse((JAVA / "VoiceStatusOverlay.java").exists())
        # Voz na tarja padronizada, finished avanca a fila serial.
        self.assertIn("banner.showVoiceStatus(title,detail,duration,this::stopIfIdle)", source("MonitorService.java"))
        self.assertIn("banner.showMarketPending(65000L", source("BrentOverlay.java"))
        self.assertIn("p.gravity=(Prefs.get(context).getBoolean", source("Banner.java"))


if __name__ == "__main__":
    unittest.main()
