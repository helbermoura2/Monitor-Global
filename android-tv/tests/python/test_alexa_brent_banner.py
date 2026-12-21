"""A voice Brent request must never end as a temporary query-status card only."""
from pathlib import Path
import unittest

ROOT=Path(__file__).resolve().parents[3]
JAVA=ROOT / "android-tv/app/src/main/java/top/monitorglobal/tv"
CORE=ROOT / "android-core/src/main/java/top/monitorglobal/tv"


def source(name):
    path=JAVA/name
    if not path.exists():
        path=CORE/name
    return path.read_text(encoding="utf-8")


class AlexaBrentNewsroomTest(unittest.TestCase):
    def test_manual_alexa_brent_always_renders_market_outcome(self):
        b=source("BrentMonitor.java")
        overlay=source("BrentOverlay.java")
        tv=source("TvBroadcastInfoView.java")
        # Dolar sem cotacao recente entra com a ultima conhecida
        # rotulada FECHADO (usdState/shownDollarState), nunca some
        # da tarja deixando so o Brent (domingo 21h15).
        assert 'overlay.showUnavailable(usd,brentState,usdState)' in b
        assert 'showMarket(previous,usd,brentState,usdState,false)' in b
        assert 'overlay.showMarket(valid,shownDollar,valid.session,shownDollarState,false)' in b
        assert 'previousDollar(current)' in b
        assert 'staleDollarState(current)' in b
        assert 'banner.showMarket(null,dollar,' in overlay
        assert 'sem cotação confirmada' in b
        assert 'sem cotação confirmada' in tv
        assert 'manualDisplayUntil=SystemClock.elapsedRealtime()+BrentQuote.DISPLAY+800' in b
        assert 'if(onPresented!=null)onPresented.run()' in b

    def test_no_corner_hud_exists_even_during_network_lookup(self):
        service=source("MonitorService.java")
        banner=source("Banner.java")
        brent=source("BrentMonitor.java")
        overlay=source("BrentOverlay.java")
        tv=source("TvBroadcastInfoView.java")
        self.assertNotIn("voiceNotice",service)
        self.assertNotIn("VoiceStatusOverlay",service)
        self.assertIn("brent.setFeedback(message->Prefs.status(",service)
        # Fila serial: voz entra na tarja padronizada e o finished
        # avanca a fila no fim confirmado (nada atropela).
        self.assertIn("banner.showVoiceStatus(title,detail,duration,this::stopIfIdle)",service)
        self.assertIn("overlay.showPending()",brent)
        self.assertIn("banner.showMarketPending(65000L",overlay)
        self.assertIn("TvBroadcastInfoView.marketPending(context,TvBannerHost.config(context))",banner)
        self.assertIn("CONSULTANDO COTAÇÃO REAL",tv)
        self.assertNotIn('voiceInfo("Consulta do Brent"',service)

    def test_source_fallback_progress_never_claims_fabricated_price(self):
        code=source("BrentMonitor.java")
        self.assertIn('Verificando diretamente no Yahoo Finance',code)
        self.assertIn('Brent consultado. Verificando a cotação do dólar',code)
        self.assertIn('boolean brentValid=BrentQuote.parse(result',code)
        self.assertIn('if(!externalReader&&(forexOpen||brentValid||manual&&closedSession))',code)
        self.assertIn('yahooFxLastSlot',code)
        self.assertIn('forexRegular(now)',code)
        self.assertIn('DollarQuote.fromYahoo(raw,now)',code)
        self.assertNotIn('MarketDOLWidget',code)
        self.assertIn('sem valor inventado',code)


if __name__=='__main__':
    unittest.main()
