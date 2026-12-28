package top.monitorglobal.tv;
/** Source-backed rain facts shared by rendering and accessibility. */
final class RainBannerContent {
 final String topic,headline,amount,rate,duration,durationLabel,end,accessible;
 // Rotulos dos tres metricos: previsao por minuto (padrao) ou
 // alarme por eco de radar. A estrutura da tarja nao muda.
 final String amountLabel,rateLabel,durationCaption;
 // Alarme: intensidade e area sao metricos SEPARADOS e grandes
 // (foto 2026-12-26: "area 1/10 nao aparece e nao sei o que
 // significa" -- ia espremida no rotulo pequeno e cortava).
 final String areaValue,areaLabel,intensityWord,areaWord;
 RainBannerContent(RainForecast.Summary r){
  if(r!=null&&r.alarm){
   topic="ALARME DE CHUVA";
   headline=r.alarmRainNow?"ECO SOBRE A LIBERDADE":"CHEGANDO À LIBERDADE";
   amount=r.alarmRainNow?"AGORA":"≈"+Math.max(5,Math.round(r.alarmDistanceKm/5.0)*5)+" km";
   amountLabel=r.alarmRainNow?"ECO NO RADAR · PODE NÃO CHOVER NO SOLO"
    :"ECO MAIS PRÓXIMO · "+r.alarmDirection.toUpperCase(java.util.Locale.forLanguageTag("pt-BR"));
   rate=r.alarmIntensityScore+"/10";
   rateLabel="INTENSIDADE DO ECO";
   intensityWord=RainAlarmModel.intensityLabel(r.alarmIntensityScore)
    .toUpperCase(java.util.Locale.forLanguageTag("pt-BR"));
   areaValue=r.alarmAreaScore+"/10";
   areaLabel="ÁREA DO ECO";
   areaWord=r.alarmAreaScore<=2?"PEQUENA":r.alarmAreaScore<=5?"MÉDIA"
    :r.alarmAreaScore<=8?"GRANDE":"MUITO GRANDE";
   duration=r.alarmRainNow?"AGORA":r.alarmEtaMinutes>=0
    ?"~"+Math.max(5,Math.round(r.alarmEtaMinutes/5.0)*5)+" min":"—";
   durationLabel="CHEGADA ESTIMADA";durationCaption=durationLabel;
   String frame=new java.text.SimpleDateFormat("HH:mm",
    java.util.Locale.forLanguageTag("pt-BR"))
    .format(new java.util.Date(r.alarmFrameAt));
   // Linha curta que cabe inteira (antes cortava com "..."):
   // o texto completo segue no accessible/narracao.
   end=(r.alarmMotionDirection.isEmpty()
     ?"Deslocamento incerto"
     :"Vem para "+r.alarmMotionDirection+" · ~"
      +Math.round(r.alarmSpeedKmh/5.0)*5+" km/h")
    +" · radar "+frame+(r.alarmPartial?" · parcial":"");
   accessible=r.title+" · eco mais próximo "
    +RainAlarmModel.distanceText(r.alarmDistanceKm)
    +(r.alarmDirection.isEmpty()?"":" da Liberdade, a "+r.alarmDirection)
    +" · intensidade "+r.alarmIntensityScore+"/10 ("
    +RainAlarmModel.intensityLabel(r.alarmIntensityScore)+", pico aprox. "
    +RainForecast.number(r.alarmPeakRateMmH)+" mm/h)"
    +" · área "+r.alarmAreaScore+"/10 no raio de 50 km · "+end
    +" · "+r.stopText
    +". Eco de radar em altitude: pode não estar chovendo no solo. A célula pode mudar, enfraquecer ou dissipar.";
   return;
  }
  amountLabel="PRÓXIMOS 60 MIN";rateLabel="INTENSIDADE ESTIMADA";
  areaValue="";areaLabel="";intensityWord="";areaWord="";
  if(r!=null&&r.state.equals("evidence")){
   topic=r.level.equals("gauge")?"PLUVIÔMETRO · CEMADEN":"MODELOS HORÁRIOS";
   headline=r.level.equals("gauge")?"CHUVA MEDIDA PERTO":"MODELOS INDICAM CHUVA";
   amount=rate=duration="—";
   durationLabel="DURAÇÃO ESTIMADA";durationCaption=durationLabel;
   end=r.stopText;
   accessible=r.title+" · "+r.stopText;
   return;
  }
  topic=r!=null&&r.title.startsWith("Neve")?"NEVE":"CHUVA";
  String level=r==null?"":r.forecastLevel;
  headline=r==null?"DADOS INDISPONÍVEIS":r.state.equals("soon")?(r.arrivalMinutes>=0?"EM APROX. "+r.arrivalMinutes+" MIN":"PREVISTA"):r.state.equals("now")?(level.isEmpty()?"EM ANDAMENTO":level.toUpperCase(java.util.Locale.forLanguageTag("pt-BR"))+" AGORA"):"SEM CHUVA PREVISTA";
  amount=r!=null&&Double.isFinite(r.amount)&&r.amount>=0?RainForecast.number(r.amount)+" mm":"INDISPONÍVEL";
  rate=r!=null&&Double.isFinite(r.forecastRate)&&r.forecastRate>=.1?RainForecast.number(r.forecastRate)+" mm/h":"INDISPONÍVEL";
  duration=r!=null&&r.durationMinutes>0?"~"+r.durationMinutes+" min":"INDEFINIDA";
  durationLabel=r==null?"DURAÇÃO ESTIMADA":r.durationLabel.toUpperCase(java.util.Locale.forLanguageTag("pt-BR"));
  durationCaption=durationLabel.contains("JANELA")?"JANELA ESTIMADA":r!=null&&r.state.equals("now")?"DURAÇÃO RESTANTE":"DURAÇÃO PREVISTA";
  end=r!=null&&r.endMinutes>=0?"Término em ~"+r.endMinutes+" min":"Término ainda indefinido";
  accessible=(r==null?"Chuva indisponível":r.title)+" · "+amount+" previstos · próximos 60 min · "+rate+" · "+(r==null?"Duração indefinida":r.durationText)+" · "+end;
 }
}
