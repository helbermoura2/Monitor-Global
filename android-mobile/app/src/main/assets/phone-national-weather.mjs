const $=id=>document.getElementById(id),panel=$('national-monitor-panel'),status=$('national-monitor-status'),details=$('national-monitor-detail');
const localForecast=$('national-monitor-local');
const url='https://black-sky-9ba0.terrestre.workers.dev/national-weather-monitor';
const source='national-weather-monitor',layers=['national-monitor-pairs','national-monitor-points'];
let map=null,active=false,controller=null,timer=null,serial=0,layerClick=null;
function cleanup(){clearTimeout(timer);controller?.abort();controller=null;serial++;if(map){if(layerClick)for(const id of layers)map.off('click',id,layerClick);layerClick=null;for(const id of layers)if(map.getLayer(id))map.removeLayer(id);if(map.getSource(source))map.removeSource(source);}map=null;active=false;panel.hidden=true;}
function validPoint(lon,lat){return Number.isFinite(lon)&&Number.isFinite(lat)&&lon>=-75&&lon<=-28&&lat>=-35&&lat<=6;}
function features(data,now){
 const f=[];
 for(const p of (data.forecast?.samples||[]).slice(0,100)){
  if(!validPoint(p.lon,p.lat)||!Array.isArray(p.signals))continue;
  const signals=p.signals.filter(x=>Number.isFinite(x.at)&&x.at>=now-3600000&&x.at<=now+7*3600000&&[95,96,99].includes(x.code));
  if(!signals.length)continue;const hail=signals.some(x=>x.code===96||x.code===99);
  const relevant=signals.filter(x=>hail?[96,99].includes(x.code):x.code===95),chosen=relevant.find(x=>x.agreement==='both')||relevant[0];
  const modelNames=(hail?chosen.hailModels:chosen.stormModels)||['icon_seamless'];
  const models=modelNames.map(m=>m==='icon_seamless'?'ICON':m==='ncep_gfs_seamless'?'GFS':'').filter(Boolean).join(' + ');
  const agreement=chosen.agreement==='both'?'both':'single';
  f.push({type:'Feature',geometry:{type:'Point',coordinates:[p.lon,p.lat]},properties:{kind:hail?'hail':'thunder',agreement,label:(hail?'Possibilidade de granizo':'Possibilidade de trovoada')+' · '+(models||'modelo')+(agreement==='both'?' (concordância)':' (sinal isolado)'),at:chosen.at}});
 }
 for(const p of (data.radar?.pairs||[]).slice(0,100)){
  const b=p.bounds;if(!Array.isArray(b)||b.length!==4||!b.every(Number.isFinite)||b[0]< -85||b[2]> -20||b[1]< -40||b[3]>15||b[2]<=b[0]||b[3]<=b[1]||b[2]-b[0]>15||b[3]-b[1]>15||!Number.isFinite(p.at)||p.at>now||now-p.at>5400000)continue;
  f.push({type:'Feature',geometry:{type:'Polygon',coordinates:[[[b[0],b[1]],[b[2],b[1]],[b[2],b[3]],[b[0],b[3]],[b[0],b[1]]]]},properties:{kind:'pair',label:String(p.radar).slice(0,80)+' · pares CAPPI disponíveis',at:p.at}});
 }
 return {type:'FeatureCollection',features:f};
}
function render(data){if(!active||!map||data?.policy!=='national-meteo-v1'||!Array.isArray(data.forecast?.samples)||!Array.isArray(data.radar?.pairs))throw Error('Dados indisponíveis');
 const geo=features(data,Date.now());
 if(map.getSource(source))map.getSource(source).setData(geo);else{
 map.addSource(source,{type:'geojson',data:geo});
 map.addLayer({id:layers[0],type:'line',source,filter:['==',['get','kind'],'pair'],paint:{'line-color':'#72c9ff','line-dasharray':[2,2],'line-width':2}});
 map.addLayer({id:layers[1],type:'circle',source,filter:['!=',['get','kind'],'pair'],paint:{'circle-color':['match',['get','kind'],'hail','#bb72fa','#ffd259'],'circle-radius':['case',['==',['get','agreement'],'both'],9,5],'circle-stroke-color':['case',['==',['get','agreement'],'both'],'#fff','#111'],'circle-stroke-width':['case',['==',['get','agreement'],'both'],2,1]}});
 layerClick=e=>{const selected=e.features?.[0];if(!selected)return;const text=document.createElement('p');text.textContent=selected.properties.label+' · '+new Date(Number(selected.properties.at)).toLocaleString('pt-BR',{timeZone:'America/Sao_Paulo'});details.prepend(text);panel.scrollIntoView({block:'start'});};for(const id of layers)map.on('click',id,layerClick);
 }
 const forecast=data.forecast.status==='unavailable'?'previsão indisponível':data.forecast.valid+'/'+data.forecast.total+' pontos válidos'+(Number.isInteger(data.forecast.complete)?' · '+data.forecast.complete+' com dois modelos':' · somente ICON')+(data.forecast.status==='partial'?' · cobertura parcial':'');
 localForecast.hidden=data.forecast.status!=='unavailable';
 const radar=data.radar.status==='unavailable'?'catálogo indisponível':geo.features.filter(x=>x.properties.kind==='pair').length+' radares com pares'+(data.radar.status==='partial'?' · parcial':'');
 status.textContent=forecast+' · '+radar+' · atualização automática enquanto aberto. '+(data.forecast.at?'Consulta de modelos: '+new Date(data.forecast.at).toLocaleTimeString('pt-BR',{timeZone:'America/Sao_Paulo'}):'');
 details.replaceChildren();
 const legend=document.createElement('p');legend.textContent='Amarelo: trovoada prevista · roxo: granizo possível · círculo maior: ICON e GFS concordam na mesma hora. Contorno azul: dados CAPPI disponíveis, não confirma tempestade. Previsão não é alerta oficial.';details.append(legend);
 for(const kind of ['hail','thunder','pair']){const count=geo.features.filter(x=>x.properties.kind===kind).length;const p=document.createElement('p');p.textContent=(kind==='hail'?'Possibilidade de granizo':kind==='thunder'?'Possibilidade de trovoada':'Pares de radar para análise')+': '+count+' '+(kind==='pair'?'regiões':'pontos da amostragem');details.append(p);}
 for(const feature of geo.features.filter(x=>x.properties.kind!=='pair').slice(0,15)){const [lon,lat]=feature.geometry.coordinates;const button=document.createElement('button');button.type='button';button.textContent=feature.properties.label+' · '+lat.toFixed(2)+', '+lon.toFixed(2);button.addEventListener('click',()=>{map?.jumpTo({center:[lon,lat],zoom:6});window.MonitorMap?.returnToMap?.();});details.append(button);}
}
async function load(){if(!active||controller)return;const ticket=++serial,c=new AbortController();controller=c;const timeout=setTimeout(()=>c.abort(),65000);
 try{const r=await fetch(url,{signal:c.signal,credentials:'omit',redirect:'error'});if(!r.ok)throw Error('fonte');const raw=await r.text();if(raw.length>200000)throw Error('size');if(ticket===serial)render(JSON.parse(raw));}
 catch{if(ticket===serial&&active){if(map?.getSource(source))map.getSource(source).setData({type:'FeatureCollection',features:[]});details.replaceChildren();status.textContent='Monitor nacional temporariamente indisponível. Isso não significa ausência de tempestades.';localForecast.hidden=false;}}
 finally{clearTimeout(timeout);if(controller===c){controller=null;if(active)timer=setTimeout(load,5*60000);}}
}
$('national-monitor-toggle').addEventListener('click',()=>{cleanup();map=window.MonitorMap?.showNationalMonitor?.();panel.hidden=false;localForecast.hidden=true;if(!map){status.textContent='Mapa ainda indisponível. Abra a Central novamente.';return;}active=true;status.textContent='Consultando fontes nacionais…';load();});
$('national-monitor-close').addEventListener('click',()=>{cleanup();window.MonitorMap?.returnToMap?.();});
window.addEventListener('argos-national-monitor-pause',cleanup);
