"""Guard the November TV UI decision: seismic newsroom is the only template."""
import pathlib
import unittest

JAVA = pathlib.Path(__file__).resolve().parents[2] / "app/src/main/java/top/monitorglobal/tv"
CORE = pathlib.Path(__file__).resolve().parents[3] / "android-core/src/main/java/top/monitorglobal/tv"


def source(name):
    path = JAVA / name
    if not path.exists():
        path = CORE / name
    return path.read_text(encoding="utf-8")


class UnifiedChrome(unittest.TestCase):
    def test_shared_radar_and_scroll_rates(self):
        quake = source("NewsBannerView.java")
        other = source("TvBroadcastInfoView.java")
        shared = source("BroadcastVisuals.java")
        # Radar na geometria da tarja (borda parametrizada, Helber
        # 2026-12-19); mesmo radar compartilhado.
        self.assertIn("BroadcastVisuals.radar(c,paint,SystemClock.uptimeMillis(),motionEnabled(),geo)", quake)
        self.assertIn("BroadcastVisuals.radar(c,p,SystemClock.uptimeMillis(),motionEnabled(),geo)", other)
        # Mesma taxa compartilhada; a rolagem comeca quando o corpo
        # revela (bodySettle), nao escondida atras da abertura.
        self.assertIn("BroadcastVisuals.tickerOffset(\n   Math.max(0,elapsed-bodySettle()),length,motionEnabled())", quake)
        # Civil Defense holds its ticker still for 3.5 s after the introduction.
        # Weather/satellite tickers may use a faster dedicated rate; all other banners keep the shared default.
        self.assertIn("BroadcastVisuals.tickerOffset(tickerTime,length,motionEnabled(),tickerSpeed)", other)
        self.assertIn("(kind==SATELLITE||frame!=null&&(kind==WEATHER||kind==RAIN||kind==CGE))?65f:BroadcastVisuals.TICKER_PX_PER_SECOND", other)
        self.assertIn("kind==CIVIL_ALERT?Math.max(0L,elapsed-3500L):elapsed", other)
        self.assertIn("TICKER_PX_PER_SECOND=40f", shared)
        self.assertIn("RADAR_X=960f-BRAND_RIGHT_INSET-RADAR_SIZE/2f,RADAR_Y=59f", shared)
        self.assertIn("BRAND_RIGHT_INSET=35f", shared)
        self.assertIn("OledNewsChrome.brand(c,paint,elapsed,animated,g)",shared)
        self.assertIn("RadarLogoView.drawArtwork(c,logo,sweep,open,false)",source("OledNewsChrome.java"))
        self.assertIn("RADAR_PERIOD_MS=7200L", shared)
        self.assertIn("postInvalidateOnAnimation()", other)
        self.assertIn("private void drawIdentity(Canvas c,long elapsed,ArgosMapFrame frame)", other)
        self.assertIn("drawIdentity(c,elapsed,frame)", other)
        self.assertIn("BannerTimeline.page(elapsed,2)", other)

    def test_all_regional_notice_routes_use_the_original_seismic_banner(self):
        service = source("MonitorService.java")
        banner = source("Banner.java")
        quake = source("NewsBannerView.java")
        # Regional na tarja sismica original, na fila serial:
        # finished so no fim confirmado do slot+tail em L.
        self.assertIn("banner.showRegional(a,demo,replay,()->{", service)
        self.assertNotIn("compact.show(", service)
        self.assertNotIn("compact.showVoiceBrazil(", service)
        self.assertIn("new NewsBannerView(context,alert,demo,replay,true,TvBannerHost.config(context,alert))", banner)
        self.assertIn("new NewsBannerView(context,a,demo,replay,TvBannerHost.config(context,a))", banner)
        self.assertIn('if(regional)return "SISMO REGIONAL";', quake)
        self.assertIn("CompactNotice.DURATION_MS", banner)
        self.assertIn('if(a.compact)return "SISMO REGIONAL · ÁREA MONITORADA";', quake)
        self.assertIn("drawMap(c,index,elapsed,fadeElapsed)", quake)
        # Regional enfileirado nunca e cortado por outro aviso.
        self.assertNotIn("if(targetBannerActive){targetBannerActive=false;banner.hide();}", service)
        self.assertIn("regional na fila serial nao e cortado", service)
        self.assertIn("a.originLongitude=85.324;a.originLatitude=27.717", service)
        self.assertIn("if(!demo&&!replay)", service)
        # Som centralizado no Banner (toggle de tarjas): regional passa o
        # padrao REGIONAL (replay silencioso) e o Banner toca com exibicao
        # confirmada; MonitorService nao toca mais direto.
        self.assertIn("replay?null:TvSoundPattern.REGIONAL", banner)
        self.assertIn("TvSounds.play(context,sound)", banner)
        self.assertNotIn("TvSounds.play(this,TvSoundPattern.REGIONAL)", service)
        self.assertNotIn("ToneGenerator", service)

    def test_existing_scheduling_and_priorities_not_changed(self):
        weather = source("WeatherForecast.java")
        brent = source("BrentQuote.java")
        service = source("MonitorService.java")
        self.assertIn("static boolean due(long last,long now)", weather)
        self.assertIn("static boolean marketOpen", brent)
        # Agendamento/prioridade antigos substituidos pela fila
        # serial unica: FIFO, sem preempcao, fim confirmado.
        self.assertIn("queue.add(a);draining=true;if(activeReal==null)activeReal=a;", service)
        self.assertIn("display(a,false,false,()->{", service)
        self.assertNotIn("rain.hide();brent.hide();stopTarget()", service)
        self.assertIn("boolean overlay=banner.show(a,demo,replay,finished);", service)
        self.assertNotIn("voiceNotice", service)


if __name__ == "__main__":
    unittest.main()
