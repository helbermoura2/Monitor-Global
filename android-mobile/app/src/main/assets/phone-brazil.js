/* Forecast only for the municipality selected by the user. No arbitrary spatial extrapolation. */
(function(){'use strict';
const M=window.PhoneBrazilModel,$=id=>document.getElementById(id);
const regional=window.PhoneRainRegion.create(()=>ready?map:null,showWeekly,setRegionalMarker);
let regionalAmount=null;
const LAYERS={temperature:{field:'temperature_2m',label:'Temperatura',unit:'°C'},wind:{field:'wind_speed_10m',label:'Vento a 10 m',unit:'km/h'},rain:{field:'precipitation',label:'Precipitação prevista',unit:'mm na hora anterior'},pressure:{field:'pressure_msl',label:'Pressão ao nível do mar',unit:'hPa'},humidity:{field:'relative_humidity_2m',label:'Umidade',unit:'%'},gusts:{field:'wind_gusts_10m',label:'Rajadas',unit:'km/h'},feels:{field:'apparent_temperature',label:'Sensação térmica',unit:'°C'}};
const CACHE_MS=3*3600000,MIN_RETRY=10*60000,MAX_DAILY=120,CACHE_KEY='mg-brazil-city-v2',BUDGET_KEY='mg-brazil-budget-v1',ATTEMPT_KEY='mg-brazil-last-attempt-v2';
let pendingSevere=false,pendingSevereOverview=false,pendingRadar=false,mapSize=null,homeCityId="";
let city={name:'São Paulo',uf:'SP',id:'3550308',lat:-23.555,lon:-46.635},cities=[],map=null,markers=[],satellite=null,radar=null,boundaries=null,severe=null,severeOn=false,observedRadarOn=false,stormTrackerOn=false,pendingSatellite=false,ready=false,active=true,closed=false,loading=false,controller=null,playTimer=0,forecast=null,lastAttempt=0,lastSuccess=0,layer='temperature',step=0,requestId=0;
function note(message){const box=$('brazil-status');box.textContent=message;box.hidden=!message;box.dataset.kind=/aguarde|limite|indispon|falha|tente|recente/i.test(message)?'warning':'info';if(message&&!forecast&&/aguarde|limite|indispon|falha|tente|recente/i.test(message)){$('headline').textContent='Previsão não disponível no momento';$('time-label').textContent='Aguardando dados';}updateCityCard();renderWeek();}
function stored(key){try{return JSON.parse(localStorage.getItem(key));}catch(e){return null;}}
function store(key,value){try{localStorage.setItem(key,JSON.stringify(value));}catch(e){/* Cache is optional; network remains bounded per session. */}}
function key(){return city.id;}
function entries(){const data=stored(CACHE_KEY);return data&&typeof data==='object'&&data.entries&&typeof data.entries==='object'?data.entries:{};}
function restore(){
 const cached=entries()[key()],now=Date.now();if(!cached||!Number.isFinite(cached.at)||cached.at>now||now-cached.at>CACHE_MS)return false;
 const parsed=M.parse(cached.payload,now,[city]);if(!parsed)return false;
 forecast=parsed;lastSuccess=cached.at;$('frame').disabled=false;$('play').disabled=false;showValues();return true;
}
function remember(payload){
 const old=entries(),next={};next[key()]={at:lastSuccess,payload};
 let count=0;for(const [k,v] of Object.entries(old)){if(k===key()||!v||!Number.isFinite(v.at)||Date.now()-v.at>CACHE_MS||count>=23)continue;next[k]=v;count++;}
 store(CACHE_KEY,{entries:next});
}
function playbackIcon(playing){
 const button=$('play');
 button.textContent=playing?'Ⅱ':'▶';
 button.setAttribute('aria-label',playing?'Pausar animação':'Reproduzir animação');
 if(typeof button.animate==='function'&&!window.matchMedia('(prefers-reduced-motion: reduce)').matches){
  button.animate([{opacity:.55},{opacity:1}],{duration:130,easing:'ease-out'});
 }
}
function stop(){if(playTimer){clearTimeout(playTimer);playbackIcon(false);}playTimer=0;}
function round(n,decimals=0){return n.toLocaleString('pt-BR',{minimumFractionDigits:decimals,maximumFractionDigits:decimals});}
function value(field){return M.value(forecast,0,step,field);}
let weekly=false,weekKey='';
let comparison=null;
async function compareWeekDay(day,output){
 const target={...city},today=M.brHour(Date.now()).slice(0,10);
 const key='v3/'+target.id+'/'+today;
 let cached=stored('argos-rain-compare');
 if(cached?.key!==key||!Number.isFinite(cached.at)||Date.now()-cached.at>3*M.HOUR){
  if(comparison){output.textContent='Outra comparação está em andamento. Tente novamente em instantes.';return;}
  const budget=stored('argos-rain-compare-budget');
  const used=budget?.day===today?budget.used:0;
  if(used>=4){output.textContent='Limite diário de comparações atingido.';return;}
  store('argos-rain-compare-budget',{day:today,used:used+1});
  output.textContent='Consultando a previsão principal, GFS, ICON e ECMWF…';
  const request=new AbortController();comparison=request;
  const timeout=setTimeout(()=>request.abort(),11000);
  try{
   const response=await fetch(window.PhoneRainRegion.comparisonUrl(target),{signal:request.signal,credentials:'omit',redirect:'error'});
   if(!response.ok||Number(response.headers.get('content-length'))>30000)throw Error();
   const raw=await response.text();
   if(raw.length>30000)throw Error();
   const payload=JSON.parse(raw);
   if(!window.PhoneRainRegion.compare(payload,day.date,target).length)throw Error();
   cached={key,at:Date.now(),payload};store('argos-rain-compare',cached);
  }catch{output.textContent='Não foi possível consultar os modelos agora.';return;}
  finally{clearTimeout(timeout);if(comparison===request)comparison=null;}
 }
 if(!active||!weekly||target.id!==city.id)return;
 const values=window.PhoneRainRegion.compare(cached.payload,day.date,target);
 if(!values.length){output.textContent='Sem acumulados disponíveis para este dia.';return;}
 const totals=values.map(item=>item.value);
 const low=Math.min(...totals),high=Math.max(...totals);
 const primary=values.find(item=>item.id==='best_match');
 const lines=values.map(item=>item.name+': '+round(item.value,1)+' mm');
 if(values.length>1)lines.push('Faixa consultada: '+round(low,1)+' a '+round(high,1)+' mm.');
 if(values.length>1&&high-low>=10&&high>=2*low)lines.push('Grande divergência no acumulado previsto.');
 if(values.length<window.PhoneRainRegion.comparisonModelCount)lines.push('Consulta parcial: alguns acumulados estão indisponíveis.');
 if(primary&&values.some(item=>item.id==='ecmwf_ifs025'))lines.push('A seleção automática do Open-Meteo pode usar o ECMWF.');
 if(primary&&Number.isFinite(day.precipitation_sum)&&Math.abs(primary.value-day.precipitation_sum)>=.05)
  lines.push('Consulta anterior do cartão: '+round(day.precipitation_sum,1)+' mm na previsão principal.');
 const timestamp=new Date(cached.at).toLocaleString('pt-BR',{timeZone:'America/Sao_Paulo',day:'2-digit',month:'2-digit',hour:'2-digit',minute:'2-digit'});
 lines.push('Mesmo ponto e dia · consulta Open-Meteo em '+timestamp+' BRT.');
 output.textContent=lines.join('\n');
}

function condition(code){
 if(code===0)return 'Céu limpo';
 if(code===1||code===2)return 'Parcialmente nublado';
 if(code===3)return 'Nublado';
 if(code===45||code===48)return 'Nevoeiro';
 if(code>=95)return 'Possíveis trovoadas';
 if((code>=71&&code<=77)||code===85||code===86)return 'Possibilidade de neve';
 if(code>=51&&code<=67)return code<60?'Garoa':'Chuva';
 if(code>=80&&code<=82)return 'Pancadas de chuva';
 return 'Condição indisponível';
}
function renderWeek(){
 if(!weekly)return;
 $('week-place').textContent=city.name+' · '+city.uf;
 const days=forecast?.series[0]?.week||[];
 $('week-retry').hidden=days.length>0||loading;
 $('week-status').textContent=days.length?'':$('brazil-status').textContent||(forecast?'Previsão de 7 dias indisponível nesta consulta.':'Consultando a previsão…');
 const key=city.id+'/'+lastSuccess+'/'+days[0]?.date;
 if(key===weekKey)return;
 weekKey=key;
 const list=document.createDocumentFragment();
 const dayFormat=new Intl.DateTimeFormat('pt-BR',{weekday:'short',day:'2-digit',month:'2-digit',timeZone:'UTC'});
 const metric=(value,unit,decimals=0)=>value===null?'—':round(value,decimals)+unit;
 for(const day of days){
  const card=document.createElement('details'),title=document.createElement('summary');
  const date=document.createElement('strong'),temps=document.createElement('span');
  const weather=document.createElement('span'),icon=document.createElement('span'),chevron=document.createElement('span');
  const chance=document.createElement('span'),amount=document.createElement('span');
  const code=day.weather_code;
  icon.className='week-icon';icon.setAttribute('aria-hidden','true');
  icon.textContent=code===null?'·':code===0?'☀':code<=2?'⛅':code<=48?'☁':code>=95?'⛈':/neve/.test(condition(code))?'❄':'🌧';
  date.textContent=dayFormat.format(new Date(day.date+'T00:00Z'));
  temps.className='week-temperatures';temps.textContent='Mín. '+metric(day.temperature_2m_min,'°')+' · Máx. '+metric(day.temperature_2m_max,'°');
  weather.className='week-condition';weather.textContent=condition(code);
  chance.className='week-chance';chance.textContent=metric(day.precipitation_probability_max,'%')+' de chance';
  amount.className='week-amount';amount.textContent=metric(day.precipitation_sum,' mm',1)+' previstos';amount.setAttribute('aria-label','Previsão principal da seleção automática Open-Meteo: '+amount.textContent);
  chevron.className='week-chevron';chevron.setAttribute('aria-hidden','true');
  const info=document.createElement('p');
  info.textContent='Vento máximo previsto: '+metric(day.wind_speed_10m_max,' km/h')+
   (day.peak?' · Maior chance de chuva às '+day.peak.at.slice(11,16)+' ('+day.peak.chance+'%).':'.');
  const rainMap=document.createElement('button');
  rainMap.className='week-rain-map';rainMap.type='button';rainMap.textContent='Ver chuva no mapa';
  rainMap.addEventListener('click',()=>{
   showForecast();
   regional.open({...city},days.map(entry=>entry.date),day.date);
  });
  const comparisonButton=document.createElement('button'),comparisonResult=document.createElement('p');
  comparisonButton.type='button';comparisonButton.className='week-rain-map';comparisonButton.textContent='Comparar modelos';
  comparisonResult.setAttribute('role','status');comparisonResult.className='week-comparison-result';
  comparisonButton.addEventListener('click',()=>compareWeekDay(day,comparisonResult));
  title.append(icon,date,temps,chevron,weather,chance,amount);card.append(title,info,rainMap,comparisonButton,comparisonResult);list.append(card);
 }
 $('week-days').replaceChildren(list);
}
function setWeeklyMode(visible){
 if(weekly===visible)return;
 weekly=visible;
 document.body.classList.toggle('weekly-mode',visible);
 $('week-panel').hidden=!visible;
 window.MonitorMapBridge?.weeklyVisible?.(visible);
}
function showWeekly(){
 if(!weekly){showForecast();setWeeklyMode(true);}
 document.querySelector('.brazil-main').scrollTop=0;
 load(false);
 renderWeek();
 $('week-title').focus({preventScroll:true});
}
$('map-week').addEventListener('click',showWeekly);
$('week-map').addEventListener('click',showForecast);
$('week-retry').addEventListener('click',()=>load(true));
function setRegionalMarker(amount){
 regionalAmount=amount;
 for(const marker of markers){
  const element=marker.getElement();
  element.classList.toggle('region-rain-marker',amount!==null);
  if(amount===null)continue;
  element.dataset.layer='rain';element.dataset.observed='false';
  element.querySelector('.value').textContent=amount;
  element.setAttribute('aria-label',city.name+' · Chuva prevista no intervalo: '+amount);
 }
}
function showValues(){
 renderWeek();if(severeOn)renderSevereForecast();
 if(!forecast)return;
 const at=forecast.times[forecast.first+step],v=value(LAYERS[layer].field);
 $('time-label').textContent=at.substring(8,10)+'/'+at.substring(5,7)+' · '+at.substring(11,16)+' BRT';
 $('frame').value=String(step);$('layer-label').textContent=LAYERS[layer].label;
 if(regionalAmount!==null)setRegionalMarker(regionalAmount);
 for(const marker of regionalAmount===null?markers:[]){
  const element=marker.getElement();element.dataset.layer=layer;element.dataset.selected='true';element.dataset.observed=String(!!radar?.enabled||!!satellite?.state.enabled||observedRadarOn);
  element.querySelector('.value').textContent=Number.isFinite(v)?round(v,layer==='rain'?1:0)+(layer==='temperature'?'°':''):'—';
  const direction=value('wind_direction_10m');element.querySelector('.arrow').style.rotate=Number.isFinite(direction)?((direction+180)%360)+'deg':'0deg';
  element.setAttribute('aria-label',element.dataset.observed==='true'?city.name+' · '+city.uf+' · referência geográfica':city.name+' '+city.uf+', '+(Number.isFinite(v)?round(v,layer==='rain'?1:0)+' '+LAYERS[layer].unit:'dado indisponível'));
 }
 $('place').textContent=city.name.toUpperCase()+' · '+city.uf;
 $('headline').textContent=Number.isFinite(v)?round(v,layer==='rain'?1:0)+' '+LAYERS[layer].unit+' · '+LAYERS[layer].label:LAYERS[layer].label+' · dado ainda indisponível';
 $('facts').replaceChildren();
 for(const [amount,label] of [[round(value('temperature_2m'))+' °C','Temperatura'],[round(value('wind_speed_10m'))+' km/h','Vento a 10 m'],[round(value('precipitation'),1)+' mm','Chuva na hora anterior'],[round(value('pressure_msl'))+' hPa','Pressão'],[Number.isFinite(value('relative_humidity_2m'))?round(value('relative_humidity_2m'))+'%':'—','Umidade'],[Number.isFinite(value('wind_gusts_10m'))?round(value('wind_gusts_10m'))+' km/h':'—','Rajadas'],[Number.isFinite(value('apparent_temperature'))?round(value('apparent_temperature'))+' °C':'—','Sensação térmica']]){
  const cell=document.createElement('div'),strong=document.createElement('strong');strong.textContent=amount;cell.append(strong,document.createTextNode(label));$('facts').appendChild(cell);
 }
 showRain24(forecast);syncQuick();
 $('validity').textContent='Previsão de modelo para '+city.name+' ('+city.uf+') · consulta '+new Date(lastSuccess).toLocaleTimeString('pt-BR',{hour:'2-digit',minute:'2-digit'})+'. Radar e satélite são imagens observadas independentes.';
}
const shortTime=time=>time.slice(11,16);
function windowText(from,to){
 const day=time=>time.slice(8,10)+'/'+time.slice(5,7);
 return day(from)+' · '+shortTime(from)+'–'+(from.slice(0,10)===to.slice(0,10)?'':day(to)+' ')+shortTime(to);
}
let rain24Key='';
function updateCityCard(){
 const card=$('map-city-card');
 if(card.hidden)return;
 $('city-request').hidden=!!forecast||loading;
 $('map-city-title').textContent=city.name+' · '+city.uf;
 const facts=$('map-city-facts');facts.replaceChildren();
 if(forecast)for(const [field,label,unit] of [['temperature_2m','Temperatura','°C'],['wind_speed_10m','Vento','km/h'],['relative_humidity_2m','Umidade','%'],['apparent_temperature','Sensação','°C'],['wind_gusts_10m','Rajadas','km/h'],['pressure_msl','Pressão','hPa']]){
 const v=value(field);if(!Number.isFinite(v))continue;
 const cell=document.createElement('div'),strong=document.createElement('strong');strong.textContent=Math.round(v)+' '+unit;cell.append(strong,document.createTextNode(label));facts.append(cell);
 }
 const available=!$('city-rain-summary').hidden&&!!forecast;
 $('map-city-total').textContent=available?$('rain24-volume').textContent+' previstos · até 24 h':
  ($('brazil-status').hidden?'Consultando previsão…':$('brazil-status').textContent);
 $('map-city-peak').textContent=available?$('rain24-peak').textContent:'';
 $('map-city-more').hidden=!available;
}
function closeCityCard(){
 $('map-city-card').hidden=true;
 $('map-city-more').open=false;
 $('facts').after($('city-rain-summary'));
 syncTrackerPanel();
}
function openCityCard(scroll=true){
 closeSelection();
 setLayerMenu(false);
 $('map-city-card').hidden=false;
 syncTrackerPanel();
 $('map-city-card').scrollTop=0;
 updateCityCard();
 const focus=()=>$('map-city-title').focus({preventScroll:true});
 if(scroll)returnToMap(focus);else focus();
}
function setLayerMenu(open){
 document.body.classList.toggle('meteo-menu-open',open);
 $('layer-menu').hidden=!open;
 $('layers-toggle').setAttribute('aria-expanded',String(open));
 if(open){document.querySelector('.brazil-main').scrollTop=0;stop();}else requestAnimationFrame(()=>map?.resize());
}
$('layers-toggle').addEventListener('click',()=>{
 const open=$('layer-menu').hidden;
 if(open)closeCityCard();
 setLayerMenu(open);
});
$('meteo-center-close').addEventListener('click',()=>{setLayerMenu(false);$('layers-toggle').focus();});
function closeScientificPanels(){for(const event of ['argos-national-monitor-pause','argos-hail-pause','argos-history-pause','argos-models-pause','argos-stations-pause','argos-compare-pause'])window.dispatchEvent(new Event(event));closeSelection();closeCityCard();setLayerMenu(false);}
function showMainRadar(){pendingSevere=false;pendingSevereOverview=false;pendingRadar=!ready;if(!ready)return;if(regional.opened)regional.close();setWeeklyMode(false);closeScientificPanels();dismissObservedRadar();if(severeOn)setSevere(false);if(satellite?.state.enabled)satelliteCheckbox()?.click();if(radar&&!radar.enabled)radar.toggle(true);syncOverlays();returnToMap();}
$('radar-direct').addEventListener('click',showMainRadar);$('tracker-alternate-radar').addEventListener('click',showMainRadar);
$('goes-direct').addEventListener('click',()=>{closeScientificPanels();if(severeOn)setSevere(false);showSatellite();returnToMap();});
$('tracker-alternate-goes').addEventListener('click',()=>{closeScientificPanels();if(severeOn)setSevere(false);showSatellite();returnToMap();});
$('tracker-return-map').addEventListener('click',()=>{dismissObservedRadar();returnToMap();});
$('severe-direct').addEventListener('click',()=>{closeScientificPanels();showSevere();});
$('lightning-direct').addEventListener('click',()=>{closeScientificPanels();showSevere();if($('severe-lightning').getAttribute('aria-pressed')==='false')$('severe-lightning').click();$('severe-panel').scrollIntoView({block:'start'});});

$('layer-menu').addEventListener('click',event=>{
 const id=event.target.closest('button')?.id;
 if(['stations-toggle','models-toggle','meteo-history-toggle','hail-toggle'].includes(id)){
  closeScientificPanels();dismissObservedRadar();
  if(severeOn)setSevere(false);
  if(radar?.enabled)radar.toggle(false);
  if(satellite?.state.enabled)satelliteCheckbox()?.click();
  syncOverlays();
 }
},true);
$('layer-menu').addEventListener('keydown',event=>{
 if(event.key==='Escape'){setLayerMenu(false);$('layers-toggle').focus();}
});
$('map-city-close').addEventListener('click',()=>{
 closeCityCard();returnToMap();markers[0]?.getElement().focus({preventScroll:true});
});
 $('map-city-more').addEventListener('toggle',()=>{
 if($('map-city-more').open)$('map-city-chart').append($('city-rain-summary'));
 else $('facts').after($('city-rain-summary'));
 $('map-city-card').classList.toggle('is-expanded',$('map-city-more').open);
});
function showRain24(data){
 const hours=M.rainIntervals(data);
 const card=$('city-rain-summary');
 card.hidden=hours.length===0;
 if(!hours.length){updateCityCard();return;}
 const from=hours[0].from,to=hours.at(-1).to,key=city.id+'/'+lastSuccess+'/'+from+'/'+to;
 if(key===rain24Key){updateCityCard();return;}
 rain24Key=key;
 const peak=hours.reduce((max,hour)=>hour.amount>max.amount?hour:max);
 const total=hours.reduce((sum,hour)=>sum+hour.amount,0);
 const mm=amount=>(amount>0&&amount<.05?'< 0,1':round(amount,1))+' mm';
 $('rain24-volume').textContent=mm(total);
 $('rain24-window').textContent=windowText(from,to)+' BRT · '+hours.length+' horas completas · Open-Meteo';
 $('rain24-start').textContent=shortTime(from);$('rain24-end').textContent=shortTime(to);
 $('rain24-peak').textContent=peak.amount>0?'Maior volume · '+mm(peak.amount)+' entre '+windowText(peak.from,peak.to)+' BRT':
  'Sem chuva prevista nos intervalos acima.';
 const impact=total===0?'O modelo não indica chuva nesses horários.':
  peak.amount>=30?'Chuva concentrada pode reduzir bastante a visibilidade e causar enxurradas ou alagamentos em pontos vulneráveis.':
  peak.amount>=10||total>=20?'A chuva pode reduzir a visibilidade e causar poças. Em pontos baixos ou com drenagem lenta, pode haver acúmulo de água.':
  'Pode haver pista molhada e poças em pontos com drenagem lenta.';
 const equivalent=total>0?'Cada 1 mm equivale a 1 litro de água por m². ':'';
 $('rain24-impact').textContent=equivalent+impact+' Os efeitos dependem do relevo, da drenagem e da chuva anterior.';
 updateCityCard();
 const bars=document.createDocumentFragment(),table=document.createDocumentFragment();
 for(const hour of hours){
  const slot=document.createElement('span'),bar=document.createElement('i'),row=document.createElement('li');
  bar.style.height=(peak.amount>0?Math.max(2,100*hour.amount/peak.amount):2)+'%';
  slot.append(bar);bars.append(slot);
  const label=document.createElement('span'),amount=document.createElement('strong');
  label.textContent=windowText(hour.from,hour.to);amount.textContent=mm(hour.amount);
  row.append(label,amount);table.append(row);
 }
 $('rain24-bars').replaceChildren(bars);$('rain24-hours').replaceChildren(table);
}
function createMarker(){
 for(const m of markers)m.remove();markers=[];
 if(!map||!ready)return;
 const el=document.createElement('button'),arrow=document.createElement('span'),val=document.createElement('span'),name=document.createElement('span');
 el.type='button';el.className='brazil-dot';arrow.className='arrow';arrow.textContent='↑';arrow.setAttribute('aria-hidden','true');val.className='value';val.textContent='—';name.className='name';name.textContent=city.name;
 el.append(arrow,val,name);el.setAttribute('aria-label','Previsão de '+city.name+', '+city.uf);
 el.addEventListener('click',event=>{event.stopPropagation();if(!regional.opened)openCityCard();});
 markers.push(new maplibregl.Marker({element:el,anchor:'center'}).setLngLat([city.lon,city.lat]).addTo(map));
 if(regionalAmount!==null)setRegionalMarker(regionalAmount);
 showValues();
}
function initMap(){
 try{
  if(!window.maplibregl)throw Error('MapLibre indisponível');
  map=new maplibregl.Map({container:'brazil-map',center:[-53,-15],zoom:2.65,minZoom:2,maxZoom:10,renderWorldCopies:false,pixelRatio:Math.min(window.devicePixelRatio||1,1.25),maxTileCacheSize:96,fadeDuration:0,attributionControl:false,style:{version:8,sources:{imagery:{type:'raster',tiles:['https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}'],tileSize:256,maxzoom:19,attribution:'Imagens © Esri, Maxar, Earthstar Geographics e GIS User Community'},relief:{type:'raster',tiles:['https://server.arcgisonline.com/ArcGIS/rest/services/World_Shaded_Relief/MapServer/tile/{z}/{y}/{x}'],tileSize:256,maxzoom:13,attribution:'Relevo © Esri e colaboradores'},labels:{type:'raster',tiles:['https://server.arcgisonline.com/ArcGIS/rest/services/Reference/World_Boundaries_and_Places/MapServer/tile/{z}/{y}/{x}'],tileSize:256,maxzoom:19}},layers:[{id:'imagery',type:'raster',source:'imagery',paint:{'raster-fade-duration':0,'raster-saturation':.12}},{id:'relief',type:'raster',source:'relief',paint:{'raster-fade-duration':0,'raster-opacity':.32,'raster-saturation':.12}},{id:'labels',type:'raster',source:'labels',paint:{'raster-fade-duration':0,'raster-opacity':.9}}]}});
  if(typeof ResizeObserver==='function')mapSize=new ResizeObserver(()=>map?.resize()),mapSize.observe($('brazil-map'));
  map.on('load',()=>{
   ready=true;createMarker();
   try{satellite=window.BrazilSatellite.create({map,host:$('overlay-panel'),enabled:false});const satellitePanel=$('overlay-panel').querySelector('.brazil-satellite-control');satellitePanel.querySelector('details').open=true;satellitePanel.prepend(satellitePanel.querySelector('.br-satellite-status'));satelliteCheckbox()?.addEventListener('change',()=>{if(!severeOn&&satellite?.state.enabled&&radar?.enabled){radar.toggle(false);$('radar-toggle').setAttribute('aria-pressed','false');}syncOverlays();});}catch(e){note('Satélite indisponível nesta visualização.');}
   try{radar=window.PhoneBrazilRadar.create(map,$('overlay-panel'),()=>{severe?.raise();severe?.analyze();});}catch(e){note('Radar indisponível nesta visualização.');}
   try{boundaries=window.ArgosBoundaries.create({map,selectAnywhere:true,host:document.querySelector('.brazil-map-panel'),shouldOpen:point=>!severe?.hasMarkerAt(point)&&!regional.opened&&!stormMarkerAt(point),presentPlace:content=>{if(content.dataset.citySelected==='true')return;showSelection(content);},onPlace:place=>{const local=cities.find(item=>item.id===place.municipalityId);
     if(!local)return 'Amplie o mapa para identificar o município pelo limite do IBGE.';
     place.element.dataset.citySelected='true';
     const observed=!!radar?.enabled||!!satellite?.state.enabled||observedRadarOn;
     selectCity(local,false,!observed);returnToMap();openCityCard(!observed);
     return '';}});boundaries?.setActive(active);}
   catch(e){note('Limites estaduais e municipais indisponíveis. A previsão segue funcionando.');}
   try{severe=window.PhoneSevereWeather.create(map,$('severe-panel'),()=>radar?.state,()=>{
    const rain=forecast&&M.nextRain(forecast);
    return rain?{coords:[city.lon,city.lat],place:city.name,rain:rain.amount}:null;
   },showSelection);}catch(e){note('Camadas de tempo severo indisponíveis.');}
   syncOverlays();if(pendingSatellite)showSatellite();if(pendingSevereOverview)showSevereOverview();else if(pendingSevere)showSevere();if(pendingRadar)showMainRadar();
   if(regional.opened)regional.position();
   if(forecast)note('');
  });
  map.on('click',event=>{
   const feature=stormFeatureAt(event.point);
   if(feature)openStormDetails(feature,stormProvider);
  });
  map.on('contextmenu',event=>{
   const root=document.createElement('section');root.className='weather-selection-data';
   const title=document.createElement('strong');title.textContent='Coordenadas do ponto';
   const coords=document.createElement('p');coords.textContent=event.lngLat.lat.toFixed(6)+', '+event.lngLat.lng.toFixed(6);
   root.append(title,coords);showSelection(root);
  });
  map.on('error',event=>{if(event.sourceId==='imagery')note('Imagens de base indisponíveis. A previsão da cidade pode continuar acessível.');});
  map.on('webglcontextlost',()=>{ready=false;note('O mapa foi pausado. Reabra a tela para atualizar.');});
 }catch(e){note('Não foi possível abrir o mapa neste aparelho.');}
}
function normalize(s){return String(s||'').normalize('NFD').replace(/[\u0300-\u036f]/g,'').toLowerCase().trim().replace(/\s+/g,' ');}
function showResults(){
 const q=normalize($('city-search').value),box=$('city-results');box.replaceChildren();box.hidden=true;if(q.length<2)return;
 const parts=q.split(',').map(s=>s.trim()),uf=parts.length>1?parts[1].toUpperCase():null;
 const matches=cities.filter(c=>(!uf||c.uf===uf)&&(c.normal.startsWith(parts[0])||c.normal.includes(' '+parts[0]))).slice(0,7);
 for(const item of matches){
  const button=document.createElement('button');button.type='button';button.setAttribute('role','option');button.textContent=item.name+' · '+item.uf;
  button.addEventListener('click',()=>{selectCity(item);closeCityCard();returnToMap();});box.appendChild(button);
 }
 box.hidden=!matches.length;
}
function selectCity(p,recenter=true,requestForecast=true){
 if(!p)return;
 $('city-search').value=p.name+', '+p.uf;$('city-results').hidden=true;
 if(city.id===p.id){if(requestForecast&&!forecast)load(false);return;}
 requestId++;controller?.abort();controller=null;loading=false;stop();city={id:p.id,name:p.name,uf:p.uf,lat:p.lat,lon:p.lon};forecast=null;lastSuccess=0;step=0;$('city-rain-summary').hidden=true;
 $('frame').disabled=true;$('play').disabled=true;$('place').textContent=city.name.toUpperCase()+' · '+city.uf;
 $('headline').textContent='Consultando '+city.name+'…';$('facts').replaceChildren();updateCityCard();if(severeOn)renderSevereForecast();
 createMarker();if(map&&recenter)map.jumpTo({center:[city.lon,city.lat],zoom:Math.max(5,map.getZoom())});
 if(restore()){note('');}else if(requestForecast){load(false);}else{note('Previsão sob demanda. Use Consultar previsão deste município.');}
}
function setHomeCity(id,focus=false){
 if(typeof id!=='string'||!/^\d{7}$/.test(id)||(!focus&&id===homeCityId))return;
 homeCityId=id;
 const selected=cities.find(item=>item.id===id);
 if(selected&&selected.id!==city.id)selectCity(selected);
 else if(selected&&focus&&map)map.jumpTo({center:[selected.lon,selected.lat],zoom:Math.max(5,map.getZoom())});
}
async function loadCities(){
 try{
  const response=await fetch('data/br-municipalities.json',{credentials:'omit'});if(!response.ok)throw Error('catálogo indisponível');
  const data=await response.json();if(!Array.isArray(data)||data.length<5000||data.length>6500)throw Error('catálogo inválido');
  cities=data.filter(x=>Array.isArray(x)&&x.length===5&&/^\d{7}$/.test(x[0])&&typeof x[1]==='string'&&typeof x[2]==='string'&&Number.isFinite(x[3])&&Number.isFinite(x[4])).map(([id,name,uf,lon,lat])=>({id,name,uf,lon,lat,normal:normalize(name)}));
  if(cities.length<5000)throw Error('cadastro incompleto');
 }catch(e){note('Busca de municípios indisponível. A previsão de São Paulo continua acessível.');}
 if(homeCityId){const id=homeCityId;homeCityId='';setHomeCity(id);}
 if(!restore())load(false);
}
async function load(force=false){
 if(!active||closed||loading)return;
 const now=Date.now();if(forecast&&!force&&now-lastSuccess<CACHE_MS&&(!weekly||forecast.series[0].week.length===7)){showValues();return;}
 const day=M.brHour(now).slice(0,10),previous=stored(BUDGET_KEY),used=previous?.day===day&&Number.isSafeInteger(previous.used)?previous.used:0;
 if(used>=MAX_DAILY){note('Limite interno de segurança: 120 consultas hoje. O radar e o satélite continuam disponíveis.');return;}
 const persisted=stored(ATTEMPT_KEY),attempts=persisted?.day===day&&persisted?.cities&&typeof persisted.cities==='object'?persisted.cities:{},lastSaved=Number(attempts[key()])||0;
 if(now-lastSaved<MIN_RETRY){note(forecast?'Exibindo previsão salva. Nova consulta disponível em breve.':'Consulta recente. Tente novamente em alguns minutos.');return;}
 const ticket=++requestId,target={...city};lastAttempt=now;store(ATTEMPT_KEY,{day,cities:{...attempts,[key()]:now}});store(BUDGET_KEY,{day,used:used+1});
 loading=true;controller=new AbortController();const c=controller,timeout=setTimeout(()=>c.abort(),11000);note('Consultando previsão de '+target.name+'…');
 try{
  const response=await fetch(M.url([target]),{headers:{Accept:'application/json'},signal:c.signal,credentials:'omit',redirect:'error'});
  if(response.status===429){if(active&&!closed&&ticket===requestId)note('A fonte de previsão limitou temporariamente as consultas. Tente mais tarde.');return;}
  if(!response.ok||Number(response.headers.get('content-length')||0)>150000)throw Error('fonte indisponível');
  const raw=await response.text();if(raw.length>150000)throw Error('resposta grande');
  const payload=JSON.parse(raw),result=M.parse(payload,Date.now(),[target]);if(!result)throw Error('previsão inválida');
  if(!active||closed||ticket!==requestId||target.id!==city.id)return;
  forecast=result;lastSuccess=Date.now();remember(payload);step=0;$('frame').disabled=false;$('play').disabled=false;
  createMarker();showValues();note('');
 }catch(e){if(active&&!closed&&ticket===requestId)note(forecast?'Sem atualização. Mantendo a previsão válida anterior.':'Previsão indisponível. Confira a conexão e tente novamente.');}
 finally{clearTimeout(timeout);if(controller===c){controller=null;loading=false;updateCityCard();renderWeek();}}
}
function pause(){window.dispatchEvent(new Event('argos-national-monitor-pause'));window.dispatchEvent(new Event('argos-hail-pause'));window.dispatchEvent(new Event('argos-history-pause'));window.dispatchEvent(new Event('argos-compare-pause'));window.dispatchEvent(new Event('argos-models-pause'));window.dispatchEvent(new Event('argos-stations-pause'));window.dispatchEvent(new Event('argos-radar-pause'));active=false;comparison?.abort();regional.setActive(false);document.body.classList.add('is-paused');stop();requestId++;controller?.abort();satellite?.setActive(false);radar?.setActive(false);severe?.setActive(false);boundaries?.setActive(false);map?.stop();}
function resume(){if(closed)return;active=true;regional.setActive(true);document.body.classList.remove('is-paused');map?.resize();satellite?.setActive(true);radar?.setActive(true);severe?.setActive(true);boundaries?.setActive(true);syncOverlays();if(!forecast||Date.now()-lastSuccess>=CACHE_MS||weekly&&!forecast.series[0].week.length)load(false);}
function close(){if(closed)return;quickObserver?.disconnect();pause();regional.close();closed=true;mapSize?.disconnect();boundaries?.destroy();boundaries=null;satellite?.destroy();radar?.destroy();severe?.destroy();for(const m of markers)m.remove();markers=[];map?.remove();map=null;}
function advance(){if(!active||!forecast)return;step=(step+1)%25;showValues();playTimer=setTimeout(advance,1300);}
$('forecast-now').addEventListener('click',()=>{stop();step=0;showValues();});
$('frame').addEventListener('input',event=>{stop();step=Number(event.target.value);showValues();});
$('play').addEventListener('click',()=>{if(playTimer){stop();return;}if(forecast){playbackIcon(true);advance();}});
$('refresh').addEventListener('click',()=>load(true));$('city-request').addEventListener('click',()=>load(false));
$('locate').addEventListener('click',()=>{
 if(!navigator.geolocation){note('Localização indisponível.');return;}
 const button=$('locate');button.disabled=true;
 navigator.geolocation.getCurrentPosition(position=>{
  button.disabled=false;if(!map)return;
  const {longitude,latitude}=position.coords;
  map.jumpTo({center:[longitude,latitude],zoom:Math.max(9,map.getZoom())});
  boundaries?.selectPoint(longitude,latitude);
 },error=>{button.disabled=false;note(error.code===1?'Autorize a localização no Android e toque novamente.':'Não foi possível obter a localização.');},{enableHighAccuracy:true,timeout:15000,maximumAge:30000});
});
$('recenter').addEventListener('click',()=>{closeSelection();map?.jumpTo({center:[-53,-15],zoom:2.65});});
document.querySelectorAll('.brazil-toolbar [data-layer]').forEach(button=>button.addEventListener('click',()=>{layer=button.dataset.layer;if(severeOn||radar?.enabled||satellite?.state.enabled||observedRadarOn)showForecast();else{showValues();syncOverlays();}setLayerMenu(false);}));
$('city-search').addEventListener('input',showResults);
$('city-search').addEventListener('keydown',e=>{if(e.key==='Escape')$('city-results').hidden=true;else if(e.key==='Enter'){const match=$('city-results').querySelector('button');if(match){e.preventDefault();match.click();$('city-search').blur();}}});
function setExpanded(expanded){
 document.body.classList.toggle('map-expanded',expanded);
 const button=$('map-expand');
 button.setAttribute('aria-pressed',String(expanded));
 button.textContent=expanded?'Mostrar controles':'Só mapa';
 requestAnimationFrame(()=>map?.resize());
}
function expandSelection(expanded){
 const button=$('map-selection-expand');
 $('map-selection').classList.toggle('is-expanded',expanded);
 button.setAttribute('aria-expanded',String(expanded));
 button.textContent=expanded?'Recolher':'Expandir';
}
function closeSelection(){
 $('map-selection').hidden=true;
 expandSelection(false);
 $('map-selection-content').replaceChildren();
 $('map-selection-title').textContent=defaultSelectionTitle;
 stormDetailTrigger=null;stormLookup?.abort();stormLookup=null;
 syncTrackerPanel();
}
const defaultSelectionTitle=$('map-selection-title').textContent;
function showSelection(content,title=defaultSelectionTitle){
 const panel=$('map-selection');closeCityCard();setLayerMenu(false);
 // A single destination for both map click handlers.
 content.className='weather-selection-data';
 $('map-selection-title').textContent=title;
 $('map-selection-content').replaceChildren(content);
 panel.hidden=false;panel.scrollTop=0;expandSelection(false);syncTrackerPanel();
 $('map-selection-title').focus({preventScroll:true});
}
$('map-selection-expand').addEventListener('click',()=>expandSelection($('map-selection-expand').getAttribute('aria-expanded')!=='true'));
for(const [sheet,close] of [['map-selection','map-selection-close'],['map-city-card','map-city-close']])
 $(sheet).addEventListener('keydown',event=>{if(event.key==='Escape'){event.stopPropagation();$(close).click();}});
$('map-selection-close').addEventListener('click',()=>{
 const trigger=stormDetailTrigger;
 closeSelection();document.querySelector('.brazil-main').scrollTop=0;
 (trigger?.isConnected?trigger:$('map-expand')).focus({preventScroll:true});
});
$('map-expand').addEventListener('click',()=>{
 const expanded=!document.body.classList.contains('map-expanded');
 if(expanded){closeSelection();closeCityCard();setLayerMenu(false);}
 setExpanded(expanded);
 document.querySelector('.brazil-main').scrollTop=0;
});
$('map-details').addEventListener('click',()=>{
 $('map-details-panel').scrollIntoView({block:'start'});
 $('map-return').focus({preventScroll:true});
});
function returnToMap(afterResize){
 document.querySelector('.brazil-main').scrollTop=0;
 requestAnimationFrame(()=>{map?.resize();afterResize?.();});
}
$('map-context-toggle').addEventListener('click',()=>{$('map-context').scrollIntoView({block:'start'});$('context-return').focus({preventScroll:true});});
$('context-return').addEventListener('click',()=>{returnToMap();$('map-context-toggle').focus({preventScroll:true});});
$('map-return').addEventListener('click',()=>{
 returnToMap();
 $('map-details').focus({preventScroll:true});
});
function satelliteCheckbox(){return document.querySelector('#overlay-panel .brazil-satellite-control input[type=checkbox]');}
function quickControls(){
 if(observedRadarOn)return null;
 if(radar?.enabled)return {play:document.querySelector('[data-radar=play]'),frame:document.querySelector('.radar-control input[type=range]'),refresh:document.querySelector('[data-radar=refresh]'),status:document.querySelector('[data-radar=status]')};
 if(satellite?.state.enabled)return {play:document.querySelector('#overlay-panel [data-action=play]'),frame:document.querySelector('#overlay-panel [data-action=frame]'),refresh:document.querySelector('#overlay-panel [data-action=latest]'),status:document.querySelector('#overlay-panel .br-satellite-status')};
 return {play:$('play'),frame:$('frame'),refresh:$('refresh'),status:$('time-label')};
}
function syncQuick(){const ctl=quickControls();$('map-playback').hidden=!ctl;if(!ctl)return;const p=$('quick-play'),f=$('quick-frame'),r=$('quick-refresh');p.disabled=!ctl.play||ctl.play.disabled;p.textContent=/pausar|Ⅱ/i.test(ctl.play?.textContent+' '+ctl.play?.getAttribute('aria-label'))?'Ⅱ':'▶';p.setAttribute('aria-label',p.textContent==='Ⅱ'?'Pausar camada':'Animar camada');r.disabled=!ctl.refresh||ctl.refresh.disabled;f.disabled=!ctl.frame||ctl.frame.disabled;if(ctl.frame){f.min=ctl.frame.min;f.max=ctl.frame.max;f.step=ctl.frame.step||'1';f.value=ctl.frame.value;}$('quick-time').textContent=ctl.status?.textContent||'Aguardando dados';}
$('quick-play').addEventListener('click',()=>{quickControls()?.play?.click();syncQuick();});$('quick-refresh').addEventListener('click',()=>{quickControls()?.refresh?.click();syncQuick();});$('quick-frame').addEventListener('input',()=>{const ctl=quickControls();if(ctl?.frame&&!ctl.frame.disabled){ctl.frame.value=$('quick-frame').value;ctl.frame.dispatchEvent(new Event('input',{bubbles:true}));}syncQuick();});
let quickObserver=null;if(typeof MutationObserver==='function'){quickObserver=new MutationObserver(syncQuick);quickObserver.observe($('map-context'),{subtree:true,childList:true,characterData:true,attributes:true,attributeFilter:['disabled','max','value','aria-label','hidden']});}
function syncOverlays(){
 const satOn=!!satellite?.state.enabled,radarOn=!!radar?.enabled;
 document.body.classList.toggle('observed-mode',satOn||radarOn||observedRadarOn);
 document.querySelectorAll('.brazil-toolbar [data-layer]').forEach(button=>button.setAttribute('aria-pressed',String(!satOn&&!radarOn&&!severeOn&&!observedRadarOn&&button.dataset.layer===layer)));
 $('radar-mini-key').hidden=!radarOn;
 $('map-details').textContent=satOn||radarOn||observedRadarOn?'Ver legenda e fontes':'Ver previsão e fontes';
 $('satellite-toggle').setAttribute('aria-pressed',String(satOn));
 $('radar-toggle').setAttribute('aria-pressed',String(radarOn));
 const satellitePanel=document.querySelector('#overlay-panel .brazil-satellite-control');if(satellitePanel)satellitePanel.hidden=!satOn;
 for(const marker of markers){const element=marker.getElement();element.dataset.observed=String(satOn||radarOn||observedRadarOn);if(satOn||radarOn||observedRadarOn)element.setAttribute('aria-label',city.name+' · '+city.uf+' · referência geográfica');}
 $('overlay-panel').hidden=!satOn&&!radarOn;
 $('map-reading').hidden=!radarOn&&!severeOn;$('radar-key').hidden=!radarOn;
 severe?.raise();syncQuick();
}
$('radar-toggle').addEventListener('click',()=>{
 closeScientificPanels();dismissObservedRadar();if(severeOn)setSevere(false);
 if(!radar){note('Radar ainda indisponível.');return;}
 const next=!radar.enabled;
 if(next&&!severeOn&&satellite?.state.enabled){satelliteCheckbox()?.click();}
 radar.toggle(next);syncOverlays();
});
$('satellite-toggle').addEventListener('click',()=>{
 closeScientificPanels();dismissObservedRadar();if(severeOn)setSevere(false);
 if(!satellite){note('Satélite indisponível.');return;}
 const next=!satellite.state.enabled;
 if(next&&!severeOn&&radar?.enabled)radar.toggle(false);
 satelliteCheckbox()?.click();syncOverlays();
});
function setSevere(next){
 if(next)dismissObservedRadar();severeOn=next;closeSelection();
 $('severe-toggle').setAttribute('aria-pressed',String(severeOn));
 document.body.classList.toggle('severe-mode',severeOn);
 if(map.getLayer('imagery')){
  map.setPaintProperty('imagery','raster-brightness-max',severeOn ? .57 : 1);
  map.setPaintProperty('imagery','raster-saturation',severeOn ? -.46 : .12);
 }
 if(severeOn&&!radar.enabled)radar.toggle(true);
 if(!severeOn&&radar.enabled&&satellite?.state.enabled)satelliteCheckbox()?.click();
 severe.toggle(severeOn);if(severeOn)renderSevereForecast();syncOverlays();
}
function renderSevereForecast(){
 $('severe-overview-city').textContent=city.name+' · '+city.uf;
 const label=$('severe-model-status');
 const codes=forecast?.series[0]?.weather_code;
 if(!codes||Date.now()-lastSuccess>CACHE_MS){
  label.textContent='Sinais horários indisponíveis na previsão principal.';
  return;
 }
 const first=forecast.times.findIndex(time=>time>=M.brHour(Date.now()));
 const hours=first<0?[]:codes.slice(first,first+6);
 const valid=hours.filter(code=>code!==null).length;
 if(!valid){label.textContent='Sinais horários indisponíveis na previsão principal.';return;}
 const hail=hours.findIndex(code=>code===96||code===99);
 label.textContent=(hail>=0?'Possibilidade de granizo às '+forecast.times[first+hail].slice(11,16)+' BRT':
  'Sem sinal de granizo nos horários válidos')+
  ' · Open-Meteo · '+valid+'/6 horários.';
}
function showSevereOverview(){
 pendingSevereOverview=true;
 closeScientificPanels();
 if(document.body.classList.contains('map-expanded'))setExpanded(false);
 showSevere();
 if(!severeOn)return;
 pendingSevereOverview=false;
 renderSevereForecast();
 if(forecast&&!forecast.series[0]?.weather_code)load(true);
 requestAnimationFrame(()=>{
  if(!severeOn||$('severe-panel').hidden)return;
  $('severe-panel').scrollIntoView({block:'start'});
  $('severe-overview-title').focus({preventScroll:true});
 });
}
$('severe-return-map').addEventListener('click',()=>returnToMap(()=> $('severe-toggle').focus({preventScroll:true})));
function showSevere(){
 pendingRadar=false;
 if(regional.opened)regional.close();
 setWeeklyMode(false);
 if(!ready||!severe||!radar){pendingSevere=true;return;}
 pendingSevere=false;if(!severeOn)setSevere(true);
}
$('severe-toggle').addEventListener('click',()=>{
 closeScientificPanels();
 if(!severe||!radar){note('Aguarde o carregamento do mapa.');return;}
 setSevere(!severeOn);setLayerMenu(false);
});
function showSatellite(){dismissObservedRadar();if(regional.opened)regional.close();setWeeklyMode(false);pendingSatellite=true;if(!ready||!satellite)return;pendingSatellite=false;if(radar?.enabled)radar.toggle(false);if(!satellite.state.enabled)satelliteCheckbox()?.click();syncOverlays();}
function showCentral(){if(weekly||regional.opened)showForecast();closeCityCard();setLayerMenu(true);$('meteo-center-close').focus({preventScroll:true});}
function showForecast(){
 closeScientificPanels();
 if(regional.opened)regional.close();
 setWeeklyMode(false);
 dismissObservedRadar(); pendingSevere=false;pendingSevereOverview=false;pendingSatellite=false;pendingRadar=false;
 if(severeOn)setSevere(false);
 if(radar?.enabled)radar.toggle(false);
 if(satellite?.state.enabled)satelliteCheckbox()?.click();
 if(document.body.classList.contains('map-expanded'))setExpanded(false);
 stop();step=0;showValues();syncOverlays();
 document.querySelector('.brazil-main').scrollTop=0;
}
const radarMotionMarkers=[];let observedRadarToken=0;
function syncTrackerPanel(){
 if(stormTrackerOn)$('radar-map-readout').hidden=!$('map-city-card').hidden||!$('map-selection').hidden;
}
let stormProvider='',stormDetailTrigger=null,stormLookup=null,stormRaster=null;
function stormFeatureAt(point){
 if(!stormTrackerOn||!map?.getLayer('br-radar-motion-point'))return null;
 const select=(radius,layer)=>map.queryRenderedFeatures(
  [[point.x-radius,point.y-radius],[point.x+radius,point.y+radius]],{layers:[layer]})[0];
 return select(16,'br-radar-motion-point')||select(8,'br-radar-motion-line')||null;
}
function stormMarkerAt(point){return !!stormFeatureAt(point);}
function openStormDetails(feature,provider,trigger=null){
 if(!stormTrackerOn)return;
 stormLookup?.abort();
 const lookup=new AbortController();
 const data=feature.properties||{},when=Number(data.observedAt),interval=Number(data.intervalMinutes);
 const [lon,lat]=feature.geometry.type==='Point'?feature.geometry.coordinates:[Number(data.lon),Number(data.lat)];
 const content=document.createElement('section');
 content.dataset.stormTrack='true';
 const facts=document.createElement('dl');
 const localHour=at=>new Intl.DateTimeFormat('pt-BR',{timeZone:'America/Sao_Paulo',day:'2-digit',month:'2-digit',hour:'2-digit',minute:'2-digit'}).format(at);
 function fact(label,value){
  const key=document.createElement('dt'),text=document.createElement('dd');
  key.textContent=label;text.textContent=value;facts.append(key,text);
 }
 const location=document.createElement('strong');
 location.className='storm-detail-location';location.textContent='Identificando município e estado…';
 fact('Fonte',provider);
 if(data.experimental===true)fact('Triagem', 'Candidato experimental · rotação não verificada');
 if(Number.isFinite(Number(data.speed)))fact('Velocidade estimada',data.speed+' km/h');
 if(data.direction)fact('Direção estimada',data.direction);
 if(Number.isFinite(when)&&when>0){
  if(Number.isFinite(interval)&&interval>0)fact('Quadros comparados',localHour(when-interval*60000)+' → '+localHour(when)+' BRT');
  else fact('Quadro mais recente',localHour(when)+' BRT');
 }
 if(Number.isFinite(Number(data.peakDbz)))fact('Pico de refletividade',data.peakDbz+' dBZ');
 if(Number.isFinite(lat)&&Number.isFinite(lon))fact('Centro observado',lat.toFixed(3)+'°, '+lon.toFixed(3)+'°');
 const note=document.createElement('small');
 note.textContent='Deslocamento estimado entre as imagens do radar. A seta liga as posições observadas.';
 content.append(location);
 if(stormRaster&&Number.isFinite(lon)&&Number.isFinite(lat)){
  const preview=stormRadarPreview(stormRaster,lon,lat,when,localHour);
  if(preview)content.append(preview);
 }
 content.append(facts,note);
 showSelection(content,'Deslocamento observado');
 stormDetailTrigger=trigger;stormLookup=lookup;
 Promise.resolve(boundaries?.locatePoint?.(lon,lat,lookup.signal)).then(place=>{
  if(lookup.signal.aborted||!location.isConnected)return;
  location.textContent=place?(place.city?place.city+' · '+place.uf:place.state+' · '+place.uf):
   'Município e estado não identificados';
 }).catch(()=>{if(location.isConnected)location.textContent='Localização administrativa indisponível';});
}
function stormRadarPreview(raster,lon,lat,when,format){
 const [[west,north],,[east,south]]=raster.coordinates;
 if(lon<west||lon>east||lat<south||lat>north)return null;
 const figure=document.createElement('figure'),canvas=document.createElement('canvas'),caption=document.createElement('figcaption');
 canvas.width=320;canvas.height=130;
 caption.textContent=when>0?'Radar observado · '+format(when)+' BRT':'Radar observado';
 canvas.setAttribute('aria-label','Recorte do radar no centro observado');
 const image=new Image();
 image.onload=()=>{
  if(!canvas.isConnected)return;
  const merc=v=>Math.asinh(Math.tan(v*Math.PI/180));
  const x=(lon-west)/(east-west)*image.width,y=(merc(north)-merc(lat))/(merc(north)-merc(south))*image.height;
  const width=Math.min(image.width,96),height=Math.min(image.height,40);
  const left=Math.max(0,Math.min(image.width-width,x-width/2)),top=Math.max(0,Math.min(image.height-height,y-height/2));
  const ctx=canvas.getContext('2d');ctx.imageSmoothingEnabled=false;
  ctx.drawImage(image,left,top,width,height,0,0,canvas.width,canvas.height);
  ctx.beginPath();ctx.arc((x-left)/width*canvas.width,(y-top)/height*canvas.height,9,0,2*Math.PI);
  ctx.lineWidth=2;ctx.strokeStyle='#fff';ctx.stroke();
 };
 image.onerror=()=>{figure.remove();};
 image.src=raster.url;
 figure.append(canvas,caption);return figure;
}
function trackerControls(enabled){
 stormTrackerOn=enabled;
 document.body.classList.toggle('storm-tracker-mode',enabled);
 $('radar-map-brazil').hidden=!enabled;
 $('storm-tracker-details').hidden=!enabled;
 $('storm-tracker-details').open=false;
 $('radar-map-return').textContent='Região';
 $('radar-map-clear').textContent='Remover';
}
$('radar-map-brazil').addEventListener('click',radarNationalView);
function clearObservedRadar(){
 observedRadarToken++;
 if($('map-selection-content').querySelector('[data-storm-track]'))closeSelection();
 stormProvider='';stormRaster=null;
 for(const marker of radarMotionMarkers.splice(0))marker.remove();
 for(const id of ['br-radar-motion-label','br-radar-motion-point','br-radar-motion-line'])if(map?.getLayer(id))map.removeLayer(id);
 if(map?.getSource('br-radar-motion'))map.removeSource('br-radar-motion');
 if(map?.getLayer('br-radar-observed-layer'))map.removeLayer('br-radar-observed-layer');
 if(map?.getSource('br-radar-observed'))map.removeSource('br-radar-observed');
 observedRadarOn=false;trackerControls(false);$('radar-map-readout').hidden=true;if(ready)syncOverlays();
}
function dismissObservedRadar(){window.dispatchEvent(new Event('argos-radar-dismiss'));clearObservedRadar();}
function showObservedRadar(url,coordinates,label,motion=null,provider="RainViewer",fitArea=false,trackerSummary=null,tileTemplate=null){
 if(!ready||!active||closed||!map||typeof url!=='string'||!url.startsWith('data:image/png;base64,')||url.length>8*1024*1024||!Array.isArray(coordinates)||coordinates.length!==4||!coordinates.every(p=>Array.isArray(p)&&p.length===2&&p.every(Number.isFinite)))return false;
 if(severeOn)setSevere(false);
 if(radar?.enabled)radar.toggle(false);
 if(satellite?.state.enabled)satelliteCheckbox()?.click();
 clearObservedRadar();closeCityCard();closeSelection();
 try{
  // Use the provider's observed frame tiles directly for RainViewer on Android WebView.
  // The local snapshot still supplies the checked-coverage crop in the detail card.
  const validTiles=provider==='RainViewer'&&typeof tileTemplate==='string'&&
   /^https:\/\/tilecache\.rainviewer\.com\/v2\/radar\/[A-Za-z0-9_-]{1,64}\/256\/\{z\}\/\{x\}\/\{y\}\/2\/1_1[.]png$/.test(tileTemplate);
  const bounds=[coordinates[0][0],coordinates[3][1],coordinates[2][0],coordinates[0][1]];
  const token=++observedRadarToken;
  const installLayer=()=>{
   map.addLayer({id:'br-radar-observed-layer',type:'raster',source:'br-radar-observed',paint:{'raster-opacity':.86,'raster-fade-duration':0,'raster-resampling':'nearest'}});
   // Validacao do MapLibre falha em silencio: sem fonte/camada de verdade
   // nao e sucesso, senao o retorno true mente para quem chamou.
   if(!map.getSource('br-radar-observed')||!map.getLayer('br-radar-observed-layer'))throw Error('observed radar source rejected');
  };
  if(validTiles){
   map.addSource('br-radar-observed',{type:'raster',tiles:[tileTemplate],tileSize:256,maxzoom:7,bounds,attribution:provider});
   installLayer();
  }else{
   // Dimensoes do PNG pelo cabecalho IHDR, sem decodificar a imagem inteira.
   const head=atob(url.slice('data:image/png;base64,'.length).slice(0,44));
   const pngSize=head.length>=24?[0,1].map(i=>(head.charCodeAt(16+4*i)<<24)|(head.charCodeAt(17+4*i)<<16)|(head.charCodeAt(18+4*i)<<8)|head.charCodeAt(19+4*i)):null;
   const squarePot=pngSize&&pngSize[0]===pngSize[1]&&pngSize[0]>0&&(pngSize[0]&(pngSize[0]-1))===0;
   if(!squarePot){
    // A fonte image do MapLibre so aceita type/url/coordinates no spec:
    // attribution nela reprova a validacao e o addSource retorna em
    // silencio sem adicionar nada (o provedor ja vai no rotulo do readout).
    map.addSource('br-radar-observed',{type:'image',url,coordinates});
    installLayer();
   }else{
    // Imagem quadrada potencia de dois (mosaico real 256/1024) na fonte
    // image vira retangulo preto opaco: o desenho raster pede min-filter
    // com mipmaps, a textura da fonte image nao gera mipmaps e o WebGL
    // amostra textura incompleta como (0,0,0,1), apagando o alfa do eco.
    // Fora desse tamanho o proprio MapLibre rebaixa o filtro e compoe.
    // Saida: decodificar para canvas com uma coluna transparente a mais
    // (nao-potencia-de-dois) e estender a borda leste na mesma fracao,
    // para o eco ficar exatamente onde estava.
    const size=pngSize[0],image=new Image();
    image.onload=()=>{
     if(token!==observedRadarToken||closed||!active||!map)return;
     try{
      const canvas=document.createElement('canvas');canvas.width=size+1;canvas.height=size;
      canvas.getContext('2d').drawImage(image,0,0);
      const dx=(coordinates[1][0]-coordinates[0][0])/size;
      const padded=coordinates.map((point,index)=>index===1||index===2?[point[0]+dx,point[1]]:point);
      map.addSource('br-radar-observed',{type:'canvas',canvas,animate:false,coordinates:padded});
      installLayer();
      const source=map.getSource('br-radar-observed');source.play();source.pause();map.triggerRepaint();
     }catch{if(token===observedRadarToken)clearObservedRadar();}
    };
    image.onerror=()=>{if(token===observedRadarToken)clearObservedRadar();};
    image.src=url;
   }
  }
  if(motion?.type==='FeatureCollection'&&Array.isArray(motion.features)&&motion.features.length<=160&&motion.features.length){
   map.addSource('br-radar-motion',{type:'geojson',data:motion,attribution:'Deslocamento estimado entre quadros observados · '+provider});
   map.addLayer({id:'br-radar-motion-line',type:'line',source:'br-radar-motion',filter:['==',['geometry-type'],'LineString'],paint:{'line-color':'#ffffff','line-width':3,'line-opacity':.95}});
   map.addLayer({id:'br-radar-motion-point',type:'circle',source:'br-radar-motion',filter:['==',['geometry-type'],'Point'],paint:{'circle-radius':6,'circle-color':['case',['==',['get','experimental'],true],'#d8adff','#ff9b32'],'circle-stroke-color':'#ffffff','circle-stroke-width':2}});
   // Local DOM text avoids unavailable vector glyph endpoints and works offline.
   for(const feature of motion.features){
    if(feature.geometry.type!=='Point')continue;
    const el=document.createElement(trackerSummary?'button':'span');el.className='radar-motion-marker';
    const label=document.createElement('span');label.textContent=feature.properties.label;el.append(label);
    if(trackerSummary){
     el.type='button';
     el.setAttribute('aria-label','Detalhes do deslocamento · '+label.textContent);
     el.addEventListener('click',event=>{event.stopPropagation();openStormDetails(feature,provider,el);});
    }
    radarMotionMarkers.push(new maplibregl.Marker({element:el,anchor:'top',offset:[0,7]}).setLngLat(feature.geometry.coordinates).addTo(map));
   }
  }
  stormProvider=provider;stormRaster=trackerSummary?{url,coordinates}:null;trackerControls(!!trackerSummary);
  if(trackerSummary)$('storm-tracker-source').textContent=label;
  observedRadarOn=true;$('radar-map-label').textContent=trackerSummary||label;$('radar-map-readout').hidden=false;
  if(document.body.classList.contains('map-expanded'))setExpanded(false);
  syncOverlays();
  returnToMap(()=>{
   if(!motion||!active||closed||!observedRadarOn||token!==observedRadarToken)return;
   const positions=(motion.features||[]).flatMap(({geometry})=>geometry.type==='Point'?[geometry.coordinates]:geometry.type==='LineString'?geometry.coordinates:[]);
   const points=positions.length&&!fitArea?positions:coordinates;
   const bounds=points.reduce((box,point)=>box.extend(point),new maplibregl.LngLatBounds());
   map.fitBounds(bounds,{padding:trackerSummary?{top:32,bottom:110,left:32,right:32}:36,maxZoom:positions.length?8:7,duration:matchMedia('(prefers-reduced-motion: reduce)').matches?0:550});
  });
  return true;
 }catch{clearObservedRadar();return false;}
}
function radarNationalView(){
 returnToMap(()=>{if(active&&!closed)map?.fitBounds([[-74,-34],[-34,6]],{padding:16,maxZoom:4,duration:0});});
}
function clearStations(){
 if(map?.getLayer('br-inmet-stations')){
  map.off('click','br-inmet-stations',stationClick);map.removeLayer('br-inmet-stations');
 }
 if(map?.getSource('br-inmet-stations'))map.removeSource('br-inmet-stations');
}
function stationClick(e){
 closeCityCard();closeSelection();$('map-context').scrollIntoView({block:'start'});
 const id=e.features?.[0]?.properties?.id;
 if(typeof id==='string'&&/^(?:INMET:[A-Z0-9]{4,5}|METAR:SB[A-Z]{2}|CEMADEN:[0-9]{1,15})$/.test(id))window.dispatchEvent(new CustomEvent('argos-station-select',{detail:id}));
}
function showStations(geo){
 if(!ready||!active||closed||!map||geo?.type!=='FeatureCollection'||!Array.isArray(geo.features)||geo.features.length>10000)return false;
 clearStations();
 try{
  map.addSource('br-inmet-stations',{type:'geojson',data:geo,attribution:'INMET / NOAA Aviation Weather Center / CEMADEN'});
  map.addLayer({id:'br-inmet-stations',type:'circle',source:'br-inmet-stations',paint:{'circle-color':['match',['get','kind'],'automatic','#65d9ed','airport','#73e1a3','rain_gauge',['match',['get','rainBand'],'missing','#7d8795','zero','#b4d8e8','light','#48cae4','moderate','#69d17c','high','#f0b84b','very_high','#ef6666','#7d8795'],'#e5bd75'],'circle-radius':['interpolate',['linear'],['zoom'],2,2.5,6,4,10,6],'circle-stroke-width':1,'circle-stroke-color':'#101010','circle-opacity':.95}});
  map.on('click','br-inmet-stations',stationClick);return true;
 }catch{clearStations();return false;}
}
window.MonitorMap={showNationalMonitor:()=>{showForecast();returnToMap();map?.jumpTo({center:[-53,-15],zoom:2.65});return ready&&active&&!closed?map:null;},comparisonMap:()=>ready&&active&&!closed?map:null,clearStations,showStations,closeScientificPanels,closeStationMenu:()=>{setLayerMenu(false);closeSelection();closeCityCard();},clearObservedRadar,showObservedRadar,radarNationalView,pause,resume,close,showSatellite,showSevere,showSevereOverview,showForecast,showWeekly,showCentral,showMainRadar,setHomeCity,mapCenter:()=>ready&&active&&!closed&&map?{lon:map.getCenter().lng,lat:map.getCenter().lat,zoom:map.getZoom()}:null,selectedCity:()=>({lon:city.lon,lat:city.lat,name:city.name+' · '+city.uf}),returnToMap,openStormTrackerPanel:()=>{setLayerMenu(false);closeSelection();closeCityCard();$('storm-tracker-panel').hidden=false;$('storm-tracker-panel').scrollIntoView({block:'start'});}};window.addEventListener('pagehide',close);
initMap();loadCities();
})();


