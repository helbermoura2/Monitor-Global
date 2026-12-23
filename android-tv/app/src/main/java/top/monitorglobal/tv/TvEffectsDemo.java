package top.monitorglobal.tv;

import android.content.Context;
import android.view.View;
import java.util.Arrays;

/** Local, silent and visibly fictitious fixtures. Never enters the real feed/notification queue. */
final class TvEffectsDemo {
 private TvEffectsDemo(){}
 static Alert quake(boolean brazil,boolean regional){
  return quake(brazil,regional,System.currentTimeMillis());
 }
 static Alert quake(boolean brazil,boolean regional,long now){
  Alert a=new Alert("EFFECTS-DEMO","earthquake","demo",brazil?"M3,8 · Jacobina, Bahia, Brasil":regional?"M5,4 · Katmandu, Nepal":"M6,8 · Honshu, Japão","SIMULAÇÃO · NÃO É ALERTA REAL","earthquake",now,now,false);
  a.magnitude=brazil?3.8:regional?5.4:6.8;a.depth=12;a.countryCode=brazil?"BR":regional?"NP":"JP";
  a.source="SIMULAÇÃO";a.originLongitude=brazil?-40.516:regional?85.324:141.4;
  a.originLatitude=brazil?-11.181:regional?27.717:38.1;a.compact=regional;
  if(regional)a.targetArea="Katmandu · Nepal";
  return a;
 }
 static View create(Context c,TvEffectsController.EffectsCategory category){
  return create(c,category,System.currentTimeMillis());
 }
 /** Mesmo instante em todas as renderizacoes: o teste de layout
  *  assentado compara modos pixel a pixel e a hora/data do corpo
  *  vem do issuedAt do fixture -- com now novo por render, uma
  *  virada de minuto entre baseline e SOFT mudava o texto da hora
  *  e o pixel assentado diferia sem regressao visual (TSUNAMI/SOFT
  *  esperado cinza do antialias, veio preto). */
 static View create(Context c,TvEffectsController.EffectsCategory category,long now){
  RainForecast.Summary rain=new RainForecast.Summary("now","fraca","Chuva estimada · SIMULAÇÃO",1.2,3.2,"Término estimado em ~35 min",now,now+600000,true,0,35,35,4.5,"Duração estimada: ~35 min");
  WeatherForecast.Summary weather=new WeatherForecast.Summary("22°C","Nublado · SIMULAÇÃO","Vento 12 km/h","Umidade 81%","SIMULAÇÃO",now+600000,false,"22°C","23°C","81%","12 km/h","19 km/h","Cloudy");
  switch(category){
   case GLOBAL_M6:return new NewsBannerView(c,quake(false,false,now),true,false,TvBannerHost.config(c));
   case BRAZIL:{Alert brazil=quake(true,false,now);return new BrazilNationalBannerView(c,brazil,true,false,TvBannerHost.config(c,brazil));}
   case REGIONAL:return new NewsBannerView(c,quake(false,true,now),true,false,true,TvBannerHost.config(c));
   case TSUNAMI:return new NewsBannerView(c,DemoAlerts.create("tsunami",now).get(0),true,false,TvBannerHost.config(c));
   case WEATHER:return TvBroadcastInfoView.weather(c,null,weather,true,TvBannerHost.config(c));
   case RAIN:return TvBroadcastInfoView.rain(c,rain,weather,true,TvBannerHost.config(c));
   case MARKET:return TvBroadcastInfoView.market(c,
     new BrentQuote(87.34,84.60,2.74,3.24,now,"SIMULAÇÃO",MarketState.unknown(),
      new double[]{84.6,85.1,84.9,85.8,86.2,85.9,86.7,87.0,86.8,87.34}),
     new DollarQuote(5.6733,-.088,-1.53,now,"SIMULAÇÃO",MarketState.unknown(),
      new double[]{5.76,5.74,5.75,5.71,5.72,5.69,5.70,5.68,5.69,5.6733}),
     true,TvBannerHost.config(c));
   case SUMMARY:return NewsBannerView.simulationSummary(c,Arrays.asList(quake(false,false,now),quake(true,false,now)),TvBannerHost.config(c));
   case SATELLITE:return TvBroadcastInfoView.satelliteDemo(c,TvBannerHost.config(c));
   case CIVIL:return TvBroadcastInfoView.civilAlert(c,
     new DefesaCivilSp.Notice("EFFECTS-CIVIL-DEMO","ARGOS ORBIS · TESTE FICTÍCIO",
       "SIMULAÇÃO DE ALERTA SEVERO da Defesa Civil. Não é uma emergência real.",
       "Severe",now,now+20000),true,TvBannerHost.config(c));
   default:{
    // Narracao SIMULADA e rotulada: barras vivas p/ julgamento;
    // fora do laboratorio, barra so com narracao de verdade.
    TvBroadcastInfoView voice=TvBroadcastInfoView.voiceStatus(c,
     "SIMULAÇÃO · CONSULTA POR VOZ",
     "Narração simulada do laboratório · sem consulta nem alerta real",
     TvBannerHost.config(c));
    voice.narratingSource(()->true);
    return voice;}
  }
 }
 /** Fixtures extras do Laboratorio (tarjas vivas): todas as
  *  categorias reais julgaveis em FULL/SOFT/OFF, sempre ficticias
  *  e rotuladas, fora da fila real. */
 static View createIconFixture(Context c,int fixture){
  long now=System.currentTimeMillis();
  switch(fixture){
   case 0:{ // Tempestade: raio, nao chuva
    WeatherForecast.Summary storm=new WeatherForecast.Summary("24°C",
     "Trovoadas · SIMULAÇÃO","Vento 30 km/h","Umidade 90%","SIMULAÇÃO",
     now+600000,true,"24°C","25°C","90%","30 km/h","72 km/h",
     "Thunderstorms");
    return TvBroadcastInfoView.weather(c,null,storm,true,TvBannerHost.config(c));}
   case 1: // Granizo
    return TvBroadcastInfoView.hailForecast(c,-23.55,-46.63,
     "Modelo fictício · SIMULAÇÃO",now,null,null,TvBannerHost.config(c));
   case 2: // Defesa Civil EXTREMO (variante cheia, régua dupla)
    return TvBroadcastInfoView.civilAlert(c,
     new DefesaCivilSp.Notice("EFFECTS-CIVIL-EXTREME-DEMO",
      "ARGOS ORBIS · TESTE FICTÍCIO",
      "SIMULAÇÃO DE ALERTA EXTREMO da Defesa Civil. Não é uma emergência real.",
      "Extreme",now,now+20000),true,TvBannerHost.config(c));
   case 3: // Boletim do tempo
    return TvBroadcastInfoView.dailyWeather(c,
     "BOLETIM DO TEMPO · SIMULAÇÃO",
     "Liberdade · São Paulo – SP · 31°C, sensação 33°C\n"
      +"Umidade 58% · vento 14 km/h · rajadas 29 km/h · dados fictícios",
     TvBannerHost.config(c));
   case 4: // Potencial severo
    return TvBroadcastInfoView.potentialForecast(c,-23.55,-46.63,
     "Modelo fictício · SIMULAÇÃO",now,null,null,TvBannerHost.config(c));
   case 5: // Observado: raios GOES-19
    return TvBroadcastInfoView.weatherObservation(c,true,
     "RAIOS OBSERVADOS · SIMULAÇÃO","SP","",now-600000,now,42,
     null,null,TvBannerHost.config(c));
   case 6:{ // Nucleo de chuva observado (storm, sem imagem real)
    ArgosMapFrame frame=new ArgosMapFrame(null,null,now,
     InfraredPlan.SOUTHEAST,ArgosMapFrame.Source.STORM,"SIMULAÇÃO",
     false,null,0,0);
    frame.stormPeakDbz=54;frame.stormPreviousAt=now-600000;
    frame.stormMovementText="deslocamento fictício p/ leste";
    frame.stormHailSignal=true;frame.stormPlace="São Paulo · SIMULAÇÃO";
    return TvBroadcastInfoView.satellite(c,frame,"",TvBannerHost.config(c));}
   case 7: // Cotações no L: titulo vivo + grafico da serie ficticia
    return TvBroadcastInfoView.marketHeadline(c,true,
     TvBannerHost.config(c),
     new double[]{5.76,5.74,5.75,5.71,5.72,5.69,5.70,5.68,5.69,5.6733},1);
   case 8:{ // Resumo com totais do dia contando no rodape
    String day=new java.text.SimpleDateFormat("yyyy-MM-dd",
     java.util.Locale.ROOT).format(new java.util.Date(now));
    try{
     return NewsBannerView.simulationSummaryTotals(c,
      Arrays.asList(quake(false,false,now),quake(true,false,now)),day,
      new DailySeismicTotals(day,128,1,4,37,86,false),
      TvBannerHost.config(c));
    }catch(org.json.JSONException e){
     return NewsBannerView.simulationSummary(c,
      Arrays.asList(quake(false,false,now),quake(true,false,now)),
      TvBannerHost.config(c));}}
   default:{ // Chuva ambiente da tarja (rota chuva do L)
    RainForecast.Summary rain=new RainForecast.Summary("now","moderada",
     "Chuva estimada · SIMULAÇÃO",8.0,18.0,"Término estimado em ~40 min",
     now,now+600000,true,0,40,40,12.5,"Duração estimada: ~40 min");
    return TvBroadcastInfoView.rain(c,rain,null,true,
     TvBannerHost.config(c).toBuilder().rainAmbient(true).build());}
  }
 }
 static long iconFixtureDuration(int fixture){
  return fixture==1||fixture==4?15000:fixture==8?20000:15000;
 }
 static final int ICON_FIXTURES=10;
 static long duration(TvEffectsController.EffectsCategory category){
  switch(category){case CIVIL:return BannerTimeline.CIVIL_MAX_MS;
   case REGIONAL:case WEATHER:case SATELLITE:return 15000;
   case RAIN:case MARKET:return 12000;case VOICE:return 6000;
   case SUMMARY:return BannerTimeline.summaryTotalDuration(2,android.animation.ValueAnimator.areAnimatorsEnabled());
   default:return 20000;}
 }
}
