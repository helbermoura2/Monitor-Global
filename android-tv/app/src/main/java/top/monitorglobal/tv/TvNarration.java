package top.monitorglobal.tv;

import android.content.Context;
import android.media.*;
import android.os.*;
import android.content.res.AssetFileDescriptor;
import java.util.*;

/** Bundled Portuguese neural audio clips. No device TTS or runtime network. */
final class TvNarration {
 static final String PREF="newsNarration";
 private static final Handler MAIN=new Handler(Looper.getMainLooper());
 private static Session active;
 static final String REPLAY_PREF="newsNarrationReplay",VOICE_PREF="newsNarrationVoice",SUMMARY_PREF="newsNarrationSummary",SUMMARY_SPEED_PREF="narrationSummarySpeed";
 private static final java.util.Map<String,Long> LAST_SPOKEN=new java.util.HashMap<>();
 private static final long REPEAT_WINDOW_MS=90000;
 /** Alert priority: tsunami/extreme civil defense > seismic/civil severe > storm > routine. */
 static int priority(String clip){
  if(clip==null)return 0;
  if(clip.startsWith("tsunami_")||clip.equals("civil_extreme"))return 3;
  if(clip.equals("global")||clip.equals("brasil")||clip.equals("regional")||clip.startsWith("seismic_")||clip.equals("civil_severe"))return 2;
  if(clip.equals("storm")||clip.equals("hail"))return 1;
  return 0;
 }
 static boolean summaryEnabled(Context c){return Prefs.get(c).getBoolean(SUMMARY_PREF,true);}
 private static final java.util.Set<String> SUMMARY_COUNTRIES=new java.util.HashSet<>(java.util.Arrays.asList("CL","PE","AR","BO","CO","EC","VE","MX","US","CA","JP","ID","PH","TR","GR","IT","ES","PT","NZ","PG","SB","VU","FJ","TO","IN","NP","PK","AF","IR","IQ","RU","CN","TW","MM","TH","GT","CR","PA","DO","PR","HT","IS","AL","HR","RO","UA"));
 /**
  * Dynamic spoken summary fragments (Dora voice, Kokoro pf_dora, generated at build time),
  * played after the fixed category phrase: magnitude and place when a
  * fragment exists for it. Empty when there is no fixed phrase to follow.
  */
 static java.util.List<String> seismicSummary(Context c,Alert a,boolean demo,String phrase){
  java.util.List<String> out=new java.util.ArrayList<>();
  if(a==null||demo||phrase==null||phrase.isEmpty())return out;
  // Tsunami bulletins summarize the associated quake (magnitude + place).
  if("tsunami".equals(a.kind)&&a.companion!=null&&"earthquake".equals(a.companion.kind))a=a.companion;
  if(!"earthquake".equals(a.kind)&&!"tsunami".equals(a.kind))return out;
  if(!Double.isFinite(a.magnitude)||a.magnitude<0||a.magnitude>=11)return out;
  int whole=(int)Math.floor(a.magnitude),tenth=(int)Math.round((a.magnitude-whole)*10);
  if(tenth==10){whole++;tenth=0;}
  out.add("frag_mag_n"+whole);out.add("frag_virgula_n"+tenth);
  String place=null;
  if("BR".equalsIgnoreCase(a.countryCode)||"USGS_BR".equalsIgnoreCase(a.catalog)||"USP".equalsIgnoreCase(a.catalog)){
   try{BrazilGeoStates geo=BrazilGeoStates.load(c);BrazilGeoStates.State s=geo==null?null:geo.fromCoordinates(a.originLongitude,a.originLatitude);if(s!=null)place="frag_uf_"+s.uf.toLowerCase(java.util.Locale.ROOT);}catch(RuntimeException ignored){}
  }else if(a.countryCode!=null&&SUMMARY_COUNTRIES.contains(a.countryCode.toUpperCase(java.util.Locale.ROOT))){
   place="frag_pais_"+a.countryCode.toLowerCase(java.util.Locale.ROOT);
  }
  if(place!=null)out.add(place);
  // Depth is on the banner; speak it when the catalog reported it.
  if(Double.isFinite(a.depth)&&a.depth>=0&&a.depth<=700){
   out.add("frag_profundidade");numberFragments(out,(int)Math.round(a.depth));out.add("frag_quilometros");
  }
  return out;
 }
 static final String[] VOICES={"thiago","miro","razo"};
 static final String[] PHRASES={"Atenção. Tsunami. Ameaça internacional.","Breaking News. Argos Orbis.","Sismo no Brasil.","Sismo regional.","Atualização sísmica.","Nova estimativa de magnitude.","Atenção. Tsunami. Alerta vermelho.","Atenção. Tsunami. Alerta amarelo.","Atenção. Tsunami. Alerta laranja.","Atenção. Tsunami. Aviso encerrado.","Atenção. Tsunami. Sem ameaça para as regiões indicadas.","Situação de tsunami não confirmada.","Atenção. Tsunami. Boletim informativo.","Temperatura.","Chuva.","Previsão do tempo.","Storm Tracker.","Possibilidade de granizo.","Defesa Civil. Alerta severo.","Defesa Civil. Alerta extremo.","Cotações.","Resumo diário."};
 static String seismic(Alert a,boolean demo,boolean replay,boolean regional){
  if(a==null||demo)return "";
  Alert t="tsunami".equals(a.kind)?a:a.companion;
  if(t!=null&&"tsunami".equals(t.kind)){
   if(t==a||!"noThreat".equals(t.state)){
    String phrase;
    switch(t.state){case "threat":phrase="Atenção. Tsunami. Ameaça internacional.";break;case "warning":phrase="Atenção. Tsunami. Alerta vermelho.";break;case "watch":phrase="Atenção. Tsunami. Alerta amarelo.";break;case "advisory":phrase="Atenção. Tsunami. Alerta laranja.";break;case "ended":phrase="Atenção. Tsunami. Aviso encerrado.";break;case "noThreat":phrase="Atenção. Tsunami. Sem ameaça para as regiões indicadas.";break;case "unknown":phrase="Situação de tsunami não confirmada.";break;default:phrase="Atenção. Tsunami. Boletim informativo.";}
    return category(phrase,false,replay);
   }
  }
  if(!"earthquake".equals(a.kind))return "";
  if(a.revision!=null&&!a.revision.isEmpty())return category(a.revision.startsWith("Nova estimativa")?"Nova estimativa de magnitude.":"Atualização sísmica.",false,replay);
  if(regional)return category("Sismo regional.",false,replay);
  if("BR".equalsIgnoreCase(a.countryCode)||"USGS_BR".equalsIgnoreCase(a.catalog)||"USP".equalsIgnoreCase(a.catalog))return category("Sismo no Brasil.",false,replay);
  return a.magnitude>=6?category("Breaking News. Argos Orbis.",false,replay):"";
 }
 static String category(String words,boolean demo,boolean replay){return demo?"":replay?"replay:"+words:words;}
 static String civil(DefesaCivilSp.Notice notice,boolean demo,boolean replay){
  if(notice==null||demo)return "";
  if("Extreme".equalsIgnoreCase(notice.severity))return category("Defesa Civil. Alerta extremo.",false,replay);
  if("Severe".equalsIgnoreCase(notice.severity))return category("Defesa Civil. Alerta severo.",false,replay);
  return "";
 }

 private static String normalize(String s){
  if(s==null)return "";
  return java.text.Normalizer.normalize(s,java.text.Normalizer.Form.NFD)
   .replaceAll("\\p{M}","").toLowerCase(java.util.Locale.ROOT);
 }
 // Phenomenon keywords (normalized) -> fragment id. The earliest mention in
 // the notice message wins, so "Chuva forte ... condicao para granizo"
 // summarizes as chuva intensa, not granizo.
 private static final String[][] CIVIL_PHENOMENA={
  {"chuva intensa","chuva forte","chuva muito forte","temporal de chuva","frag_civil_chuva_intensa"},
  {"tempestade","temporal","frag_civil_tempestade"},
  {"vendaval","vento forte","ventos fortes","rajadas de vento","rajada de vento","frag_civil_vendaval"},
  {"granizo","frag_civil_granizo"},
  {"alagamento","enchente","inundacao","frag_civil_alagamento"},
  {"onda de calor","calor intenso","calor extremo","frag_civil_onda_de_calor"},
  {"baixa umidade","umidade baixa","umidade relativa baixa","frag_civil_baixa_umidade"},
  {"geada","frag_civil_geada"},
  {"onda de frio","frio intenso","frio extremo","frag_civil_onda_de_frio"},
  {"deslizamento","frag_civil_deslizamento"},
  {"incendio","frag_civil_incendio"},
  {"estiagem","seca","frag_civil_seca"},
  {"raios","descargas eletricas","frag_civil_raios"}
 };
 private static final String[][] CIVIL_STATES={
  {"acre","ac"},{"alagoas","al"},{"amapa","ap"},{"amazonas","am"},{"bahia","ba"},
  {"ceara","ce"},{"distrito federal","df"},{"espirito santo","es"},{"goias","go"},
  {"maranhao","ma"},{"mato grosso do sul","ms"},{"mato grosso","mt"},
  {"minas gerais","mg"},{"estado do para","pa"},{"paraiba","pb"},{"parana","pr"},
  {"pernambuco","pe"},{"piaui","pi"},{"rio de janeiro","rj"},
  {"rio grande do norte","rn"},{"rio grande do sul","rs"},{"rondonia","ro"},
  {"roraima","rr"},{"santa catarina","sc"},{"sao paulo","sp"},
  {"sergipe","se"},{"tocantins","to"}
 };
 /**
  * Dynamic spoken summary for severe/extreme civil-defense notices, played
  * after the fixed phrase: phenomenon (earliest keyword in the message) and
  * state when a fragment exists for them. Empty when neither is known, for
  * demos/simulations, or when there is no fixed phrase to follow.
  */
 static java.util.List<String> civilSummary(DefesaCivilSp.Notice notice,boolean demo,String phrase){
  java.util.List<String> out=new java.util.ArrayList<>();
  if(notice==null||demo||phrase==null||phrase.isEmpty())return out;
  if(!"Severe".equalsIgnoreCase(notice.severity)&&!"Extreme".equalsIgnoreCase(notice.severity))return out;
  String message=normalize(notice.message);
  // Interpret everything the notice says: every phenomenon mentioned, in
  // the order it appears (not only the first), then place, validity and
  // the main guidance when the text carries it. Nothing is invented: a
  // datum that did not come in the notice is simply not spoken.
  java.util.List<int[]> found=new java.util.ArrayList<>();
  java.util.List<String> phenomena=new java.util.ArrayList<>();
  for(String[] entry:CIVIL_PHENOMENA){
   int best=Integer.MAX_VALUE;
   for(int i=0;i<entry.length-1;i++){
    int at=message.indexOf(entry[i]);
    if(at>=0&&at<best)best=at;
   }
   if(best!=Integer.MAX_VALUE){found.add(new int[]{best,phenomena.size()});phenomena.add(entry[entry.length-1]);}
  }
  found.sort(java.util.Comparator.comparingInt(a->a[0]));
  int spoken=0;
  for(int[] hit:found){
   if(spoken>=4)break;
   if(spoken>0&&spoken==Math.min(found.size(),4)-1)out.add("frag_e");
   out.add(phenomena.get(hit[1]));spoken++;
  }
  String placeText=normalize((notice.area==null?"":notice.area)+" "+(notice.issuer==null?"":notice.issuer));
  for(String[] state:CIVIL_STATES){
   // Word-boundary-ish match so "para" does not fire inside other words.
   if(placeText.matches("(?s).*\\b"+java.util.regex.Pattern.quote(state[0])+"\\b.*")){
    out.add("frag_uf_"+state[1]);break;
   }
  }
  // Validity: only a plausible expiry window is spoken, in Brasilia time.
  if(notice.expires>946684800000L&&notice.expires>notice.sent&&notice.expires-notice.sent<=48L*3600000L){
   java.time.ZonedDateTime until=java.time.Instant.ofEpochMilli(notice.expires)
    .atZone(java.time.ZoneId.of("America/Sao_Paulo"));
   out.add("frag_valido_ate");numberFragments(out,until.getHour());
   out.add(until.getHour()==1?"frag_hora":"frag_horas");
   if(until.getMinute()>0){out.add("frag_e");numberFragments(out,until.getMinute());out.add("frag_minutos");}
  }
  // Main guidance, only when the notice itself says it (max two).
  int guidance=0;
  if(message.contains("abrigue")||message.contains("local seguro")){out.add("frag_orient_abrigo");guidance++;}
  if(guidance<2&&(message.contains("evite areas alagadas")||message.contains("nao atravesse")||message.contains("enxurrada"))){out.add("frag_orient_alagamento");guidance++;}
  if(guidance<2&&(message.contains("arvores")||message.contains("postes"))&&(message.contains("evite")||message.contains("afaste"))){out.add("frag_orient_arvores");guidance++;}
  if(guidance<2&&(message.contains("hidrate")||message.contains("beba agua")||message.contains("evite o sol")))out.add("frag_orient_calor");
  return out;
 }

 // ---- Dynamic summary for every banner point (fixed phrase + fragments) ----
 /** Portuguese number 0..999 as fragments: vinte e um, cento e cinco... */
 static void numberFragments(java.util.List<String> out,int n){
  if(n<0||n>999)return;
  if(n>=100){
   int h=n/100,rest=n%100;
   out.add(n==100?"frag_cem":"frag_n"+(h*100));
   if(rest>0){out.add("frag_e");numberFragments(out,rest);}
   return;
  }
  if(n<20){out.add("frag_n"+n);return;}
  // Compound numbers 21-79 are single composite clips ("quarenta e dois"
  // spoken as one phrase), not three spliced words.
  if(n<80&&n%10>0){out.add("frag_num_"+n);return;}
  out.add("frag_n"+(n/10*10));
  if(n%10>0){out.add("frag_e");out.add("frag_n"+(n%10));}
 }
 /** Decimal with two places: cinco vírgula quarenta e dois / zero cinco. */
 static void decimalFragments(java.util.List<String> out,double value){
  if(!Double.isFinite(value)||value<0||value>999.995)return;
  long cents=Math.round(value*100);
  numberFragments(out,(int)(cents/100));out.add("frag_virgula");
  int frac=(int)(cents%100);
  if(frac<10){out.add("frag_n0");out.add("frag_n"+frac);}
  else numberFragments(out,frac);
 }
 private static java.util.List<String> base(String phrase,boolean demo){
  return phrase==null||phrase.isEmpty()||demo?null:new java.util.ArrayList<>();
 }
 /** Storm/hail/potential: phenomenon + state. */
 static java.util.List<String> stormSummary(String phenomenon,BrazilGeoStates.State state,String phrase){
  java.util.List<String> out=base(phrase,false);if(out==null)return new java.util.ArrayList<>();
  if(phenomenon!=null)out.add(phenomenon);
  if(state!=null&&state.uf!=null)out.add("frag_uf_"+state.uf.toLowerCase(java.util.Locale.ROOT));
  return out;
 }
 static java.util.List<String> observationSummary(NationalStormClient.Observation point,String phrase){
  if(point==null)return new java.util.ArrayList<>();
  String phenomenon;
  switch(point.kind){
   case HAIL:phenomenon="frag_civil_granizo";break;
   case THUNDER:phenomenon="frag_trovoada";break;
   case VICINITY_THUNDER:phenomenon="frag_trovoada_proximidades";break;
   default:phenomenon="frag_raios_detectados";
  }
  return stormSummary(phenomenon,point.state,phrase);
 }
 /** Radar nucleus: state from the tracked cell coordinates. */
 static java.util.List<String> stormTrackSummary(Context c,double lat,double lon,String phrase){
  BrazilGeoStates.State state=null;
  try{BrazilGeoStates geo=BrazilGeoStates.load(c);if(geo!=null)state=geo.fromCoordinates(lon,lat);}catch(RuntimeException ignored){}
  return stormSummary("frag_nucleo_tempestade",state,phrase);
 }
 /**
  * Tracked storm cell: phenomenon + state, then heading, speed, trend and
  * the estimated arrival when the projection is confident. Municipality
  * names have no fragment, so only the destination state is spoken when it
  * differs from the current one. Low-confidence motion keeps the plain
  * occurrence summary.
  */
 static java.util.List<String> stormTrackSummary(Context c,StormTrack track,String phrase){
  if(track==null)return stormSummary("frag_nucleo_tempestade",null,phrase);
  BrazilGeoStates.State state=null;
  try{BrazilGeoStates geo=BrazilGeoStates.load(c);if(geo!=null)state=geo.fromCoordinates(track.lon,track.lat);}catch(RuntimeException ignored){}
  java.util.List<String> out=stormSummary("frag_nucleo_tempestade",state,phrase);
  StormProjection projection=track.projection;
  if(out.isEmpty()||projection==null||!projection.confident)return out;
  String[] headings={"frag_rumo_norte","frag_rumo_nordeste","frag_rumo_leste","frag_rumo_sudeste",
   "frag_rumo_sul","frag_rumo_sudoeste","frag_rumo_oeste","frag_rumo_noroeste"};
  out.add(headings[projection.cardinal]);
  numberFragments(out,(int)Math.round(projection.speedKmh));
  out.add("frag_km_hora");
  if(projection.trend>0)out.add("frag_intensificando");
  else if(projection.trend<0)out.add("frag_enfraquecendo");
  if(projection.hasCity()){
   out.add("frag_aproximacao_estimada");
   numberFragments(out,projection.etaMinutes);
   out.add("frag_minutos");
   if(projection.cityUf!=null&&(state==null||!projection.cityUf.equalsIgnoreCase(state.uf)))
    out.add("frag_uf_"+projection.cityUf.toLowerCase(java.util.Locale.ROOT));
  }
  return out;
 }
 /** Temperature banner is Liberdade, São Paulo: place + value + condition. */
 static java.util.List<String> weatherSummary(WeatherForecast.Summary weather,boolean demo,String phrase){
  java.util.List<String> out=base(phrase,demo);if(out==null||weather==null)return new java.util.ArrayList<>();
  java.util.regex.Matcher m=java.util.regex.Pattern.compile("(-?\\d+)").matcher(weather.temperatureValue==null?"":weather.temperatureValue);
  if(!m.find())return new java.util.ArrayList<>();
  int temp=Integer.parseInt(m.group(1));if(temp<-30||temp>60)return new java.util.ArrayList<>();
  out.add("frag_uf_sp");
  if(temp<0)out.add("frag_menos");
  numberFragments(out,Math.abs(temp));out.add("frag_graus");
  String condition=weather.conditionKey==null?"":weather.conditionKey;
  switch(condition){
   case "Clear":case "MostlyClear":out.add("frag_cond_ceu_limpo");break;
   case "PartlyCloudy":case "MostlyCloudy":case "Cloudy":out.add("frag_cond_nublado");break;
   case "Foggy":case "Haze":out.add("frag_cond_nevoeiro");break;
   case "Drizzle":out.add("frag_cond_garoa");break;
   case "Rain":out.add("frag_cond_chuva");break;
   case "HeavyRain":out.add("frag_cond_chuva_forte");break;
   case "Thunderstorms":case "StrongStorms":case "ScatteredThunderstorms":case "IsolatedThunderstorms":out.add("frag_cond_trovoadas");break;
   default:break;
  }
  // The banner also shows feels-like, humidity and wind: speak them too.
  Integer feels=intValue(weather.feelsValue,-30,60);
  if(feels!=null){out.add("frag_sensacao");if(feels<0)out.add("frag_menos");numberFragments(out,Math.abs(feels));out.add("frag_graus");}
  Integer humidity=intValue(weather.humidityValue,0,100);
  if(humidity!=null){out.add("frag_umidade");numberFragments(out,humidity);out.add("frag_por_cento");}
  Integer wind=intValue(weather.windValue,0,200);
  if(wind!=null){out.add("frag_vento");numberFragments(out,wind);out.add("frag_km_hora");}
  return out;
 }
 private static Integer intValue(String value,int min,int max){
  if(value==null)return null;
  java.util.regex.Matcher m=java.util.regex.Pattern.compile("(-?\\d+)").matcher(value);
  if(!m.find())return null;
  int n=Integer.parseInt(m.group(1));
  return n>=min&&n<=max?n:null;
 }
 /** Minute-rain banner (Liberdade): state/intensity or arrival estimate. */
 static java.util.List<String> rainSummary(RainForecast.Summary rain,boolean demo,String phrase){
  java.util.List<String> out=base(phrase,demo);if(out==null||rain==null)return new java.util.ArrayList<>();
  if("now".equals(rain.state)){
   String level=rain.level==null?"":rain.level;
   if(level.equals("fraca"))out.add("frag_chuva_fraca");
   else if(level.equals("moderada"))out.add("frag_chuva_moderada");
   else if(level.equals("forte"))out.add("frag_chuva_forte_agora");
   else if(level.equals("muito forte"))out.add("frag_chuva_muito_forte");
   else out.add("frag_chuva_agora");
   addRainDuration(out,rain);out.add("frag_uf_sp");return out;
  }
  if("soon".equals(rain.state)){
   out.add("frag_chuva_prevista");
   if(rain.arrivalMinutes>0&&rain.arrivalMinutes<=60){out.add("frag_em");numberFragments(out,rain.arrivalMinutes);out.add("frag_minutos");}
   addRainDuration(out,rain);out.add("frag_uf_sp");return out;
  }
  if("dry".equals(rain.state)){out.add("frag_sem_chuva");out.add("frag_uf_sp");return out;}
  if("evidence".equals(rain.state)){
   out.add("gauge".equals(rain.level)?"frag_chuva_medida":"frag_chuva_modelos");
   out.add("frag_uf_sp");return out;
  }
  return new java.util.ArrayList<>();
 }
 private static void addRainDuration(java.util.List<String> out,RainForecast.Summary rain){
  if(rain.durationMinutes>0&&rain.durationMinutes<=180){
   out.add("frag_duracao_estimada");numberFragments(out,rain.durationMinutes);out.add("frag_minutos");
  }
 }
 /** Daily forecast brief: min/max parsed from the exact banner text. */
 static java.util.List<String> forecastSummary(String title,String detail,String phrase){
  java.util.List<String> out=base(phrase,false);if(out==null||detail==null)return new java.util.ArrayList<>();
  java.util.regex.Matcher m=java.util.regex.Pattern.compile("Mín\\.\\s*(-?\\d+).*?máx\\.\\s*(-?\\d+)").matcher(detail);
  if(!m.find())return new java.util.ArrayList<>();
  int min=Integer.parseInt(m.group(1)),max=Integer.parseInt(m.group(2));
  if(min<-30||max>60||min>max)return new java.util.ArrayList<>();
  if(title!=null&&title.startsWith("Amanhã"))out.add("frag_amanha");
  else if(title!=null&&title.startsWith("Hoje"))out.add("frag_hoje");
  out.add("frag_uf_sp");out.add("frag_minima");
  if(min<0)out.add("frag_menos");numberFragments(out,Math.abs(min));
  out.add("frag_maxima");
  if(max<0)out.add("frag_menos");numberFragments(out,Math.abs(max));
  out.add("frag_graus");
  String text=normalize(detail);
  if(text.contains("tempestade"))out.add("frag_civil_tempestade");
  else if(text.contains("chuva"))out.add("frag_cond_chuva");
  else if(text.contains("nublado"))out.add("frag_cond_nublado");
  else if(text.contains("ensolarado")||text.contains("ceu limpo"))out.add("frag_cond_ceu_limpo");
  java.util.regex.Matcher chance=java.util.regex.Pattern.compile("(\\d{1,3})%").matcher(detail);
  if(chance.find()){int pct=Integer.parseInt(chance.group(1));if(pct>=10&&pct<=100){out.add("frag_chance_chuva");numberFragments(out,pct);out.add("frag_por_cento");}}
  return out;
 }
 /** Market: Brent and dollar, in banner order, each value + variation. */
 static java.util.List<String> marketSummary(BrentQuote brent,DollarQuote dollar,boolean demo,String phrase){
  java.util.List<String> out=base(phrase,demo);if(out==null)return new java.util.ArrayList<>();
  // The banner shows both columns; the summary must interpret both, not
  // only the dollar. A missing quote is skipped, never invented.
  if(brent!=null&&Double.isFinite(brent.price))quoteFragments(out,"frag_brent",brent.price,brent.percent);
  if(dollar!=null&&Double.isFinite(dollar.price))quoteFragments(out,"frag_dolar",dollar.price,dollar.percent);
  return out;
 }
 private static void quoteFragments(java.util.List<String> out,String name,double price,Double percent){
  out.add(name);decimalFragments(out,price);
  if(percent==null||!Double.isFinite(percent)){out.add("frag_variacao_indisponivel");return;}
  if(Math.abs(percent)<0.01){out.add("frag_sem_variacao");return;}
  if(Math.abs(percent)>50)return;
  out.add(percent>0?"frag_alta":"frag_baixa");decimalFragments(out,Math.abs(percent));out.add("frag_por_cento");
 }
 /** Daily seismic summary: full-day total (and M6+ count) or listed events. */
 static java.util.List<String> dailySummary(java.util.List<Alert> alerts,DailySeismicTotals totals,String phrase){
  java.util.List<String> out=base(phrase,false);if(out==null)return new java.util.ArrayList<>();
  if(totals!=null){
   if(totals.total>999){out.add("frag_mais_de");out.add("frag_mil");}
   else numberFragments(out,totals.total);
   out.add("frag_sismos_dia");
   if(totals.m6>0){numberFragments(out,Math.min(totals.m6,999));out.add("frag_magnitude_seis_mais");}
   if(totals.m5>0){numberFragments(out,Math.min(totals.m5,999));out.add("frag_magnitude_cinco");}
   if(totals.m4>0){numberFragments(out,Math.min(totals.m4,999));out.add("frag_magnitude_quatro");}
   return out;
  }
  if(alerts==null||alerts.isEmpty())return new java.util.ArrayList<>();
  numberFragments(out,Math.min(alerts.size(),999));out.add("frag_sismos");
  double best=Double.NaN;
  for(Alert a:alerts)if(a!=null&&Double.isFinite(a.magnitude)&&(Double.isNaN(best)||a.magnitude>best))best=a.magnitude;
  if(Double.isFinite(best)&&best>=0&&best<11){
   int whole=(int)Math.floor(best),tenth=(int)Math.round((best-whole)*10);
   if(tenth==10){whole++;tenth=0;}
   out.add("frag_maior_magnitude");out.add("frag_n"+whole);out.add("frag_virgula_n"+tenth);
  }
  return out;
 }
 static String voice(Context c){String name=Prefs.get(c).getString(VOICE_PREF,"thiago");for(String v:VOICES)if(v.equals(name))return v;return "thiago";}
 static int speedPercent(Context c,String v){return Math.max(70,Math.min(130,Prefs.get(c).getInt("narrationSpeed_"+v,90)));}
 // Dora (dynamic summary) has her own speed, independent of the announcer:
 // 0.70x-1.10x, default 0.90x, which reads less rushed than 1.0x.
 static int summarySpeedPercent(Context c){return Math.max(70,Math.min(110,Prefs.get(c).getInt(SUMMARY_SPEED_PREF,90)));}
 static int volume(Context c,String v){return Math.max(0,Math.min(100,Prefs.get(c).getInt("narrationVolume_"+v,85)));}
 static boolean enabled(Context c){return Prefs.get(c).getBoolean(PREF,false);}
 static boolean allowed(Context c,String text,boolean preview){return (preview|| (text.startsWith("replay:")?Prefs.get(c).getBoolean(REPLAY_PREF,enabled(c)):enabled(c)))&&volume(c,voice(c))>0;}
 static void announce(Context c,Object owner,String text,boolean preview){announce(c,owner,text,preview,null);}
 static void announce(Context c,Object owner,String text,boolean preview,java.util.List<String> summary){
  if(text==null||text.isEmpty()||!allowed(c,text,preview))return;
  String clip=clip(text);if(clip.isEmpty())return;
  int priority=priority(clip);long now=SystemClock.uptimeMillis();
  if(!preview&&priority<3){
   Long last=LAST_SPOKEN.get(clip);
   if(last!=null&&now-last<REPEAT_WINDOW_MS)return;
  }
  // A lower-priority banner never cuts an alert that is still speaking.
  if(active!=null&&!active.closed&&priority<active.priority)return;
  Context app=c.getApplicationContext();
  if(active!=null)active.close();
  java.util.List<String> fragments=summaryEnabled(app)&&summary!=null?summary:java.util.Collections.emptyList();
  Session session=new Session(app,owner,text,preview,priority,fragments);active=session;
  if(!preview)LAST_SPOKEN.put(clip,now);
  session.begin();
 }
 static void cancel(Object owner){if(active!=null&&active.owner==owner)active.close();}
 static void stop(){if(active!=null)active.close();}
 static String clip(String text){
  if(text==null)return "";
  if(text.startsWith("replay:"))text=text.substring(7);
  switch(text){
   case "Breaking News. Argos Orbis.":return "global";
   case "Sismo no Brasil.":return "brasil";
   case "Sismo regional.":return "regional";
   case "Atualização sísmica.":return "seismic_update";
   case "Nova estimativa de magnitude.":return "seismic_estimate";
   case "Atenção. Tsunami. Ameaça internacional.":return "tsunami_threat";
   case "Atenção. Tsunami. Alerta vermelho.":return "tsunami_warning";
   case "Atenção. Tsunami. Alerta amarelo.":return "tsunami_watch";
   case "Atenção. Tsunami. Alerta laranja.":return "tsunami_advisory";
   case "Atenção. Tsunami. Aviso encerrado.":return "tsunami_ended";
   case "Atenção. Tsunami. Sem ameaça para as regiões indicadas.":return "tsunami_no_threat";
   case "Situação de tsunami não confirmada.":return "tsunami_unknown";
   case "Atenção. Tsunami. Boletim informativo.":return "tsunami_info";
   case "Temperatura.":return "weather";
   case "Chuva.":return "rain";
   case "Previsão do tempo.":return "forecast";
   case "Storm Tracker.":return "storm";
   case "Possibilidade de granizo.":return "hail";
   case "Defesa Civil. Alerta severo.":return "civil_severe";
   case "Defesa Civil. Alerta extremo.":return "civil_extreme";
   case "Cotações.":return "market";
   case "Resumo diário.":return "summary";
   default:return "";
  }
 }
 static void refreshControls(Context c){Session s=active;if(s==null||!s.spoken||s.player==null||(!s.summaryClip&&!s.voice.equals(voice(c))))return;try{float level=volume(c,s.voice)/100f;s.player.setVolume(level,level);float speed=s.summaryClip?summarySpeedPercent(c)/100f:speedPercent(c,s.voice)/100f;s.player.setPlaybackParams(new PlaybackParams().allowDefaults().setSpeed(speed).setPitch(1f));}catch(RuntimeException ignored){s.status("O aparelho não aceitou o ajuste durante a reprodução; tente ouvir novamente.");}}
 static void interruptPlaying(){if(active!=null&&active.spoken)active.close();}
 private static final class Session {
  final Context c;final Object owner;final String text;final boolean preview;final AudioManager audio;final String voice;
  final int priority;final java.util.List<String> summary;int index;
  final long expires;
  MediaPlayer player,nextPlayer;
  boolean initialized,closed,spoken,summaryClip,nextPrepared;
  final Runnable trySpeak=this::speak,timeout=()->{status("Prazo de reprodução excedido.");close();};
  Session(Context c,Object owner,String text,boolean preview,int priority,java.util.List<String> summary){this.c=c;this.owner=owner;this.text=text;this.preview=preview;this.priority=priority;this.summary=summary;voice=TvNarration.voice(c);audio=c.getSystemService(AudioManager.class);expires=SystemClock.uptimeMillis()+(summary.isEmpty()?13000:40000);}
  void status(String message){Prefs.get(c).edit().putString("narrationStatus",message).apply();}
  boolean usable(){PowerManager p=c.getSystemService(PowerManager.class);return !closed&&active==this&&allowed(c,text,preview)&&(p==null||p.isInteractive())&&audio!=null&&audio.getStreamVolume(AudioManager.STREAM_MUSIC)>0;}
  void begin(){
   if(!usable()){status("Verifique o som, volume de mídia e tela ligada.");close();return;}
   String name=clip(text);
   if(name.isEmpty()){status("Categoria sem áudio gravado.");close();return;}
   status("Preparando narração integrada…");MAIN.postDelayed(timeout,summary.isEmpty()?13000:40000);
   prepareAsset("narration/"+voice+"/"+name+".mp3",preview?150:1600);
  }
  /** Fixed phrase first, then the dynamic summary fragments in sequence. */
  void prepareAsset(String asset,long delay){
   try(AssetFileDescriptor fd=c.getAssets().openFd(asset)){
    if(player==null)player=new MediaPlayer();else player.reset();
    player.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
    player.setDataSource(fd.getFileDescriptor(),fd.getStartOffset(),fd.getLength());
    initialized=false;spoken=false;
    player.setOnPreparedListener(p->{if(closed||p!=player)return;initialized=true;MAIN.postDelayed(trySpeak,delay);});
    player.setOnCompletionListener(p->{if(closed||p!=player)return;next();});
    player.setOnErrorListener((p,what,extra)->{if(!closed){status("Falha na reprodução de mídia: "+what+"/"+extra);close();}return true;});
    player.prepareAsync();
   }catch(Exception unavailable){
    // A missing summary fragment must not silence the fixed phrase already heard.
    if(index<summary.size())next();else{status("Não foi possível abrir o áudio integrado.");close();}
   }
  }
  // Pre-prepare the next summary fragment while the current clip plays:
  // resetting + prepareAsync per fragment left 0.3-0.9s of dead air
  // between fragments on the TV, however tight the audio edges were.
  void prepareNext(){
   if(closed||nextPlayer!=null||index>=summary.size())return;
   String fragment=summary.get(index);
   try(AssetFileDescriptor fd=c.getAssets().openFd("narration/dora/"+fragment+".mp3")){
    MediaPlayer upcoming=new MediaPlayer();
    upcoming.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
    upcoming.setDataSource(fd.getFileDescriptor(),fd.getStartOffset(),fd.getLength());
    nextPrepared=false;
    upcoming.setOnPreparedListener(mp->{if(closed)return;if(mp==nextPlayer)nextPrepared=true;else if(mp==player){initialized=true;MAIN.postDelayed(trySpeak,15);}});
    upcoming.setOnCompletionListener(mp->{if(closed||mp!=player)return;next();});
    upcoming.setOnErrorListener((mp,what,extra)->{if(mp==nextPlayer){try{mp.release();}catch(RuntimeException ignored){}nextPlayer=null;nextPrepared=false;}else if(!closed){status("Falha na reprodução de mídia: "+what+"/"+extra);close();}return true;});
    nextPlayer=upcoming;
    upcoming.prepareAsync();
   }catch(Exception unavailable){
    // Skip a missing fragment without silencing the rest of the summary.
    index++;prepareNext();
   }
  }
  void next(){
   if(closed)return;
   if(nextPlayer!=null){
    if(player!=null){try{player.release();}catch(RuntimeException ignored){}}
    player=nextPlayer;nextPlayer=null;index++;summaryClip=true;spoken=false;
    initialized=nextPrepared;nextPrepared=false;
    if(initialized)MAIN.postDelayed(trySpeak,15);
    return;
   }
   if(index<summary.size()){String fragment=summary.get(index++);summaryClip=true;prepareAsset("narration/dora/"+fragment+".mp3",15);}
   else{status("Áudio integrado reproduzido.");close();}
  }
  void speak(){
   if(!usable()||!initialized||spoken||SystemClock.uptimeMillis()>expires-1200){status("Narração cancelada: áudio indisponível ou prazo excedido.");close();return;}
   if(TvSounds.playing()){MAIN.postDelayed(trySpeak,150);return;}
   try{
    // No audio-focus request: AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK told the
    // TV to lower whatever the user is watching while the voice plays.
    // The clip is short; it mixes over the stream at its own level instead.
    float level=TvNarration.volume(c,voice)/100f;player.setVolume(level,level);
    // Summary fragments use Dora's own speed setting (default 0.90x,
    // pitch preserved); the announcer speed only drives the fixed phrase.
    float speed=summaryClip?summarySpeedPercent(c)/100f:speedPercent(c,voice)/100f;
    try{player.setPlaybackParams(new PlaybackParams().allowDefaults().setSpeed(speed).setPitch(1f));}catch(RuntimeException ignored){status("Velocidade personalizada indisponível neste aparelho.");}
    spoken=true;player.start();status("Reproduzindo voz integrada.");prepareNext();
   }catch(RuntimeException error){status("Falha ao iniciar a reprodução de mídia.");close();}
  }
  void close(){
   if(closed)return;closed=true;MAIN.removeCallbacks(trySpeak);MAIN.removeCallbacks(timeout);
   if(player!=null){try{player.release();}catch(RuntimeException ignored){}player=null;}
   if(nextPlayer!=null){try{nextPlayer.release();}catch(RuntimeException ignored){}nextPlayer=null;}
   if(active==this)active=null;
  }
 }
}
