"""Satelite com pin no lugar da caixa cinza do radar antigo
(fora do sistema inteiro por ordem do Helber, 2026-12-22;
guarda de versao acompanha a 1.0.240 do dedupe do Cell Broadcast).

Guardas de proposito: base GOES do escopo, eco translucido so com
chuva real, pins dos municipios do aviso, rotulo honesto das duas
fontes e nenhum hatch/caixa cinza de volta.
"""
import pathlib
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[3]
JAVA = ROOT / "android-tv/app/src/main/java/top/monitorglobal/tv"
CORE = ROOT / "android-core/src/main/java/top/monitorglobal/tv"


def source(name):
    path = JAVA / name
    if not path.exists():
        path = CORE / name
    return path.read_text(encoding="utf-8")


class SatellitePinTest(unittest.TestCase):
    def test_no_gray_hatch_or_opaque_missing_anywhere(self):
        intensity = source("RadarIntensity.java")
        self.assertNotIn("0xff42464a", intensity)
        self.assertNotIn("0xff24272a", intensity)
        self.assertIn("UNKNOWN||i==BELOW_SCALE)return 0x00000000", intensity)
        rainviewer = source("RainViewerTvRadar.java")
        self.assertIn("MISSING=0x00000000", rainviewer)
        for name in ("RadarMapRender.java", "RainViewerTvRadar.java",
                     "WeatherSatelliteClient.java"):
            self.assertNotIn("0xff101316", source(name), name)
            self.assertNotIn("0xff20262b", source(name), name)
        for name in ("TvBroadcastInfoView.java", "MosaicoEventDetails.java",
                     "RadarLegend.java", "WeatherMapNewsStrip.java"):
            self.assertNotIn("cinza:", source(name), name)
            self.assertNotIn("CINZA:", source(name), name)

    def test_composite_render_base_echo_and_pins(self):
        render = source("RadarMapRender.java")
        self.assertIn("Bitmap base,List<StormLocation> pins", render)
        self.assertIn("drawPins(canvas,scope,pins)", render)
        self.assertIn("drawPin(", render)
        self.assertIn("0xfff2c14e", render)  # pin dourado premium

    def test_pins_come_from_municipality_catalogue_with_cap(self):
        location = source("StormLocation.java")
        self.assertIn("MAX_PINS=6", location)
        self.assertIn("static java.util.List<StormLocation> pins(", location)
        self.assertIn("br-municipalities.json", location)

    def test_civil_fetches_satellite_first_within_budget(self):
        service = source("MonitorService.java")
        civil = service[service.index("private WeatherSatelliteClient.Frame civilRadar"):]
        civil = civil[:civil.index("static InfraredPlan.Scope civilRadarScope")]
        self.assertIn("StormLocation.pins(", civil)
        # Eco so RainViewer sobre a base (Helber, 2026-12-22):
        # satelite primeiro, depois radar.regional com pins, e o
        # gate de frescor civil de 20 min nos dois.
        # Base primeiro (foto PR 2027-01-01 15:29): GOES primeiro
        # gastava o orcamento e a base Esri nao entrava.
        self.assertLess(
            civil.index("geography.latestOrImageryBase(scope,now,8000,"),
            civil.index("radar.regional(geography,scope,"))
        self.assertIn("Math.min(7000,remaining),satellite,pins", civil)
        self.assertIn("20*60000L", civil)
        self.assertIn("<=20*60000L", civil)
        self.assertIn("goes.withPins(pins)", civil)

    def test_hourly_and_sequence_compose_instead_of_alternating(self):
        sequence = source("WeatherSatelliteSequence.java")
        self.assertIn("hourlyPins()", sequence)
        # Sequencia RainViewer-only (Helber, 2026-12-22): hourly
        # regional e regiao latest, sempre sobre a base satelite.
        self.assertIn("hourly?HOURLY_SCOPE:RADAR_REGION", sequence)
        self.assertIn("radar.regional(geography,scope,", sequence)
        self.assertIn("radar.latest(geography,scope,", sequence)
        self.assertIn("satellite.withPins(pins)", sequence)
        self.assertIn("root.satelliteBase&&root.validAt(now)", sequence)
        core = source("ArgosMapFrame.java")
        self.assertIn("root.satelliteBase && root.validAt(now)", core)

    def test_honest_composite_credit_names_both_sources(self):
        client = source("WeatherSatelliteClient.java")
        self.assertIn("compositeCredit(", client)
        self.assertIn("(satélite ", client)
        self.assertIn("+ radar ", client)
        view = source("TvBroadcastInfoView.java")
        self.assertIn("SATÉLITE + RADAR", view)
        self.assertIn("sem eco não confirma ausência de chuva", view)

    def test_storm_siblings_compose_over_satellite(self):
        # Nucleo observado so RainViewer (Helber, 2026-12-22): a
        # composicao sobre o satelite vive no RainViewerStormTrack;
        # o NationalStormClient ficou modelo/raios/METAR.
        text = source("RainViewerStormTrack.java")
        self.assertIn("satellite==null?null:satellite.image", text)
        self.assertIn(",satellite)", text)
        self.assertIn("rainViewerStorm(", text)

    def test_version_is_1_0_259(self):
        # Lateral preta no comeco do alerta sobe a TV para 1.0.256; a guarda
        # acompanha a versao nova, mesma intencao (versao exata no gradle).
        gradle = (ROOT / "android-tv/app/build.gradle").read_text(
            encoding="utf-8")
        inset = source("MapInset.java"); satellite = source("SatelliteImage.java"); self.assertIn("satellite.load(value.frame,frameWidth,frameHeight)", inset); self.assertIn("EXPORT_SUPERSAMPLE=3", satellite); self.assertIn("615x846", satellite); self.assertIn("4000000", satellite); self.assertIn("versionCode 10277", gradle)
        self.assertIn("versionName '1.0.277'", gradle)


if __name__ == "__main__":
    unittest.main()
