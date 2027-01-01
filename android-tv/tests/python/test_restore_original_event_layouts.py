"""Regression contract: all TV data columns retained in the approved OLED news layout.

Shortened top badges preserve real market/weather data, event map, footer
totals and shared official Argos artwork.
"""
import pathlib
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[2] / "app" / "src" / "main" / "java" / "top" / "monitorglobal" / "tv"
CORE = pathlib.Path(__file__).resolve().parents[3] / "android-core" / "src" / "main" / "java" / "top" / "monitorglobal" / "tv"
WEATHER = (CORE / "TvBroadcastInfoView.java").read_text(encoding="utf-8")
SEISMIC = (CORE / "NewsBannerView.java").read_text(encoding="utf-8")
CHROME = (CORE / "BroadcastVisuals.java").read_text(encoding="utf-8")
BANNER = (ROOT / "Banner.java").read_text(encoding="utf-8")
RAIN_FACTS = (CORE / "RainBannerContent.java").read_text(encoding="utf-8")


class OriginalEventLayoutsTest(unittest.TestCase):
    def test_temperature_has_four_separate_information_columns(self):
        for piece in (
            'eventCategory(c,"TEMPO","LIBERDADE · SP")',
            'primary(c,weather==null?"—":counted(weather.temperatureValue,elapsed),124,39,',
            'categoryIcon(c,0,251,42,30,elapsed)',
            'stagger(c,sky,290,58,',
            'label(c,detail,290,84,',
            'metric(c,1,weather==null?"—":weather.humidityValue,"UMIDADE",492,elapsed)',
            'metric(c,2,weather==null?"—":weather.windValue,weather==null?"VENTO · N/D":"VENTO · "+weather.windDirection,603,elapsed)',
            'metric(c,3,weather==null?"—":weather.gustValue,"RAJADAS",712,elapsed)',
        ):
            self.assertIn(piece, WEATHER)

    def test_rain_restores_original_icons_and_three_metric_columns(self):
        for piece in (
            'eventCategory(c,facts.topic,"LIBERDADE · SP")',
            'categoryIcon(c,0,127,41,28,elapsed)',
            'stagger(c,facts.headline,165,60,23,',
            'label(c,counted(facts.end,elapsed),127,86,16,',
            # Rotulos vem dos fatos (previsao ou alarme de radar da
            # Liberdade); estrutura/posicoes da tarja oficial intactas.
            'metric(c,1,facts.amount,facts.amountLabel,430,elapsed)',
            'metric(c,2,facts.rate,facts.rateLabel,558,elapsed)',
            'metric(c,3,facts.duration,facts.durationCaption,704,elapsed)',
        ):
            self.assertIn(piece, WEATHER)
        for piece in (
            # Chuva por previsao: rotulos originais, sem mudar nada.
            'amountLabel="PRÓXIMOS 60 MIN";rateLabel="INTENSIDADE ESTIMADA";',
            # Alarme: mesmos tres metricos, fatos do eco de radar.
            'topic="ALARME DE CHUVA";',
            '"ECO NO RADAR · PODE NÃO CHOVER NO SOLO"',
            '"ECO MAIS PRÓXIMO · "',
            'rateLabel="INTENSIDADE DO ECO";',
            'areaLabel="ÁREA DO ECO";',
            'durationLabel="CHEGADA ESTIMADA";durationCaption=durationLabel;',
        ):
            self.assertIn(piece, RAIN_FACTS)

    def test_market_retains_independent_quote_columns(self):
        # Fundo limpo/cotacoes em painel proprio (Helber, 2026-12-18)
        # e diagramacao simetrica dos cards (Helber, 2026-12-20: os
        # cards nao pareciam diagramados): os dois rotulos na MESMA
        # linha de cima (MARKET_LABEL_BASELINE), preco+pilula no meio,
        # referencia+grafico embaixo, grafico nunca atras dos numeros.
        # Colunas independentes e intencao da guarda intactas.
        for piece in (
            'static final float MARKET_LABEL_BASELINE=44f;',
            'stagger(c,"BRENT",MARKET_BRENT_LABEL_X,MARKET_LABEL_BASELINE',
            'stagger(c,"DÓLAR USD/BRL",MARKET_DOLLAR_X,MARKET_LABEL_BASELINE',
            'brent==null?"US$ —":counted("US$ "+amount(brent.price),elapsed)',
            'dollar==null?"R$ —":counted("R$ "+fxAmount(dollar.price),elapsed)',
            'marketHeaderStatus(brentSession)',
            'marketHeaderStatus(dollarSession)',
            'BrentQuote.reference(brent.at)',
            'BrentQuote.reference(dollar.at)',
        ):
            self.assertIn(piece, WEATHER)

    def test_satellite_and_voice_restore_prior_display_order(self):
        for piece in (
            'eventCategory(c,"SATÉLITE","GOES-EAST")',
            'stagger(c,frame==null?(mapLoading()?"CONSULTANDO FONTES":"IMAGEM INDISPONÍVEL"):"GOES-EAST · "+frame.scope.name,142,',
            'eventCategory(c,modelIngredient?"MODELO":dailyWeatherText!=null?"PREVISÃO":"CONSULTA",dailyWeatherText!=null?"OPEN-METEO":"POR VOZ")',
            'stagger(c,voiceTitle,170,',
            'label(c,voiceDetail,170,88,16,',
        ):
            self.assertIn(piece, WEATHER)

    def test_sismos_tsunami_replay_and_summary_have_original_caption_space(self):
        # Limite de conteudo derivado da geometria da tarja (borda
        # parametrizada, Helber 2026-12-19); no default 925 vale
        # CONTENT_RIGHT_LIMIT, mesma intencao de clip.
        self.assertIn('c.clipRect(0,31,geo.contentRight,BroadcastVisuals.FOOTER_TOP)', SEISMIC)
        # Caption no mesmo espaco/geometria de sempre, agora com
        # stagger vivo das letras (sismo vivo premium).
        self.assertIn('TarjaViva.drawStaggerText(c,paint,p.caption,HEADLINE_X,45,13,11.5f,', SEISMIC)
        self.assertIn('drawHeadline(c,p,elapsed,width,size)', SEISMIC)
        self.assertIn('drawPage(c,pages[index],elapsed,255,0)', SEISMIC)
        self.assertIn('else if(a.kind.equals("tsunami"))', SEISMIC)
        # Magnitude no mesmo centro, baseline sismica propria e
        # SEM halo/icone atras do numero (Helber, 2026-12-18).
        self.assertNotIn('magnitudeHalo(', SEISMIC)
        self.assertIn('centerText(c,countedMagnitude(p,elapsed),BroadcastVisuals.EVENT_CENTER_X,BroadcastVisuals.SEISMIC_MAGNITUDE_BASELINE,36,', SEISMIC)
        self.assertIn('SEISMIC_MAGNITUDE_BASELINE=79f', CHROME)
        self.assertIn('OledNewsChrome.tab(c,paint,badgeLabel(),false,geo)', SEISMIC)

    def test_shared_vertical_alignment_is_used_for_weather_rain_market_satellite_voice(self):
        self.assertIn("BroadcastVisuals.centeredBodyBaseline(p,brand,chosen)", WEATHER)
        self.assertIn("BODY_VISUAL_CENTER_Y=61f", CHROME)
        self.assertIn("EVENT_CENTER_X=68f,EVENT_MAGNITUDE_BASELINE=72f", CHROME)
        self.assertIn('BroadcastVisuals.eventCategory(c,p,brand,title,caption', WEATHER)
        self.assertIn('BroadcastVisuals.eventCategory(c,paint,brand,"TSUNAMI"', SEISMIC)
        for phrase in ('eventCategory(c,"TEMPO"', 'eventCategory(c,"SATÉLITE"', 'eventCategory(c,modelIngredient?"MODELO":dailyWeatherText!=null?"PREVISÃO":"CONSULTA"', 'eventCategory(c,facts.topic,'):
            self.assertIn(phrase, WEATHER)
        self.assertIn("YAHOO · USD/BRL · CÂMBIO", WEATHER)
        self.assertNotIn("MarketDOLWidget", WEATHER)

    def test_header_footer_and_position_stay_as_pre_redesign(self):
        self.assertIn('BREAKING_WIDTH=190f,FOOTER_TOP=94f,FOOTER_HEIGHT=32f', CHROME)
        self.assertNotIn('newsroomBody(', CHROME)
        # Base na geometria da tarja (borda da coluna, Helber
        # 2026-12-19); mesma base OLED de sempre.
        self.assertIn('OledNewsChrome.base(c,p,geo)', WEATHER)
        skin=(CORE / "OledNewsChrome.java").read_text(encoding="utf-8")
        self.assertIn('static final int OLED=Color.BLACK', skin)
        self.assertIn('static final float LEFT=8f', skin)
        self.assertIn('p.y=dp(32)-dp(TRAVEL_DP)', BANNER)
        self.assertIn('int bannerWidthPercent=requestedWidth==92?96:requestedWidth', BANNER)


if __name__ == "__main__":
    unittest.main()
