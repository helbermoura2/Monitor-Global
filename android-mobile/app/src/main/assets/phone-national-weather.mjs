const $=id=>document.getElementById(id),panel=$('national-monitor-panel'),status=$('national-monitor-status'),details=$('national-monitor-detail');
const localForecast=$('national-monitor-local');
const url='https://black-sky-9ba0.terrestre.workers.dev/national-weather-monitor';
const source='national-weather-monitor',layers=['national-monitor-pairs','national-monitor-potential','national-monitor-potential-edge','national-monitor-points'];
let triage=false;
let map=null,active=false,controller=null,timer=null,serial=0,layerClick=null;
function cleanup(){clearTimeout(timer);controller?.abort();controller=null;serial++;if(map){if(layerClick)map.off('click',layerClick);layerClick=null;for(const id of layers)if(map.getLayer(id))map.removeLayer(id);if(map.getSource(source))map.removeSource(source);}map=null;active=false;panel.hidden=true;}
function validPoint(lon,lat){return Number.isFinite(lon)&&Number.isFinite(lat)&&lon>=-75&&lon<=-28&&lat>=-35&&lat<=6;}
const modelName=model=>model==='icon_seamless'?'ICON':model==='ncep_gfs_seamless'?'GFS':'';
const clock=at=>new Date(at).toLocaleString('pt-BR',{timeZone:'America/Sao_Paulo',day:'2-digit',month:'2-digit',hour:'2-digit',minute:'2-digit'})+' BRT';
const hour=3600000;
function validHour(sig,now){return Number.isFinite(sig?.at)&&sig.at+hour>now&&sig.at<=now+7*hour;}
function box(w,s,e,n){return {type:'Polygon',coordinates:[[[w,s],[e,s],[e,n],[w,n],[w,s]]]};}
function potentialFeature(point,now){
 const periods=(Array.isArray(point.potential)?point.potential:[]).slice(0,6).filter(item=>validHour(item,now)&&Array.isArray(item.profiles));
 for(const item of periods){
  const profiles=item.profiles.slice(0,2).filter(p=>p&&modelName(p.model)&&Number.isFinite(p.cape)&&p.cape>=1000&&p.cape<=15000&&
   Number.isFinite(p.shear850500)&&p.shear850500>=15&&p.shear850500<=225);
  if(!profiles.length)continue;
  const readings=profiles.map(p=>modelName(p.model)+': CAPE '+p.cape+' J/kg · cisalhamento '+p.shear850500.toLocaleString('pt-BR')+' m/s');
  const {lon,lat}=point,half=.4;
  return {type:'Feature',geometry:box(lon-half,lat-half,lon+half,lat+half),properties:{
   kind:'potential',label:'Ambiente favorável no ponto · '+readings.join(' | '),at:item.at,lon,lat}};
 }
 return null;
}
function features(data,now){
 const f=[];
 for(const p of (data.forecast?.samples||[]).slice(0,100)){
  if(!p||!validPoint(p.lon,p.lat))continue;
  const environment=potentialFeature(p,now);if(environment)f.push(environment);
  if(triage||!Array.isArray(p.signals))continue;
  const signals=p.signals.filter(x=>validHour(x,now)&&[96,99].includes(x.code));
  const chosen=signals.find(x=>x.agreement==='both')||signals[0];
  if(!chosen)continue;
  const models=(Array.isArray(chosen.hailModels)?chosen.hailModels:[]).map(modelName).filter(Boolean).join(' + ');
  const agreement=chosen.agreement==='both'?'both':'single';
  f.push({type:'Feature',geometry:{type:'Point',coordinates:[p.lon,p.lat]},properties:{kind:'hail',agreement,label:'Possibilidade de granizo · '+(models||'modelo')+(agreement==='both'?' (concordância)':' (sinal isolado)'),at:chosen.at}});
 }
 for(const p of (triage?[]:(data.radar?.pairs||[]).slice(0,100))){
  const b=p.bounds;if(!Array.isArray(b)||b.length!==4||!b.every(Number.isFinite)||b[0]< -85||b[2]> -20||b[1]< -40||b[3]>15||b[2]<=b[0]||b[3]<=b[1]||b[2]-b[0]>15||b[3]-b[1]>15||!Number.isFinite(p.at)||p.at>now||now-p.at>5400000)continue;
  f.push({type:'Feature',geometry:box(...b),properties:{kind:'pair',label:String(p.radar).slice(0,80)+' · pares CAPPI disponíveis',at:p.at}});
 }
 return {type:'FeatureCollection',features:f};
}
function render(data){if(!active||!map||data?.policy!=='national-meteo-v1'||!Array.isArray(data.forecast?.samples)||!Array.isArray(data.radar?.pairs))throw Error('Dados indisponíveis');
 const now=Date.now();
 const forecastReady=data.forecast.status!=='unavailable'&&Number.isFinite(data.forecast.at)&&data.forecast.at<=now+60000&&
  now-data.forecast.at<4*hour&&(!Number.isFinite(data.forecast.validUntil)||data.forecast.validUntil>now)&&
  (!triage||data.forecast.validUntil>now&&data.forecast.environmentValid>0);
 const geo=features({...data,forecast:forecastReady?data.forecast:null},now);
 if(map.getSource(source))map.getSource(source).setData(geo);else{
 map.addSource(source,{type:'geojson',data:geo});
 map.addLayer({id:layers[0],type:'line',source,filter:['==',['get','kind'],'pair'],paint:{'line-color':'#72c9ff','line-dasharray':[2,2],'line-width':2}});
 map.addLayer({id:layers[1],type:'fill',source,filter:['==',['get','kind'],'potential'],paint:{'fill-color':triage?'#4594c9':'#e98334','fill-opacity':.36}});
 map.addLayer({id:layers[2],type:'line',source,filter:['==',['get','kind'],'potential'],paint:{'line-color':triage?'#6bc5ed':'#ffb66d','line-width':2}});
 map.addLayer({id:layers[3],type:'circle',source,filter:['==',['get','kind'],'hail'],paint:{'circle-color':'#bb72fa','circle-radius':['case',['==',['get','agreement'],'both'],9,5],'circle-stroke-color':['case',['==',['get','agreement'],'both'],'#fff','#111'],'circle-stroke-width':['case',['==',['get','agreement'],'both'],2,1]}});
 layerClick=e=>{
  const selected=map.queryRenderedFeatures(e.point,{layers:[layers[3],layers[1],layers[0]]})[0];
  if(!selected)return;
  const result=details.querySelector('[data-national-selection]')||document.createElement('p');
  result.dataset.nationalSelection='true';
  result.textContent=selected.properties.label+' · '+clock(Number(selected.properties.at));
  details.prepend(result);panel.scrollIntoView({block:'start'});
 };map.on('click',layerClick);
 }
 const forecast=!forecastReady?'previsão indisponível':data.forecast.valid+'/'+data.forecast.total+' pontos válidos'+(Number.isInteger(data.forecast.complete)?' · '+data.forecast.complete+' com dois modelos':' · somente ICON')+(data.forecast.status==='partial'?' · cobertura parcial':'');
 localForecast.hidden=triage||forecastReady;
 const radar=data.radar.status==='unavailable'?'catálogo indisponível':geo.features.filter(x=>x.properties.kind==='pair').length+' radares com pares'+(data.radar.status==='partial'?' · parcial':'');
 status.textContent=triage?(forecastReady?geo.features.length+' ponto(s) favorável(is) na amostragem':'Triagem temporariamente indisponível'):forecast+' · '+radar;
 details.replaceChildren();
 const line=text=>{const p=document.createElement('p');p.textContent=text;details.append(p);};
 if(forecastReady){
  line('Modelos consultados em '+clock(data.forecast.at)+(Number.isFinite(data.forecast.validUntil)?' · previsão válida até '+clock(data.forecast.validUntil):'')+'.');
  if(Number.isInteger(data.forecast.environmentValid))line('Cobertura de CAPE e cisalhamento: '+data.forecast.environmentValid+'/'+data.forecast.total+' pontos.');
 }
 if(!triage&&data.radar.status!=='unavailable'&&data.radar.at>0){
  const regions=Array.isArray(data.radar.regions)?data.radar.regions:null;
  line('Catálogo INPE consultado em '+clock(data.radar.at)+(regions?' · '+regions.filter(r=>r.status!=='unavailable').length+'/'+regions.length+' regiões consultadas':'')+'. O mapa exibe somente pares recentes.');
 }
 if(!triage){
 line('Roxo: granizo possível · círculo maior: ICON e GFS concordam na mesma hora. Contorno azul: dados CAPPI disponíveis, não confirma tempestade.');
 line('Quadrícula laranja: ambiente favorável no ponto amostrado (CAPE ≥ 1.000 J/kg e cisalhamento 850–500 hPa ≥ 15 m/s). Os limites da quadrícula servem para localizar a amostra. A previsão não é alerta oficial.');
 for(const [kind,label] of [['hail','Possibilidade de granizo'],['potential','Ambiente favorável'],['pair','Pares de radar para análise']]){
  const available=kind==='pair'?data.radar.status!=='unavailable':forecastReady&&(kind!=='potential'||data.forecast.environmentValid>0);
  if(available)line(label+': '+geo.features.filter(x=>x.properties.kind===kind).length+' '+(kind==='pair'?'regiões':'pontos da amostragem'));
 }
 }
 for(const feature of geo.features.filter(x=>x.properties.kind!=='pair').slice(0,15)){
  const [lon,lat]=feature.properties.kind==='potential'?[feature.properties.lon,feature.properties.lat]:feature.geometry.coordinates;
  const button=document.createElement('button');button.type='button';button.textContent=feature.properties.label+' · '+lat.toFixed(2)+', '+lon.toFixed(2);
  button.addEventListener('click',()=>{map?.jumpTo({center:[lon,lat],zoom:6});window.MonitorMap?.returnToMap?.();});details.append(button);
 }

}
async function load(){if(!active||controller)return;const ticket=++serial,c=new AbortController();controller=c;const timeout=setTimeout(()=>c.abort(),65000);
 try{const r=await fetch(url,{signal:c.signal,credentials:'omit',redirect:'error'});if(!r.ok)throw Error('fonte');const raw=await r.text();if(raw.length>200000)throw Error('size');if(ticket===serial)render(JSON.parse(raw));}
 catch{if(ticket===serial&&active){if(map?.getSource(source))map.getSource(source).setData({type:'FeatureCollection',features:[]});details.replaceChildren();status.textContent=triage?'Triagem temporariamente indisponível.':'Monitor nacional temporariamente indisponível. Isso não significa ausência de tempestades.';localForecast.hidden=triage;}}
 finally{clearTimeout(timeout);if(controller===c){controller=null;if(active)timer=setTimeout(load,5*60000);}}
}
function open(mode){
 cleanup();
 triage=mode;
 map=window.MonitorMap?.showNationalMonitor?.();
 panel.hidden=false;
 localForecast.hidden=true;
 details.replaceChildren();
 $('national-monitor-title').textContent=triage?'SUPERCÉLULAS · TRIAGEM POR MODELO':'MONITOR BRASIL · AUTOMÁTICO';
 $('national-monitor-legend').textContent=triage
  ?'Quadrados azuis: ambiente favorável no ponto amostrado. CAPE ≥ 1.000 J/kg e cisalhamento 850–500 hPa ≥ 15 m/s. A rotação ainda requer dados Doppler.'
  :'Roxo: código de granizo previsto · amarelo: trovoada prevista · azul tracejado: região de produto com pares de radar, não tempestade confirmada.';
 $('national-monitor-radar-source').hidden=triage;
 if(!map){status.textContent='Mapa ainda indisponível. Abra a Central novamente.';return;}
 active=true;
 status.textContent=triage?'Consultando os modelos…':'Consultando fontes nacionais…';
 load();
}
$('national-monitor-toggle').addEventListener('click',()=>open(false));
$('supercell-triage-toggle')?.addEventListener('click',()=>open(true));
$('national-monitor-close').addEventListener('click',()=>{cleanup();window.MonitorMap?.returnToMap?.();});
window.addEventListener('argos-national-monitor-pause',cleanup);
