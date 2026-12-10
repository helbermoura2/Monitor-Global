/* Argos Orbis mobile map: lightweight clusters, verified administrative contours
 * and transparent distinction between observed imagery and forecast metadata. */
(function(){'use strict';
const $=id=>document.getElementById(id);
const notice=$('notice'),retry=$('retry'),empty=$('empty'),reference=$('reference');
let map=null,satellite=null,boundaries=null,loaded=false,active=true,events=[],focus=null,markers=new Map(),fitted=false,tileErrors=0,needsReload=false;
let filter={region:'world',hours:0,minMagnitude:0},opacity=70;
const ACTIVE_TSUNAMI_STATES=new Set(['warning','watch','advisory']);
const MIN_ZOOM=-1,MAX_ZOOM=14,MAX_LATITUDE=85.05112878;
// Preserve quiet/ended bulletins in the native history, but do not pin them as an active threat.
const onAlertMap=e=>e.kind!=='tsunami'||ACTIVE_TSUNAMI_STATES.has(String(e.state||''));
const valid=e=>e&&Number.isFinite(e.longitude)&&Number.isFinite(e.latitude)&&Math.abs(e.longitude)<=180&&Math.abs(e.latitude)<=MAX_LATITUDE;
const nearestLongitude=(longitude,center)=>longitude+360*Math.round((center-longitude)/360);
function constrainCamera(center,requestedZoom){
 const zoom=Math.max(MIN_ZOOM,Math.min(MAX_ZOOM,requestedZoom));
 // On a tall screen, allow margins above and below the world instead of forcing a zoom-in.
 const margin=Math.min(.5,$('map').clientHeight/(2*512*2**zoom));
 const latitude=Math.max(-MAX_LATITUDE,Math.min(MAX_LATITUDE,center.lat));
 const mercator=maplibregl.MercatorCoordinate.fromLngLat([center.lng,latitude]);
 mercator.y=Math.max(margin,Math.min(1-margin,mercator.y));
 return {center:mercator.toLngLat(),zoom};
}
const haversine=(a,b,c,d)=>{
 const rad=Math.PI/180,dy=(c-a)*rad,dx=(d-b)*rad;
 return 12742*Math.asin(Math.sqrt(Math.min(1,Math.sin(dy/2)**2+Math.cos(a*rad)*Math.cos(c*rad)*Math.sin(dx/2)**2)));
};
const magSize=m=>!Number.isFinite(m)?'s':m<3?'xs':m<5?'s':m<6?'m':m<7?'l':'xl';
const ageBand=t=>{const h=(Date.now()-t)/3600000;return h<24?'fresh':h<72?'day':'old';};
const depthBand=d=>!Number.isFinite(d)?'':d<70?'shallow':d>=300?'deep':'mid';
function pga(mag,depth,km){
 const h=Number.isFinite(depth)&&depth>0?Math.max(1,depth):10,correction=Math.log10(h+160)-Math.log10(160);
 const adjusted=mag+.4*correction,distance=Math.sqrt(h*h+4*6379*(6379-h)*Math.sin(km/(2*6379))**2)/(1+.75*correction);
 return Math.pow(10,adjusted*.575)/(.36*Math.pow(distance,1.25+adjusted/22)+10);
}
function extentKm(mag,depth,threshold){let lo=0,hi=12000;for(let i=0;i<32;i++){const mid=(lo+hi)/2;if(pga(mag,depth,mid)>=threshold)lo=mid;else hi=mid;}return lo;}
function circleRing(lng,lat,radiusKm){
 const ring=[],delta=radiusKm/6371,phi1=lat*Math.PI/180,lambda1=lng*Math.PI/180;
 for(let i=0;i<=72;i++){
  const bearing=i/72*2*Math.PI;
  const phi2=Math.asin(Math.sin(phi1)*Math.cos(delta)+Math.cos(phi1)*Math.sin(delta)*Math.cos(bearing));
  const lambda2=lambda1+Math.atan2(Math.sin(bearing)*Math.sin(delta)*Math.cos(phi1),Math.cos(delta)-Math.sin(phi1)*Math.sin(phi2));
  ring.push([((lambda2*180/Math.PI+540)%360)-180,phi2*180/Math.PI]);
 }
 return ring;
}
let platesOn=false;
function drawIntensity(event){
 if(!map||!loaded)return;
 const source=map.getSource('argos-intensity');
 const features=[];
 if(event&&event.kind==='earthquake'&&Number.isFinite(event.magnitude)&&event.magnitude>=2){
  for(const [label,threshold,color] of [['II',1,'#4a9adc'],['IV',5,'#82d6ff'],['VI',26,'#ffff00']]){
   const radius=extentKm(event.magnitude,event.depth,threshold);
   if(radius>=3)features.push({type:'Feature',properties:{label,color},geometry:{type:'Polygon',coordinates:[circleRing(event.longitude,event.latitude,radius)]}});
  }
 }
 const data={type:'FeatureCollection',features};
 if(source)source.setData(data);
 else{
  map.addSource('argos-intensity',{type:'geojson',data});
  map.addLayer({id:'argos-intensity-fill',type:'fill',source:'argos-intensity',paint:{'fill-color':['get','color'],'fill-opacity':.14}});
  map.addLayer({id:'argos-intensity-line',type:'line',source:'argos-intensity',paint:{'line-color':['get','color'],'line-width':1.6,'line-opacity':.85,'line-dasharray':[3,2]}});
 }
}
function info(message,canRetry){empty.hidden=true;notice.textContent=message;notice.hidden=false;retry.hidden=!canRetry;}
function removeMarkers(){for(const {marker} of markers.values())marker.remove();markers.clear();}
function details(id){if(window.MonitorMapBridge&&typeof window.MonitorMapBridge.selectEvent==='function')window.MonitorMapBridge.selectEvent(id);}
function date(epoch){return Number.isFinite(epoch)&&epoch>0?new Date(epoch).toLocaleString('pt-BR',{timeZone:'America/Sao_Paulo',day:'2-digit',month:'2-digit',hour:'2-digit',minute:'2-digit'} )+' BRT':'Horário não informado';}
function button(label,onClick){const b=document.createElement('button');b.type='button';b.textContent=label;b.addEventListener('click',onClick);return b;}
function eventSummary(event,action='Ver detalhes'){
 const content=document.createElement('section');
 const title=document.createElement('strong');title.textContent=event.title||'Evento monitorado';content.appendChild(title);
 const specs=document.createElement('div');
 const detailsList=[];
 if(Number.isFinite(event.magnitude))detailsList.push('Magnitude '+event.magnitude.toLocaleString('pt-BR',{minimumFractionDigits:1,maximumFractionDigits:1}));
 if(Number.isFinite(event.depth))detailsList.push('Prof. '+Math.round(event.depth)+' km');
 if(event.kind==='tsunami')detailsList.push(({warning:'Alerta de tsunami',advisory:'Aviso de tsunami',watch:'Vigilância de tsunami'})[event.state]||'Boletim de tsunami');
 specs.textContent=detailsList.join(' · ')||'Registro monitorado';content.appendChild(specs);
 const when=document.createElement('small');when.textContent=date(event.eventTime);content.appendChild(when);
 if(event.kind==='earthquake'&&Number.isFinite(event.magnitude)&&event.magnitude>=2){
  const note=document.createElement('small');
  note.textContent='Círculos no mapa: intensidade estimada (modelo radial MMI II/IV/VI), não é ShakeMap oficial.';
  content.appendChild(note);
 }
 if(event.source){const source=document.createElement('small');source.textContent='Fonte: '+event.source;content.appendChild(source);}
 const detailButton=button(action,()=>details(event.id));
 if(action!=='Ver detalhes')detailButton.setAttribute('aria-label',action+' · '+title.textContent);
 content.appendChild(detailButton);
 return content;
}
function eventList(list){
 const content=document.createElement('div');content.className='argos-event-list';
 for(const event of list)content.appendChild(eventSummary(event,'Abrir registro'));
 return content;
}
let sheetTrigger=null;
function expandSheet(expanded){
 const sheet=$('event-sheet'),toggle=$('event-sheet-expand');
 sheet.classList.toggle('is-expanded',expanded);
 toggle.setAttribute('aria-expanded',String(expanded));
 toggle.textContent=expanded?'Recolher':'Expandir';
}
function closeSheet(restoreFocus=false){
 const sheet=$('event-sheet');
 drawIntensity(null);
 if(sheet.hidden)return;
 sheet.hidden=true;
 $('event-sheet-content').replaceChildren();
 document.body.classList.remove('event-sheet-open');
 if(restoreFocus){
  const target=sheetTrigger?.isConnected?sheetTrigger:map?.getCanvas();
  target?.focus({preventScroll:true});
 }
 sheetTrigger=null;
}
function presentSheet(title,content,trigger=null){
 const sheet=$('event-sheet'),heading=$('event-sheet-title');
 expandSheet(false);sheetTrigger=trigger;
 heading.textContent=title;
 $('event-sheet-content').replaceChildren(content);
 sheet.hidden=false;sheet.scrollTop=0;
 document.body.classList.add('event-sheet-open');
 heading.focus({preventScroll:true});
}
function presentEvents(list,trigger,zoomIn){
 const content=document.createElement('div');
 drawIntensity(list.length===1?list[0]:null);
 if(list.length===1)content.appendChild(eventSummary(list[0]));
 else content.append(eventList(list),button('Ampliar no mapa',()=>{closeSheet();zoomIn();}));
 presentSheet(list.length>1?list.length+' eventos neste grupo':'Detalhes do evento',content,trigger);
 trigger.classList.remove('epicenter-pulse');
 requestAnimationFrame(()=>{if(sheetTrigger===trigger)trigger.classList.add('epicenter-pulse');});
}
function setupSheets(){
 const expand=$('event-sheet-expand');
 expand.addEventListener('click',()=>expandSheet(expand.getAttribute('aria-expanded')!=='true'));
 $('event-sheet-close').addEventListener('click',()=>closeSheet(true));
 $('event-sheet').addEventListener('keydown',event=>{if(event.key==='Escape'){event.stopPropagation();closeSheet(true);}});
 const mapOnly=$('seismic-map-only');
 mapOnly.addEventListener('click',()=>{
  const on=document.body.classList.toggle('seismic-map-only');
  mapOnly.setAttribute('aria-pressed',String(on));
  mapOnly.textContent=on?'Mostrar controles':'Só mapa';
  if(on){closeSheet();for(const control of document.querySelectorAll('details[open]'))control.open=false;}
 });
 if(typeof ResizeObserver==='function'){
  new ResizeObserver(()=>{document.body.style.setProperty('--event-sheet-height',$('event-sheet').offsetHeight+'px');}).observe($('event-sheet'));
 }
}
function filtered(){
 const now=Date.now();
 return events.filter(e=>{
  if(!onAlertMap(e))return false;
  if(filter.region==='brasil'&&e.countryCode!=='BR')return false;
  // Piso 0 só no Brasil; fora dele o mapa segue o critério mundial M5+.
  if(e.kind==='earthquake'&&e.countryCode!=='BR'&&Number.isFinite(e.magnitude)&&e.magnitude<5)return false;
  if(filter.hours>0&&(!Number.isFinite(e.eventTime)||e.eventTime<now-filter.hours*3600000||e.eventTime>now+3600000))return false;
  if(filter.minMagnitude>0&&(!Number.isFinite(e.magnitude)||e.magnitude<filter.minMagnitude))return false;
  return true;
 });
}
function countMessage(list){
 reference.textContent=list.length+' eventos exibidos · Brasil: todos (USP/RSBR, 72 h) · Mundo: M5+ (USGS, 7 dias)';
 empty.textContent=events.length&&events.every(e=>e.kind==='tsunami')?'Nenhum aviso ativo de tsunami nesta consulta. Boletins informativos e encerrados permanecem no histórico.':'Sem eventos para os filtros escolhidos nesta consulta. Isso não significa ausência de eventos.';
}
function showEvents(){
 if(!loaded||!active||!map)return;
 const list=filtered();countMessage(list);
 empty.hidden=list.length>0||!notice.hidden;
 if(!fitted&&list.length&&!focus){
  fitted=true;
  if(list.length===1)map.jumpTo({center:[list[0].longitude,list[0].latitude],zoom:5});
  else if(filter.region==='brasil')map.jumpTo({center:[-53,-14],zoom:3.1});
  else map.jumpTo({center:[-20,18],zoom:1.15});
 }
 const nextMarkers=new Map();
 // Cluster in projected screen space, without a glyph server or per-frame workload.
 const cells=new Map(),zoom=map.getZoom(),center=map.getCenter().lng;
 for(const event of list){
  const longitude=nearestLongitude(event.longitude,center);
  const pt=map.project([longitude,event.latitude]),key=event.kind==='tsunami'?'tsunami:'+event.id:zoom<9?Math.floor(pt.x/51)+':'+Math.floor(pt.y/51):longitude+':'+event.latitude;
  if(!cells.has(key))cells.set(key,[]);
  cells.get(key).push({event,longitude});
 }
 for(const group of cells.values()){
  const {event:item,longitude:anchor}=group[0],many=group.length>1;
  const lon=group.reduce((sum,{longitude})=>sum+nearestLongitude(longitude,anchor),0)/group.length;
  const lat=group.reduce((sum,{event})=>sum+event.latitude,0)/group.length;
  const key=JSON.stringify(group.map(({event})=>event.id).sort());
  let entry=markers.get(key);
  if(entry&&Math.abs(lon-entry.longitude)>180){entry.marker.remove();entry=null;}
  if(!entry){
   const el=document.createElement('button');el.type='button';
   entry={el,marker:new maplibregl.Marker({element:el,anchor:'center'}),items:[],zoomIn:null};
   el.addEventListener('click',()=>presentEvents(entry.items,el,entry.zoomIn));
   entry.marker.setLngLat([lon,lat]).addTo(map);
  }else entry.marker.setLngLat([lon,lat]);
  entry.longitude=lon;
  const {el}=entry;
  const items=group.map(({event})=>event).sort((a,b)=>(b.magnitude||-99)-(a.magnitude||-99));
  const top=items[0];
  el.className='marker'+(many?' cluster':item.kind==='tsunami'?' tsunami':'');
  el.dataset.tsunamiState=!many&&item.kind==='tsunami'?item.state||'':'';
  el.dataset.level=Number.isFinite(top.magnitude)?top.magnitude>=6?'high':top.magnitude>=5?'medium':'low':'';
  el.dataset.size=magSize(top.magnitude);
  el.dataset.age=ageBand(Math.max(...items.map(e=>e.eventTime||0)));
  el.dataset.depth=many?'':depthBand(item.depth);
  const topLabel=Number.isFinite(top.magnitude)?'M'+top.magnitude.toLocaleString('pt-BR',{minimumFractionDigits:1,maximumFractionDigits:1}):'';
  const label=many?group.length+' eventos agrupados · maior '+topLabel+' · ver registros':item.title||'Evento monitorado';
  if(el.getAttribute('aria-label')!==label)el.setAttribute('aria-label',label);
  const caption=many?String(group.length):(Number.isFinite(top.magnitude)&&top.magnitude>=6?topLabel:'');
  if(el.textContent!==caption)el.textContent=caption;
  entry.items=items;
  entry.zoomIn=many?()=>map.easeTo({center:[lon,lat],zoom:Math.min(MAX_ZOOM,map.getZoom()+2.2),duration:250}):null;
  nextMarkers.set(key,entry);
 }
 for(const [key,{marker}] of markers)if(!nextMarkers.has(key))marker.remove();
 markers=nextMarkers;
}
function showFocus(){
 if(!active||!focus||!map)return;
 if(!valid(focus)){focus=null;info('Evento fora da área desta projeção; consulte os detalhes.',false);return;}
 if(!loaded)return;closeSheet();const target=focus;focus=null;fitted=true;
 if(tileErrors===0&&!needsReload){notice.hidden=true;retry.hidden=true;}
 filter={region:'world',hours:0,minMagnitude:0};
 updateControls();map.jumpTo({center:[target.longitude,target.latitude],zoom:7});showEvents();
}
function nearby({lng,lat,element}){
 const near=filtered().map(event=>({event,d:haversine(lat,lng,event.latitude,event.longitude)}))
  .filter(({d})=>d<=100).sort((a,b)=>a.d-b.d);
 if(!near.length)return 'Nenhum evento localizado em até 100 km nesta consulta.';
 const summary=document.createElement('small');
 summary.textContent=near.length+' evento(s) a até 100 km · mais próximo a '+Math.round(near[0].d)+' km.';
 element.append(summary,eventList(near.map(({event})=>event)));
}
function frameEvents(list){
 if(list.length===1){
  map.easeTo({center:[list[0].longitude,list[0].latitude],zoom:5});
  return;
 }
 // Start after the largest gap, so a catalog straddling the date line uses the short arc.
 const sorted=[...list].sort((a,b)=>a.longitude-b.longitude);
 let west=sorted[0].longitude,maxGap=west+360-sorted[sorted.length-1].longitude;
 for(let i=1;i<sorted.length;i++){
  const gap=sorted[i].longitude-sorted[i-1].longitude;
  if(gap>maxGap){west=sorted[i].longitude;maxGap=gap;}
 }
 const bounds=new maplibregl.LngLatBounds();
 for(const event of sorted){
  bounds.extend([event.longitude<west?event.longitude+360:event.longitude,event.latitude]);
 }
 map.fitBounds(bounds,{padding:42,maxZoom:5,duration:250});
}
function createFilters(){
 const host=document.createElement('details');host.id='argos-map-filters';host.className='argos-map-filters';
 const summary=document.createElement('summary');summary.textContent='Filtros · eventos';host.appendChild(summary);
 const region=document.createElement('select');region.setAttribute('aria-label','Filtrar região');
 for(const [id,title] of [['world','Mundo'],['brasil','Brasil e águas próximas']])region.appendChild(new Option(title,id));
 const hours=document.createElement('select');hours.setAttribute('aria-label','Período disponível na fonte');
 for(const [id,title] of [[0,'Todo o catálogo recebido'],[1,'Última 1 hora'],[24,'Últimas 24 horas'],[168,'Últimos 7 dias*']])hours.appendChild(new Option(title,String(id)));
 const label=document.createElement('label');label.textContent='Magnitude mínima';
 const mag=document.createElement('input');mag.type='range';mag.min='0';mag.max='9';mag.step='0.5';mag.value='0';mag.id='map-mag';
 const value=document.createElement('output');value.htmlFor='map-mag';value.textContent='Todas';
 const row=document.createElement('div');row.className='filter-mag';row.append(label,value);host.append(region,hours,row,mag);
 const caveat=document.createElement('small');caveat.textContent='* Até 7 dias, se houver registros no catálogo recebido. Não é cobertura garantida.';host.appendChild(caveat);
 const platesLabel=document.createElement('label');platesLabel.className='plates-toggle';
 const platesBox=document.createElement('input');platesBox.type='checkbox';platesBox.checked=platesOn;platesBox.id='map-plates';
 platesLabel.append(platesBox,document.createTextNode('Placas tectônicas (PB2002)'));host.appendChild(platesLabel);
 platesBox.addEventListener('change',()=>{platesOn=platesBox.checked;if(platesOn)loadPlates();setPlatesVisible();});
 host.appendChild(button('Enquadrar eventos',()=>{
  const list=filtered();if(!list.length||!map)return;
  closeSheet();fitted=true;frameEvents(list);host.open=false;
 }));
 host.appendChild(button('Visão mundial',()=>{
  if(!map)return;
  closeSheet();fitted=true;
  map.fitBounds([[-180,-82],[180,82]],{padding:20,duration:250});
  host.open=false;
 }));
 region.addEventListener('change',()=>{closeSheet();filter.region=region.value;fitted=true;if(map){if(filter.region==='brasil')map.easeTo({center:[-53,-14],zoom:3.1,duration:250});else map.fitBounds([[-180,-82],[180,82]],{padding:20,duration:250});}showEvents();});
 hours.addEventListener('change',()=>{closeSheet();filter.hours=Number(hours.value);fitted=true;showEvents();});
 mag.addEventListener('input',()=>{closeSheet();filter.minMagnitude=Number(mag.value);value.textContent=filter.minMagnitude?'M'+filter.minMagnitude.toFixed(1)+'+':'Todas';fitted=true;showEvents();});
 host.addEventListener('pointerdown',e=>e.stopPropagation());document.body.appendChild(host);
 return {host,region,hours,mag,value};
}
let controls=null;
function updateControls(){
 if(!controls)return;
 controls.region.value=filter.region;controls.hours.value=String(filter.hours);
 controls.mag.value=String(filter.minMagnitude);controls.value.textContent=filter.minMagnitude?'M'+filter.minMagnitude.toFixed(1)+'+':'Todas';
}
function setOpacity(value){
 opacity=Math.max(25,Math.min(100,Number(value)||70));
 if(map?.getLayer('br-satellite-layer'))try{map.setPaintProperty('br-satellite-layer','raster-opacity',opacity/100);}catch{}
}
function createOpacity(){
 const panel=document.createElement('label');panel.className='argos-map-opacity';
 panel.textContent='Transparência do satélite · ';
 const number=document.createElement('output');number.textContent=opacity+'%';panel.appendChild(number);
 const slider=document.createElement('input');slider.id='layer-opacity';slider.type='range';slider.min='25';slider.max='100';slider.step='5';slider.value=String(opacity);
 slider.setAttribute('aria-label','Opacidade da imagem do satélite');
 slider.addEventListener('input',()=>{number.textContent=slider.value+'%';setOpacity(slider.value);});
 panel.appendChild(slider);$('map-legend').appendChild(panel);
}
function setPlatesVisible(){
 if(!map)return;
 for(const id of ['tectonic-plates-glow','tectonic-plates'])
  if(map.getLayer(id))map.setLayoutProperty(id,'visibility',platesOn?'visible':'none');
}
let platesData=null;
function loadPlates(){
 if(!map)return;
 const draw=data=>{
  if(!map||map.getSource('tectonic-plates'))return;
  map.addSource('tectonic-plates',{type:'geojson',data});
  map.addLayer({id:'tectonic-plates-glow',type:'line',source:'tectonic-plates',paint:{'line-color':'#dc2626','line-width':2,'line-blur':2,'line-opacity':.12}});
  map.addLayer({id:'tectonic-plates',type:'line',source:'tectonic-plates',paint:{'line-color':'#f87171','line-width':1,'line-opacity':.45}});
  setPlatesVisible();
 };
 if(platesData){draw(platesData);return;}
 fetch('https://raw.githubusercontent.com/fraxen/tectonicplates/master/GeoJSON/PB2002_boundaries.json')
  .then(r=>{if(!r.ok)throw Error('placas');return r.json();})
  .then(d=>{platesData=d;draw(d);})
  .catch(()=>{/* sem placas o mapa continua; a legenda credita o modelo */});
}
function initialize(){
 if(typeof document.createElement==='function')closeSheet();
 satellite?.destroy();satellite=null;boundaries?.destroy();boundaries=null;
 removeMarkers();if(map){map.remove();map=null;}loaded=false;tileErrors=0;fitted=false;info('Carregando mapa…',false);
 try{
  if(!window.maplibregl||typeof maplibregl.Map!=='function'){info('Não foi possível carregar os recursos do mapa. Toque para tentar novamente.',true);return;}
  map=new maplibregl.Map({container:'map',center:[-53,-14],zoom:3.1,minZoom:MIN_ZOOM,maxZoom:MAX_ZOOM,renderWorldCopies:true,transformConstrain:constrainCamera,pixelRatio:Math.min(window.devicePixelRatio||1,1.25),maxTileCacheSize:96,fadeDuration:0,attributionControl:false,style:{version:8,sources:{imagery:{type:'raster',tiles:['https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}'],tileSize:256,maxzoom:19,attribution:'Imagens © Esri, Maxar, Earthstar Geographics e GIS User Community'}},layers:[{id:'imagery',type:'raster',source:'imagery',paint:{'raster-fade-duration':0,'raster-brightness-max':.86,'raster-saturation':-.17}}]}});
  map.addControl(new maplibregl.NavigationControl({showCompass:false}),'top-right');
  map.addControl(new maplibregl.AttributionControl({compact:true}),'bottom-right');
  map.on('load',()=>{
   loaded=true;if(tileErrors===0){notice.hidden=true;retry.hidden=true;}
   try{
    if(!window.BrazilSatellite||typeof window.BrazilSatellite.create!=='function')throw Error('Satélite indisponível');
    satellite=window.BrazilSatellite.create({map,host:document.body,enabled:false});satellite.setActive(active);needsReload=false;
   }catch{needsReload=true;info('Não foi possível iniciar o satélite. Toque em Recarregar mapa.',true);}
   try{
    boundaries=window.ArgosBoundaries.create({map,host:document.body,onPlace:nearby,presentPlace:content=>presentSheet('Localidade e sismos próximos',content),
     shouldOpen:(_point,event)=>!event?.target?.closest?.('.marker')});
    boundaries?.setActive(active);
   }
   catch{info('Limites administrativos indisponíveis; eventos e imagens permanecem acessíveis.',false);}
   showEvents();showFocus();if(!active)map.stop();
  });
  map.on('moveend',()=>{if(active)showEvents();});
  map.on('click',()=>{if(controls?.host?.open)controls.host.open=false;const panel=document.querySelector('.admin-boundary-controls');if(panel?.open)panel.open=false;});
  map.on('error',event=>{
   if(event.sourceId==='br-satellite-source'||event.sourceId==='argos-uf'||event.sourceId==='argos-mun')return;
   if(event.sourceId==='imagery'){tileErrors++;info('Mapa-base sem conexão. Os eventos continuam disponíveis na lista.',true);}
  });
  map.on('webglcontextlost',()=>{loaded=false;info('O mapa foi pausado pelo aparelho. Toque para recarregar.',true);});
 }catch{info('Não foi possível abrir o mapa. Os eventos continuam acessíveis na lista.',true);}
}
if(typeof document.createElement==='function'){controls=createFilters();setupSheets();}
window.MonitorMap={
 setEvents(value){
  events=Array.isArray(value)?value.slice(0,600).filter(e=>valid(e)&&typeof e.id==='string'&&typeof e.title==='string'):[];
  showEvents();
 },
 focus(value){focus=valid(value)?value:null;showFocus();},
 pause(){active=false;satellite?.setActive(false);boundaries?.setActive(false);map?.stop();},
 resume(){active=true;satellite?.setActive(true);boundaries?.setActive(true);map?.resize();showEvents();},
 showSatellite(){if(!satellite&&map)return;setOpacity(opacity);},
 close(){active=false;satellite?.destroy();satellite=null;boundaries?.destroy();boundaries=null;removeMarkers();map?.remove();map=null;loaded=false;events=[];focus=null;}
};
retry.addEventListener('click',()=>{if(needsReload)window.location.reload();else initialize();});
window.addEventListener('pagehide',()=>window.MonitorMap.close());
initialize();
})();
