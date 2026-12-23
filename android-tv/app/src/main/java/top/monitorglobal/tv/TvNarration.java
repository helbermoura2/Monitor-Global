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
 static final String REPLAY_PREF="newsNarrationReplay",VOICE_PREF="newsNarrationVoice",SUMMARY_PREF="newsNarrationSummary",SUMMARY_SPEED_PREF="narrationSummarySpeed",SUMMARY_SERVER_PREF="narrationSummaryServer";
 // Narracao por tipo (ordem do Helber, 2026-12-22/23): seis chaves
 // independentes, todas ligadas por padrao, por cima da chave geral
 // (ao vivo) e da de replays. Desligar Severo/extremo -- o tipo que
 // cansa quando vem muito alerta -- NAO silencia sismo, tsunami,
 // temperatura, cotacoes nem chuva/tempestades.
 static final String TYPE_SEVERE_EXTREME="narrationTypeSevereExtreme",
  TYPE_EARTHQUAKE="narrationTypeEarthquake",
  TYPE_TSUNAMI="narrationTypeTsunami",
  TYPE_TEMPERATURE="narrationTypeTemperature",
  TYPE_MARKET="narrationTypeMarket",
  TYPE_RAIN_STORM="narrationTypeRainStorm";
 static final String[] TYPE_KEYS={TYPE_SEVERE_EXTREME,TYPE_EARTHQUAKE,
  TYPE_TSUNAMI,TYPE_TEMPERATURE,TYPE_MARKET,TYPE_RAIN_STORM};
 static final String[] TYPE_LABELS={
  "Severo e extremo · Defesa Civil, cell broadcast e CGE",
  "Sismo · inclui o resumo sísmico diário",
  "Tsunami",
  "Temperatura · inclui a previsão do tempo",
  "Cotações · Brent e dólar",
  "Chuva e tempestades · inclui alarme da Liberdade e granizo"};
 /** Chave do tipo da frase, ou null se a frase nao tem tipo proprio. */
 static String typeKey(String text){
  if(text==null)return null;
  String phrase=text.startsWith("replay:")?text.substring(7):text;
  // CGE nao tem frase fixa gravada: fala so o resumo da Camila.
  if("Estado de criticidade.".equals(phrase))return TYPE_SEVERE_EXTREME;
  switch(clip(phrase)){
   case "civil_severe":case "civil_extreme":return TYPE_SEVERE_EXTREME;
   case "global":case "brasil":case "regional":
   case "seismic_update":case "seismic_estimate":case "summary":
    return TYPE_EARTHQUAKE;
   case "weather":case "forecast":return TYPE_TEMPERATURE;
   case "market":return TYPE_MARKET;
   case "rain":case "storm":case "hail":return TYPE_RAIN_STORM;
   default:
    return clip(phrase).startsWith("tsunami_")?TYPE_TSUNAMI:null;
  }
 }
 static boolean typeEnabled(Context c,String text){
  String key=typeKey(text);
  return key==null||Prefs.get(c).getBoolean(key,true);
 }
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
 static boolean summaryServerEnabled(Context c){return Prefs.get(c).getBoolean(SUMMARY_SERVER_PREF,true);}
 // Whole-sentence neural voice (Camila, Amazon Polly) via the Argos
 // Worker /tts endpoint, which already serves the website with cache and
 // a monthly character budget. The AWS key lives only as a Worker secret;
 // nothing secret ships in the APK. Offline/timeout/error falls back to
 // the bundled Dora fragments below.
 static final String SUMMARY_TTS_URL="https://black-sky-9ba0.terrestre.workers.dev/tts";
 // Fragment id -> spoken words, mirroring FRAGMENTS in
 // android-tv/tools/generate_news_narration.py, so the TV can send the
 // complete summary sentence to the server instead of splicing clips.
 private static final java.util.Map<String,String> FRAGMENT_TEXT=new java.util.HashMap<>();
 static{
  String[] pairs={
   "frag_alta","alta de","frag_amanha","Amanhã","frag_aproximacao_estimada","aproximação estimada em","frag_baixa","baixa de",
   "frag_brent","Brent","frag_cem","cem","frag_chance_chuva","chance de chuva","frag_chuva_agora","Chuva agora",
   "frag_chuva_forte_agora","Chuva forte agora","frag_chuva_fraca","Chuva fraca agora","frag_chuva_medida","Chuva medida nas proximidades","frag_chuva_modelos","Modelos indicam chuva",
   "frag_chuva_moderada","Chuva moderada agora","frag_chuva_muito_forte","Chuva muito forte agora","frag_chuva_prevista","Chuva prevista","frag_civil_alagamento","Alagamento",
   "frag_civil_baixa_umidade","Baixa umidade","frag_civil_chuva_intensa","Chuva intensa","frag_civil_deslizamento","Deslizamento","frag_civil_geada","Geada",
   "frag_civil_granizo","Granizo","frag_civil_incendio","Incêndio","frag_civil_onda_de_calor","Onda de calor","frag_civil_onda_de_frio","Onda de frio",
   "frag_civil_raios","Raios","frag_civil_seca","Seca","frag_civil_tempestade","Tempestade","frag_civil_vendaval","Vendaval",
   "frag_cond_ceu_limpo","céu limpo","frag_cond_chuva","chuva","frag_cond_chuva_forte","chuva forte","frag_cond_garoa","garoa",
   "frag_cond_nevoeiro","nevoeiro","frag_cond_nublado","nublado","frag_cond_trovoadas","trovoadas","frag_dolar","Dólar",
   "frag_duracao_estimada","duração estimada de","frag_e","e","frag_em","em","frag_enfraquecendo","enfraquecendo",
   "frag_graus","graus","frag_hoje","Hoje","frag_hora","hora","frag_horas","horas",
   "frag_intensificando","intensificando","frag_km_hora","quilômetros por hora","frag_mag_n0","magnitude zero","frag_mag_n1","magnitude um",
   "frag_mag_n10","magnitude dez","frag_mag_n2","magnitude dois","frag_mag_n3","magnitude três","frag_mag_n4","magnitude quatro",
   "frag_mag_n5","magnitude cinco","frag_mag_n6","magnitude seis","frag_mag_n7","magnitude sete","frag_mag_n8","magnitude oito",
   "frag_mag_n9","magnitude nove","frag_magnitude_cinco","de magnitude cinco","frag_magnitude_quatro","de magnitude quatro","frag_magnitude_seis_mais","de magnitude seis ou mais",
   "frag_maior_magnitude","maior magnitude","frag_mais_de","mais de","frag_maxima","máxima","frag_menos","menos",
   "frag_mil","mil","frag_minima","mínima","frag_minutos","minutos","frag_n0","zero",
   "frag_n1","um","frag_n10","dez","frag_n100","cento","frag_n11","onze",
   "frag_n12","doze","frag_n13","treze","frag_n14","quatorze","frag_n15","quinze",
   "frag_n16","dezesseis","frag_n17","dezessete","frag_n18","dezoito","frag_n19","dezenove",
   "frag_n2","dois","frag_n20","vinte","frag_n200","duzentos","frag_n3","três",
   "frag_n30","trinta","frag_n300","trezentos","frag_n4","quatro","frag_n40","quarenta",
   "frag_n400","quatrocentos","frag_n5","cinco","frag_n50","cinquenta","frag_n500","quinhentos",
   "frag_n6","seis","frag_n60","sessenta","frag_n600","seiscentos","frag_n7","sete",
   "frag_n70","setenta","frag_n700","setecentos","frag_n8","oito","frag_n80","oitenta",
   "frag_n800","oitocentos","frag_n9","nove","frag_n90","noventa","frag_n900","novecentos",
   "frag_nucleo_tempestade","Núcleo de tempestade","frag_num_21","vinte e um","frag_num_22","vinte e dois","frag_num_23","vinte e três",
   "frag_num_24","vinte e quatro","frag_num_25","vinte e cinco","frag_num_26","vinte e seis","frag_num_27","vinte e sete",
   "frag_num_28","vinte e oito","frag_num_29","vinte e nove","frag_num_31","trinta e um","frag_num_32","trinta e dois",
   "frag_num_33","trinta e três","frag_num_34","trinta e quatro","frag_num_35","trinta e cinco","frag_num_36","trinta e seis",
   "frag_num_37","trinta e sete","frag_num_38","trinta e oito","frag_num_39","trinta e nove","frag_num_41","quarenta e um",
   "frag_num_42","quarenta e dois","frag_num_43","quarenta e três","frag_num_44","quarenta e quatro","frag_num_45","quarenta e cinco",
   "frag_num_46","quarenta e seis","frag_num_47","quarenta e sete","frag_num_48","quarenta e oito","frag_num_49","quarenta e nove",
   "frag_num_51","cinquenta e um","frag_num_52","cinquenta e dois","frag_num_53","cinquenta e três","frag_num_54","cinquenta e quatro",
   "frag_num_55","cinquenta e cinco","frag_num_56","cinquenta e seis","frag_num_57","cinquenta e sete","frag_num_58","cinquenta e oito",
   "frag_num_59","cinquenta e nove","frag_num_61","sessenta e um","frag_num_62","sessenta e dois","frag_num_63","sessenta e três",
   "frag_num_64","sessenta e quatro","frag_num_65","sessenta e cinco","frag_num_66","sessenta e seis","frag_num_67","sessenta e sete",
   "frag_num_68","sessenta e oito","frag_num_69","sessenta e nove","frag_num_71","setenta e um","frag_num_72","setenta e dois",
   "frag_num_73","setenta e três","frag_num_74","setenta e quatro","frag_num_75","setenta e cinco","frag_num_76","setenta e seis",
   "frag_num_77","setenta e sete","frag_num_78","setenta e oito","frag_num_79","setenta e nove","frag_orient_abrigo","Abrigue-se em local seguro",
   "frag_orient_alagamento","Evite áreas alagadas","frag_orient_arvores","Evite árvores e postes","frag_orient_calor","Hidrate-se e evite o sol","frag_pais_af","Afeganistão",
   "frag_pais_al","Albânia","frag_pais_ar","Argentina","frag_pais_bo","Bolívia","frag_pais_ca","Canadá",
   "frag_pais_cl","Chile","frag_pais_cn","China","frag_pais_co","Colômbia","frag_pais_cr","Costa Rica",
   "frag_pais_do","República Dominicana","frag_pais_ec","Equador","frag_pais_es","Espanha","frag_pais_fj","Fiji",
   "frag_pais_gr","Grécia","frag_pais_gt","Guatemala","frag_pais_hr","Croácia","frag_pais_ht","Haiti",
   "frag_pais_id","Indonésia","frag_pais_in","Índia","frag_pais_iq","Iraque","frag_pais_ir","Irã",
   "frag_pais_is","Islândia","frag_pais_it","Itália","frag_pais_jp","Japão","frag_pais_mm","Mianmar",
   "frag_pais_mx","México","frag_pais_np","Nepal","frag_pais_nz","Nova Zelândia","frag_pais_pa","Panamá",
   "frag_pais_pe","Peru","frag_pais_pg","Papua-Nova Guiné","frag_pais_ph","Filipinas","frag_pais_pk","Paquistão",
   "frag_pais_pr","Porto Rico","frag_pais_pt","Portugal","frag_pais_ro","Romênia","frag_pais_ru","Rússia",
   "frag_pais_sb","Ilhas Salomão","frag_pais_th","Tailândia","frag_pais_to","Tonga","frag_pais_tr","Turquia",
   "frag_pais_tw","Taiwan","frag_pais_ua","Ucrânia","frag_pais_us","Estados Unidos","frag_pais_ve","Venezuela",
   "frag_pais_vu","Vanuatu","frag_por_cento","por cento","frag_potencial_severo","Potencial severo","frag_profundidade","profundidade de",
   "frag_quilometros","quilômetros","frag_raios_detectados","Raios detectados","frag_rumo_leste","rumo leste","frag_rumo_nordeste","rumo nordeste",
   "frag_rumo_noroeste","rumo noroeste","frag_rumo_norte","rumo norte","frag_rumo_oeste","rumo oeste","frag_rumo_sudeste","rumo sudeste",
   "frag_rumo_sudoeste","rumo sudoeste","frag_rumo_sul","rumo sul","frag_sem_chuva","Sem chuva na próxima hora","frag_sem_variacao","sem variação",
   "frag_sensacao","sensação de","frag_sismos","sismos","frag_sismos_dia","sismos no dia","frag_trovoada","Trovoada registrada",
   "frag_trovoada_proximidades","Trovoada nas proximidades","frag_uf_ac","Acre","frag_uf_al","Alagoas","frag_uf_am","Amazonas",
   "frag_uf_ap","Amapá","frag_uf_ba","Bahia","frag_uf_ce","Ceará","frag_uf_df","Distrito Federal",
   "frag_uf_es","Espírito Santo","frag_uf_go","Goiás","frag_uf_ma","Maranhão","frag_uf_mg","Minas Gerais",
   "frag_uf_ms","Mato Grosso do Sul","frag_uf_mt","Mato Grosso","frag_uf_pa","Pará","frag_uf_pb","Paraíba",
   "frag_uf_pe","Pernambuco","frag_uf_pi","Piauí","frag_uf_pr","Paraná","frag_uf_rj","Rio de Janeiro",
   "frag_uf_rn","Rio Grande do Norte","frag_uf_ro","Rondônia","frag_uf_rr","Roraima","frag_uf_rs","Rio Grande do Sul",
   "frag_uf_sc","Santa Catarina","frag_uf_se","Sergipe","frag_uf_sp","São Paulo","frag_uf_to","Tocantins",
   "frag_umidade","umidade de","frag_valido_ate","válido até","frag_variacao_indisponivel","variação indisponível","frag_vento","vento de",
   "frag_virgula","vírgula","frag_virgula_n0","vírgula zero","frag_virgula_n1","vírgula um","frag_virgula_n2","vírgula dois",
   "frag_virgula_n3","vírgula três","frag_virgula_n4","vírgula quatro","frag_virgula_n5","vírgula cinco","frag_virgula_n6","vírgula seis",
   "frag_virgula_n7","vírgula sete","frag_virgula_n8","vírgula oito","frag_virgula_n9","vírgula nove"
  };
  for(int i=0;i+1<pairs.length;i+=2)FRAGMENT_TEXT.put(pairs[i],pairs[i+1]);
 }
 /** Complete summary sentence for the neural server voice. */
 static String summaryText(java.util.List<String> summary){
  if(summary==null||summary.isEmpty())return "";
  StringBuilder out=new StringBuilder();String previous="";
  for(String fragment:summary){
   String words=fragment.startsWith("place:")?placeText(fragment):FRAGMENT_TEXT.get(fragment);
   if(words==null||words.isEmpty())return "";
   if(out.length()>0){
    boolean comma=fragment.startsWith("place:")&&!placeText(fragment).startsWith("de ")
     ||fragment.startsWith("frag_uf_")||fragment.startsWith("frag_pais_")
     ||fragment.startsWith("frag_civil_")||fragment.startsWith("frag_orient_")
     ||previous.startsWith("place:")||previous.startsWith("frag_uf_")||previous.startsWith("frag_pais_")
     ||fragment.equals("frag_valido_ate")||fragment.equals("frag_profundidade")
     ||fragment.equals("frag_sensacao")||fragment.equals("frag_umidade")
     ||fragment.equals("frag_vento")||fragment.equals("frag_duracao_estimada")
     ||fragment.startsWith("frag_rumo_")||fragment.equals("frag_aproximacao_estimada")
     ||fragment.equals("frag_intensificando")||fragment.equals("frag_enfraquecendo")
     ||fragment.equals("frag_alta")||fragment.equals("frag_baixa")
     ||fragment.equals("frag_sem_variacao")||fragment.equals("frag_variacao_indisponivel")
     ||fragment.equals("frag_dolar")||fragment.equals("frag_brent");
    out.append(comma?", ":" ");
   }
   out.append(words);previous=fragment;
  }
  String text=out.toString().trim();
  if(text.isEmpty())return "";
  text=Character.toUpperCase(text.charAt(0))+text.substring(1);
  if(!text.endsWith("."))text+=".";
  return text;
 }
 /**
  * Place entry carrying the municipality for the neural voice and the
  * state fragment as the honest offline (Dora) reserve:
  * "place:perto de Pedreira|frag_uf_sp". Dora has no fragment for every
  * city, so offline she speaks the state instead of inventing a name;
  * an empty reserve means Dora simply skips the place.
  */
 static String placeFragment(String text,String doraFallback){
  if(text==null||text.trim().isEmpty())return doraFallback==null?"":doraFallback;
  return "place:"+text.trim().replace('|',' ')+"|"+(doraFallback==null?"":doraFallback);
 }
 static String placeText(String fragment){
  int bar=fragment.indexOf('|');
  return fragment.substring(6,bar<0?fragment.length():bar);
 }
 /** Asset fragment the offline voice plays for a summary entry. */
 static String doraFragment(String fragment){
  if(fragment==null||!fragment.startsWith("place:"))return fragment;
  int bar=fragment.indexOf('|');
  return bar<0?"":fragment.substring(bar+1);
 }
 private static String nearestCity(Context c,BrazilGeoStates.State state,double lat,double lon){
  if(c==null||state==null||!Double.isFinite(lat)||!Double.isFinite(lon))return null;
  try{return StormLocation.nearestName(c,state,lat,lon);}catch(RuntimeException ignored){return null;}
 }
 private static String stateFragment(BrazilGeoStates.State state){
  return state==null||state.uf==null?"":"frag_uf_"+state.uf.toLowerCase(java.util.Locale.ROOT);
 }
 /** "perto de Pedreira" for Camila, state fragment for Dora. */
 private static String nearPlace(Context c,BrazilGeoStates.State state,double lat,double lon){
  String city=nearestCity(c,state,lat,lon);
  return placeFragment(city==null?null:"perto de "+city,stateFragment(state));
 }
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
   try{BrazilGeoStates geo=BrazilGeoStates.load(c);BrazilGeoStates.State s=geo==null?null:geo.fromCoordinates(a.originLongitude,a.originLatitude);if(s!=null)place=nearPlace(c,s,a.originLatitude,a.originLongitude);}catch(RuntimeException ignored){}
  }else if(a.countryCode!=null&&SUMMARY_COUNTRIES.contains(a.countryCode.toUpperCase(java.util.Locale.ROOT))){
   place="frag_pais_"+a.countryCode.toLowerCase(java.util.Locale.ROOT);
  }
  if(place!=null&&!place.isEmpty())out.add(place);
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
  String areaText=notice.area==null?"":notice.area;
  String placeText=normalize(areaText+" "+(notice.issuer==null?"":notice.issuer));
  String stateFragment=null;
  for(String[] state:CIVIL_STATES){
   // Word-boundary-ish match so "para" does not fire inside other words.
   if(placeText.matches("(?s).*\\b"+java.util.regex.Pattern.quote(state[0])+"\\b.*")){
    stateFragment="frag_uf_"+state[1];break;
   }
  }
  // The CAP area lists the municipalities ("Sedes na área CAP: X/UF, Y/UF"):
  // speak the city (first one + "e região" when several), state offline.
  java.util.List<String> cities=new java.util.ArrayList<>();
  java.util.Set<String> cityUfs=new java.util.HashSet<>();
  for(String part:areaText.replace("Sedes na área CAP: ","").split("[,;]")){
   String name=part.trim();
   int slash=name.lastIndexOf('/');
   String uf=slash>0?name.substring(slash+1).trim():"";
   if(slash>0&&uf.matches("[A-Za-z]{2}"))name=name.substring(0,slash).trim();
   else continue;
   if(!name.isEmpty()&&name.length()<=60&&!cities.contains(name)){
    cities.add(name);cityUfs.add(uf.toLowerCase(java.util.Locale.ROOT));
   }
  }
  if(!cities.isEmpty()){
   // Cidade + UF: a UF do municipio entra tambem no texto da voz
   // neural (Camila), nao so como reserva offline da Dora. So quando
   // todos os municipios sao da mesma UF -- UF ausente ou mista nao
   // e inventada nem atribuida a cidade errada.
   String cityStateFragment=cityUfs.size()==1
    ?"frag_uf_"+cityUfs.iterator().next():null;
   if(cityStateFragment!=null&&FRAGMENT_TEXT.containsKey(cityStateFragment))
    stateFragment=cityStateFragment;
   else if(stateFragment==null&&cityStateFragment!=null)
    stateFragment=cityStateFragment;
   String stateName=cityStateFragment==null?null:FRAGMENT_TEXT.get(cityStateFragment);
   String place=cities.get(0)+(cities.size()>1?" e região":"")
    +(stateName==null?"":", "+stateName);
   out.add(placeFragment(place,stateFragment));
  }else if(stateFragment!=null)out.add(stateFragment);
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
 /** Storm/hail/potential: phenomenon + place (city when known). */
 static java.util.List<String> stormSummary(String phenomenon,String place,String phrase){
  java.util.List<String> out=base(phrase,false);if(out==null)return new java.util.ArrayList<>();
  if(phenomenon!=null)out.add(phenomenon);
  if(place!=null&&!place.isEmpty())out.add(place);
  return out;
 }
 /** Hail/potential point: nearest municipality, state as offline reserve. */
 static java.util.List<String> stormPointSummary(Context c,String phenomenon,BrazilGeoStates.State state,double lat,double lon,String phrase){
  return stormSummary(phenomenon,nearPlace(c,state,lat,lon),phrase);
 }
 static java.util.List<String> observationSummary(Context c,NationalStormClient.Observation point,String phrase){
  if(point==null)return new java.util.ArrayList<>();
  String phenomenon;
  switch(point.kind){
   case HAIL:phenomenon="frag_civil_granizo";break;
   case THUNDER:phenomenon="frag_trovoada";break;
   case VICINITY_THUNDER:phenomenon="frag_trovoada_proximidades";break;
   default:phenomenon="frag_raios_detectados";
  }
  return stormSummary(phenomenon,nearPlace(c,point.state,point.lat,point.lon),phrase);
 }
 /** Radar nucleus: state from the tracked cell coordinates. */
 static java.util.List<String> stormTrackSummary(Context c,double lat,double lon,String phrase){
  BrazilGeoStates.State state=null;
  try{BrazilGeoStates geo=BrazilGeoStates.load(c);if(geo!=null)state=geo.fromCoordinates(lon,lat);}catch(RuntimeException ignored){}
  return stormSummary("frag_nucleo_tempestade",nearPlace(c,state,lat,lon),phrase);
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
  java.util.List<String> out=stormSummary("frag_nucleo_tempestade",nearPlace(c,state,track.lat,track.lon),phrase);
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
   String reserve=projection.cityUf!=null&&(state==null||!projection.cityUf.equalsIgnoreCase(state.uf))
    ?"frag_uf_"+projection.cityUf.toLowerCase(java.util.Locale.ROOT):"";
   out.add(placeFragment("de "+projection.cityName,reserve));
  }
  return out;
 }
 /** Temperature banner is Liberdade, São Paulo: place + value + condition. */
 static java.util.List<String> weatherSummary(WeatherForecast.Summary weather,boolean demo,String phrase){
  java.util.List<String> out=base(phrase,demo);if(out==null||weather==null)return new java.util.ArrayList<>();
  java.util.regex.Matcher m=java.util.regex.Pattern.compile("(-?\\d+)").matcher(weather.temperatureValue==null?"":weather.temperatureValue);
  if(!m.find())return new java.util.ArrayList<>();
  int temp=Integer.parseInt(m.group(1));if(temp<-30||temp>60)return new java.util.ArrayList<>();
  out.add(placeFragment("Liberdade, em São Paulo","frag_uf_sp"));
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
   addRainDuration(out,rain);out.add(placeFragment("na Liberdade, em São Paulo","frag_uf_sp"));return out;
  }
  if("soon".equals(rain.state)){
   out.add("frag_chuva_prevista");
   if(rain.arrivalMinutes>0&&rain.arrivalMinutes<=60){out.add("frag_em");numberFragments(out,rain.arrivalMinutes);out.add("frag_minutos");}
   addRainDuration(out,rain);out.add(placeFragment("na Liberdade, em São Paulo","frag_uf_sp"));return out;
  }
  if("dry".equals(rain.state)){out.add("frag_sem_chuva");out.add(placeFragment("Liberdade, em São Paulo","frag_uf_sp"));return out;}
  if("evidence".equals(rain.state)){
   out.add("gauge".equals(rain.level)?"frag_chuva_medida":"frag_chuva_modelos");
   out.add(placeFragment("Liberdade, em São Paulo","frag_uf_sp"));return out;
  }
  return new java.util.ArrayList<>();
 }
 /** Alarme de chuva da Liberdade: Camila fala a frase inteira
  *  (distancia/direcao, intensidade e area, deslocamento e
  *  chegada estimada so com trajetoria confiavel). A Dora offline
  *  usa os fragmentos existentes e a reserva de UF; nenhum numero
  *  e falado sem o fato correspondente na tarja. */
 static java.util.List<String> rainAlarmSummary(RainForecast.Summary rain,String phrase){
  java.util.List<String> out=base(phrase,false);
  if(out==null||rain==null||!rain.alarm)return new java.util.ArrayList<>();
  String level=rain.level==null?"":rain.level;
  if(rain.alarmRainNow){
   if(level.equals("fraca"))out.add("frag_chuva_fraca");
   else if(level.equals("moderada"))out.add("frag_chuva_moderada");
   else if(level.equals("forte"))out.add("frag_chuva_forte_agora");
   else if(level.equals("muito forte"))out.add("frag_chuva_muito_forte");
   else out.add("frag_chuva_agora");
   out.add(placeFragment("sobre a Liberdade, em São Paulo","frag_uf_sp"));
  }else{
   out.add("frag_chuva_prevista");
   long km=Math.max(5,Math.round(rain.alarmDistanceKm/5.0)*5);
   out.add(placeFragment("a cerca de "+km+" quilômetros da Liberdade"
    +(rain.alarmDirection.isEmpty()?"":", a "+rain.alarmDirection)
    +", em São Paulo","frag_uf_sp"));
   if(rain.alarmEtaMinutes>0&&rain.alarmEtaMinutes<=120){
    out.add("frag_aproximacao_estimada");
    numberFragments(out,(int)Math.max(5,Math.round(rain.alarmEtaMinutes/5.0)*5));
    out.add("frag_minutos");
   }
  }
  out.add(placeFragment("intensidade "+rain.alarmIntensityScore+" de dez"
   +", área "+rain.alarmAreaScore+" de dez"
   +(rain.alarmMotionDirection.isEmpty()?""
     :", deslocamento para "+rain.alarmMotionDirection
     +" a cerca de "+Math.round(rain.alarmSpeedKmh/5.0)*5
     +" quilômetros por hora"),""));
  return out;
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
  out.add(placeFragment("Liberdade, em São Paulo","frag_uf_sp"));out.add("frag_minima");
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
 /** Market: Brent and dollar values only (no percent), for Camila. */
 static java.util.List<String> marketSummary(BrentQuote brent,DollarQuote dollar,boolean demo,String phrase){
  java.util.List<String> out=base(phrase,demo);if(out==null)return new java.util.ArrayList<>();
  // Both values are spoken, never only the
  // "Cotações." fixed phrase. A missing/unrepresentable quote is
  // skipped whole -- name without its value is not spoken either.
  if(brent!=null)quoteFragments(out,"frag_brent",brent.price);
  if(dollar!=null)quoteFragments(out,"frag_dolar",dollar.price);
  return out;
 }
 private static void quoteFragments(java.util.List<String> out,String name,double price){
  if(!Double.isFinite(price)||price<0||price>999.995)return;
  out.add(name);decimalFragments(out,price);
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
 static boolean allowed(Context c,String text,boolean preview){
  // Teste explicito de frase (preview) toca mesmo com o tipo desligado:
  // quem apertou Ouvir quer ouvir. Ao vivo e replay respeitam a chave
  // geral/replay E a chave do tipo.
  return (preview||((text.startsWith("replay:")
   ?Prefs.get(c).getBoolean(REPLAY_PREF,enabled(c)):enabled(c))
   &&typeEnabled(c,text)))&&volume(c,voice(c))>0;
 }
 static void announce(Context c,Object owner,String text,boolean preview){announce(c,owner,text,preview,null);}
 static void announce(Context c,Object owner,String text,boolean preview,java.util.List<String> summary){
  if(text==null||text.isEmpty()||!allowed(c,text,preview))return;
  Context app=c.getApplicationContext();
  java.util.List<String> fragments=summaryEnabled(app)&&summary!=null?summary:java.util.Collections.emptyList();
  String clip=clip(text);
  // Sem frase fixa gravada (CGE), so o resumo da Camila fala; sem
  // resumo tambem, nao ha o que narrar.
  if(clip.isEmpty()&&fragments.isEmpty())return;
  int priority=clip.isEmpty()?2:priority(clip);
  long now=SystemClock.uptimeMillis();
  String spokenKey=clip.isEmpty()?text:clip;
  if(!preview&&priority<3){
   Long last=LAST_SPOKEN.get(spokenKey);
   if(last!=null&&now-last<REPEAT_WINDOW_MS)return;
  }
  // A lower-priority banner never cuts an alert that is still speaking.
  if(active!=null&&!active.closed&&priority<active.priority)return;
  if(active!=null)active.close();
  Session session=new Session(app,owner,text,preview,priority,fragments);active=session;
  if(!preview)LAST_SPOKEN.put(spokenKey,now);
  session.begin();
 }
 static void cancel(Object owner){if(active!=null&&active.owner==owner)active.close();}
 /** Real playback state for the voice icon bars: true only while audio plays. */
 static boolean speaking(){Session s=active;return s!=null&&!s.closed&&s.spoken;}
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
 static void refreshControls(Context c){Session s=active;if(s==null||!s.spoken)return;try{float level=volume(c,s.voice)/100f;if(s.summaryTrack!=null){s.summaryTrack.setVolume(level);s.summaryTrack.setPlaybackParams(new PlaybackParams().allowDefaults().setSpeed(summarySpeedPercent(c)/100f).setPitch(1f));return;}if(s.player==null||(!s.summaryClip&&!s.voice.equals(voice(c))))return;s.player.setVolume(level,level);float speed=s.summaryClip?summarySpeedPercent(c)/100f:speedPercent(c,s.voice)/100f;s.player.setPlaybackParams(new PlaybackParams().allowDefaults().setSpeed(speed).setPitch(1f));}catch(RuntimeException ignored){s.status("O aparelho não aceitou o ajuste durante a reprodução; tente ouvir novamente.");}}
 static void interruptPlaying(){if(active!=null&&active.spoken)active.close();}
 private static final class Session {
  final Context c;final Object owner;final String text;final boolean preview;final AudioManager audio;final String voice;
  final int priority;final java.util.List<String> summary;int index;
  final long expires;
  MediaPlayer player,nextPlayer;
  AudioTrack summaryTrack;
  short[] summaryPcm;
  boolean initialized,spoken,summaryClip,nextPrepared,summaryStarted,summaryStreamAbandoned;
  volatile boolean closed,summaryReady,summaryFailed,serverReady,serverFailed;
  String summarySentence;java.io.File serverFile;long serverWaitDeadline;
  final Runnable trySpeak=this::speak,timeout=()->{status("Prazo de reprodução excedido.");close();};
  Session(Context c,Object owner,String text,boolean preview,int priority,java.util.List<String> summary){this.c=c;this.owner=owner;this.text=text;this.preview=preview;this.priority=priority;this.summary=summary;voice=TvNarration.voice(c);audio=c.getSystemService(AudioManager.class);expires=SystemClock.uptimeMillis()+(summary.isEmpty()?13000:40000);}
  void status(String message){Prefs.get(c).edit().putString("narrationStatus",message).apply();}
  boolean usable(){PowerManager p=c.getSystemService(PowerManager.class);return !closed&&active==this&&allowed(c,text,preview)&&(p==null||p.isInteractive())&&audio!=null&&audio.getStreamVolume(AudioManager.STREAM_MUSIC)>0;}
  void begin(){
   if(!usable()){status("Verifique o som, volume de mídia e tela ligada.");close();return;}
   String name=clip(text);
   if(name.isEmpty()&&summary.isEmpty()){status("Categoria sem áudio gravado.");close();return;}
   status("Preparando narração integrada…");MAIN.postDelayed(timeout,summary.isEmpty()?13000:40000);
   if(!summary.isEmpty()){summarySentence=summaryText(summary);if(summaryServerEnabled(c)&&summarySentence.length()>=1&&summarySentence.length()<=400)fetchSummary();decodeSummary();}
   // So resumo (CGE): mesma espera de entrada da frase fixa, ai a
   // Camila fala a frase inteira; Dora offline e a reserva.
   if(name.isEmpty()){MAIN.postDelayed(this::next,preview?150:1600);return;}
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
   if(doraFragment(fragment).isEmpty()){index++;prepareNext();return;}
   try(AssetFileDescriptor fd=c.getAssets().openFd("narration/dora/"+doraFragment(fragment)+".mp3")){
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
   if(!summaryStarted&&!summaryStreamAbandoned&&index==0&&!summary.isEmpty()){summaryStarted=true;summaryClip=true;spoken=false;if(summaryServerEnabled(c)&&summarySentence!=null&&!summarySentence.isEmpty()&&summarySentence.length()<=400){serverWaitDeadline=SystemClock.uptimeMillis()+4000;trySpeakServer();}else trySpeakSummary();return;}
   if(nextPlayer!=null){
    if(player!=null){try{player.release();}catch(RuntimeException ignored){}}
    player=nextPlayer;nextPlayer=null;index++;summaryClip=true;spoken=false;
    initialized=nextPrepared;nextPrepared=false;
    if(initialized)MAIN.postDelayed(trySpeak,15);
    return;
   }
   if(index<summary.size()){String fragment=summary.get(index++);summaryClip=true;prepareAsset("narration/dora/"+doraFragment(fragment)+".mp3",15);}
   else{status("Áudio integrado reproduzido.");close();}
  }
  // ---- Neural server voice (Camila) ------------------------------------
  // Fetched in parallel with the fixed phrase; played as one whole
  // sentence. Any failure or a wait over ~4s falls back to Dora below.
  void fetchSummary(){
   new Thread(()->{
    try{
     java.io.File dir=new java.io.File(c.getFilesDir(),"voice-cache");
     if(!dir.exists()&&!dir.mkdirs())throw new java.io.IOException("cache dir");
     String key=sha256Hex(summarySentence+"|Camila|neural|pt-BR");
     java.io.File file=new java.io.File(dir,key+".mp3");
     if(file.isFile()&&file.length()>1000){serverFile=file;serverReady=true;return;}
     String url=SUMMARY_TTS_URL+"?client=tv&text="+java.net.URLEncoder.encode(summarySentence,"UTF-8");
     java.net.HttpURLConnection connection=(java.net.HttpURLConnection)new java.net.URL(url).openConnection();
     connection.setConnectTimeout(3000);connection.setReadTimeout(7000);
     connection.setRequestProperty("X-Argos-Client","tv");
     connection.setRequestProperty("Accept","audio/mpeg");
     try{
      if(connection.getResponseCode()!=200)throw new java.io.IOException("tts "+connection.getResponseCode());
      String type=connection.getContentType();
      if(type!=null&&!type.startsWith("audio/"))throw new java.io.IOException("tts type");
      java.io.File tmp=new java.io.File(dir,key+".tmp");
      try(java.io.InputStream in=connection.getInputStream();java.io.FileOutputStream out=new java.io.FileOutputStream(tmp)){
       byte[] buffer=new byte[16384];int read,total=0;
       while((read=in.read(buffer))>=0){total+=read;if(total>2*1024*1024)throw new java.io.IOException("tts too large");out.write(buffer,0,read);}
       if(total<=1000)throw new java.io.IOException("tts empty");
      }
      if(!tmp.renameTo(file)){tmp.delete();throw new java.io.IOException("cache rename");}
      pruneVoiceCache(dir);
      serverFile=file;serverReady=true;
     }finally{connection.disconnect();}
    }catch(Exception unavailable){serverFailed=true;}
   },"argos-camila-fetch").start();
  }
  static String sha256Hex(String text)throws Exception{
   byte[] digest=java.security.MessageDigest.getInstance("SHA-256").digest(text.getBytes("UTF-8"));
   StringBuilder out=new StringBuilder();
   for(byte b:digest)out.append(String.format(java.util.Locale.ROOT,"%02x",b));
   return out.toString();
  }
  static void pruneVoiceCache(java.io.File dir){
   java.io.File[] files=dir.listFiles((d,name)->name.endsWith(".mp3"));
   if(files==null||files.length<=64)return;
   java.util.Arrays.sort(files,java.util.Comparator.comparingLong(java.io.File::lastModified));
   for(int i=0;i<files.length-64;i++)files[i].delete();
  }
  void trySpeakServer(){
   if(closed)return;
   if(serverFailed||(!serverReady&&SystemClock.uptimeMillis()>serverWaitDeadline)){trySpeakSummary();return;}
   if(!serverReady){MAIN.postDelayed(this::trySpeakServer,50);return;}
   if(!usable()||SystemClock.uptimeMillis()>expires-1200){status("Narração cancelada: áudio indisponível ou prazo excedido.");close();return;}
   if(TvSounds.playing()){MAIN.postDelayed(this::trySpeakServer,150);return;}
   try{
    if(player==null)player=new MediaPlayer();else player.reset();
    player.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
    player.setDataSource(serverFile.getAbsolutePath());
    initialized=false;spoken=false;
    player.setOnPreparedListener(p->{
     if(closed||p!=player)return;initialized=true;
     float level=TvNarration.volume(c,voice)/100f;p.setVolume(level,level);
     try{p.setPlaybackParams(new PlaybackParams().allowDefaults().setSpeed(summarySpeedPercent(c)/100f).setPitch(1f));}
     catch(RuntimeException ignored){status("Velocidade personalizada indisponível neste aparelho.");}
     spoken=true;p.start();status("Reproduzindo voz integrada.");
    });
    player.setOnCompletionListener(p->{if(closed||p!=player)return;status("Áudio integrado reproduzido.");close();});
    player.setOnErrorListener((p,what,extra)->{if(!closed){spoken=false;trySpeakSummary();}return true;});
    player.prepareAsync();
   }catch(Exception unavailable){trySpeakSummary();}
  }
  // ---- Single-stream summary -------------------------------------------
  // Swapping MediaPlayers per fragment left an audible little pause at
  // every join (respiro + player latency + MP3 encoder padding), however
  // tight the fragment edges were. Instead the whole summary is decoded
  // to PCM while the fixed phrase plays, edge-trimmed, joined with a
  // 30ms crossfade and no artificial gap, and played as one AudioTrack
  // clip. The sequential MediaPlayer path below stays as fallback only.
  static final int SUMMARY_RATE=48000,SUMMARY_CROSSFADE_MS=30;
  void decodeSummary(){
   new Thread(()->{
    java.util.List<short[]> parts=new java.util.ArrayList<>();
    for(String fragment:summary){
     if(closed)return;
     if(doraFragment(fragment).isEmpty())continue;
     try{short[] pcm=decodeFragment(doraFragment(fragment));if(pcm.length>0)parts.add(pcm);}
     catch(Exception missing){/* skip a missing fragment, keep the rest */}
    }
    if(closed)return;
    if(parts.isEmpty()){summaryFailed=true;return;}
    summaryPcm=joinWithCrossfade(parts);summaryReady=true;
   },"argos-dora-decode").start();
  }
  short[] decodeFragment(String fragment)throws Exception{
   MediaExtractor extractor=new MediaExtractor();MediaCodec codec=null;
   try(AssetFileDescriptor fd=c.getAssets().openFd("narration/dora/"+doraFragment(fragment)+".mp3")){
    extractor.setDataSource(fd.getFileDescriptor(),fd.getStartOffset(),fd.getLength());
    int track=-1;MediaFormat format=null;
    for(int i=0;i<extractor.getTrackCount();i++){
     MediaFormat candidate=extractor.getTrackFormat(i);
     String mime=candidate.getString(MediaFormat.KEY_MIME);
     if(mime!=null&&mime.startsWith("audio/")){track=i;format=candidate;break;}
    }
    if(track<0||format==null)throw new IllegalStateException("no audio track");
    extractor.selectTrack(track);
    int rate=format.getInteger(MediaFormat.KEY_SAMPLE_RATE);
    int channels=format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)?format.getInteger(MediaFormat.KEY_CHANNEL_COUNT):1;
    codec=MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME));
    codec.configure(format,null,null,0);codec.start();
    java.io.ByteArrayOutputStream pcm=new java.io.ByteArrayOutputStream();
    MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
    boolean inputDone=false,outputDone=false;
    while(!outputDone&&!closed){
     if(!inputDone){
      int in=codec.dequeueInputBuffer(10000);
      if(in>=0){
       java.nio.ByteBuffer buffer=codec.getInputBuffer(in);
       int size=buffer==null?-1:extractor.readSampleData(buffer,0);
       if(size<0){codec.queueInputBuffer(in,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM);inputDone=true;}
       else{codec.queueInputBuffer(in,0,size,extractor.getSampleTime(),0);extractor.advance();}
      }
     }
     int out=codec.dequeueOutputBuffer(info,10000);
     if(out>=0){
      if(info.size>0){
       java.nio.ByteBuffer buffer=codec.getOutputBuffer(out);
       if(buffer!=null){buffer.position(info.offset);buffer.limit(info.offset+info.size);byte[] chunk=new byte[info.size];buffer.get(chunk);pcm.write(chunk,0,chunk.length);}
      }
      codec.releaseOutputBuffer(out,false);
      if((info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0)outputDone=true;
     }
    }
    byte[] bytes=pcm.toByteArray();
    int frames=bytes.length/(2*Math.max(1,channels));
    short[] mono=new short[frames];
    java.nio.ByteBuffer ordered=java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.nativeOrder());
    for(int i=0;i<frames;i++){
     int sum=0;for(int ch=0;ch<channels;ch++)sum+=ordered.getShort((i*channels+ch)*2);
     mono[i]=(short)(sum/Math.max(1,channels));
    }
    if(rate!=SUMMARY_RATE)mono=resample(mono,rate,SUMMARY_RATE);
    return trimEdges(mono);
   }finally{
    if(codec!=null){try{codec.stop();}catch(RuntimeException ignored){}codec.release();}
    extractor.release();
   }
  }
  static short[] resample(short[] input,int from,int to){
   if(input.length==0||from<=0)return input;
   int length=(int)((long)input.length*to/from);short[] output=new short[length];
   for(int i=0;i<length;i++){
    double pos=(double)i*from/to;int base=(int)pos;double frac=pos-base;
    int a=input[Math.min(base,input.length-1)],b=input[Math.min(base+1,input.length-1)];
    output[i]=(short)Math.round(a+(b-a)*frac);
   }
   return output;
  }
  // MP3 decoding adds encoder-delay/padding silence at both edges; left
  // in, it becomes a little pause at every join. Keep only 5ms of pad
  // around the -45dBFS speech span (fragment onsets sit well above it).
  static short[] trimEdges(short[] pcm){
   int threshold=180,pad=SUMMARY_RATE*5/1000,first=-1,last=-1;
   for(int i=0;i<pcm.length;i++)if(Math.abs(pcm[i])>threshold){first=i;break;}
   if(first<0)return new short[0];
   for(int i=pcm.length-1;i>=0;i--)if(Math.abs(pcm[i])>threshold){last=i;break;}
   int start=Math.max(0,first-pad),end=Math.min(pcm.length,last+1+pad);
   return java.util.Arrays.copyOfRange(pcm,start,end);
  }
  static short[] joinWithCrossfade(java.util.List<short[]> parts){
   int overlap=SUMMARY_RATE*SUMMARY_CROSSFADE_MS/1000;
   int total=0;for(short[] part:parts)total+=part.length;
   short[] joined=new short[Math.max(0,total)];int end=0;
   for(short[] part:parts){
    if(end==0){System.arraycopy(part,0,joined,0,part.length);end=part.length;continue;}
    int fade=Math.min(overlap,Math.min(end,part.length));
    int start=end-fade;
    for(int i=0;i<fade;i++){
     double weight=0.5-0.5*Math.cos(Math.PI*(i+1)/(fade+1));
     joined[start+i]=(short)Math.round(joined[start+i]*(1-weight)+part[i]*weight);
    }
    System.arraycopy(part,fade,joined,end,part.length-fade);
    end+=part.length-fade;
   }
   return end==joined.length?joined:java.util.Arrays.copyOf(joined,end);
  }
  void trySpeakSummary(){
   if(closed)return;
   if(summaryFailed){index=0;summaryStreamAbandoned=true;next();return;}
   if(!summaryReady){MAIN.postDelayed(this::trySpeakSummary,50);return;}
   if(!usable()||SystemClock.uptimeMillis()>expires-1200){status("Narração cancelada: áudio indisponível ou prazo excedido.");close();return;}
   if(TvSounds.playing()){MAIN.postDelayed(this::trySpeakSummary,150);return;}
   try{
    int minBuffer=AudioTrack.getMinBufferSize(SUMMARY_RATE,AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_16BIT);
    AudioTrack track=new AudioTrack.Builder()
     .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
     .setAudioFormat(new AudioFormat.Builder().setSampleRate(SUMMARY_RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
     .setBufferSizeInBytes(Math.max(minBuffer,SUMMARY_RATE*2))
     .setTransferMode(AudioTrack.MODE_STREAM).build();
    summaryTrack=track;
    float level=TvNarration.volume(c,voice)/100f;track.setVolume(level);
    try{track.setPlaybackParams(new PlaybackParams().allowDefaults().setSpeed(summarySpeedPercent(c)/100f).setPitch(1f));}
    catch(RuntimeException ignored){status("Velocidade personalizada indisponível neste aparelho.");}
    track.setNotificationMarkerPosition(summaryPcm.length);
    track.setPlaybackPositionUpdateListener(new AudioTrack.OnPlaybackPositionUpdateListener(){
     public void onMarkerReached(AudioTrack t){if(!closed&&t==summaryTrack){status("Áudio integrado reproduzido.");close();}}
     public void onPeriodicNotification(AudioTrack t){}
    },MAIN);
    spoken=true;track.play();status("Reproduzindo voz integrada.");
    new Thread(()->{
     int offset=0;
     while(!closed&&offset<summaryPcm.length){
      int written=track.write(summaryPcm,offset,Math.min(8192,summaryPcm.length-offset),AudioTrack.WRITE_BLOCKING);
      if(written<=0){
       if(offset==0&&!closed)MAIN.post(()->{if(closed||summaryTrack!=track)return;try{track.release();}catch(RuntimeException ignored){}summaryTrack=null;index=0;summaryStreamAbandoned=true;next();});
       break;
      }
      offset+=written;
     }
    },"argos-dora-play").start();
   }catch(RuntimeException error){
    // Single-stream playback unavailable: fall back to sequential clips.
    if(summaryTrack!=null){try{summaryTrack.release();}catch(RuntimeException ignored){}summaryTrack=null;}
    index=0;summaryStreamAbandoned=true;next();
   }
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
    spoken=true;player.start();status("Reproduzindo voz integrada.");if(summaryStarted||summary.isEmpty())prepareNext();
   }catch(RuntimeException error){status("Falha ao iniciar a reprodução de mídia.");close();}
  }
  void close(){
   if(closed)return;closed=true;MAIN.removeCallbacks(trySpeak);MAIN.removeCallbacks(timeout);
   if(player!=null){try{player.release();}catch(RuntimeException ignored){}player=null;}
   if(nextPlayer!=null){try{nextPlayer.release();}catch(RuntimeException ignored){}nextPlayer=null;}
   if(summaryTrack!=null){try{summaryTrack.pause();summaryTrack.flush();summaryTrack.release();}catch(RuntimeException ignored){}summaryTrack=null;}
   if(active==this)active=null;
  }
 }
}
