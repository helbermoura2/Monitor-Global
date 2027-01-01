/* Argos Orbis mobile map: native MapLibre event layers (fixed to the
 * epicenter by construction), verified administrative contours and a
 * transparent distinction between observed imagery and forecast metadata.
 * DOM markers are deliberately not used for events: in the Android WebView
 * they visibly drifted against the geography during pan/zoom. */
(function(){'use strict';
const $=id=>document.getElementById(id);
const notice=$('notice'),retry=$('retry'),empty=$('empty'),reference=$('reference');
let map=null,satellite=null,boundaries=null,loaded=false,active=true,events=[],focus=null,eventGroups=new Map(),fitted=false,tileErrors=0,needsReload=false;
const EVENT_SOURCE='argos-events',EVENT_CIRCLE='argos-events-circle',EVENT_LABEL='argos-events-label';
let filter={region:'world',hours:0,minMagnitude:0},opacity=70;
const ACTIVE_TSUNAMI_STATES=new Set(['warning','watch','advisory']);
const MIN_ZOOM=-1,MAX_ZOOM=14,MAX_LATITUDE=85.05112878;
// Preserve quiet/ended bulletins in the native history, but do not pin them as an active threat.
const onAlertMap=e=>e.kind!=='tsunami'||ACTIVE_TSUNAMI_STATES.has(String(e.state||''));
const valid=e=>e&&Number.isFinite(e.longitude)&&Number.isFinite(e.latitude)&&Math.abs(e.longitude)<=180&&Math.abs(e.latitude)<=MAX_LATITUDE;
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
const formatMagnitude=m=>'M'+m.toLocaleString('pt-BR',{minimumFractionDigits:1,maximumFractionDigits:1});
// Contained radius scale: readable steps without turning M5+ into a blob.
const magRadius=m=>!Number.isFinite(m)?5:Math.max(4,Math.min(12,3.2+m*1.05));
const ageOpacity=t=>{const h=(Date.now()-t)/3600000;return h<24?1:h<72?.78:.55;};
const labelImages=new Set();
function ensureLabelImage(label,level,kind){
 const name='argos-label-'+kind+'-'+level+'-'+label;
 if(!map||labelImages.has(name)||map.hasImage(name)){labelImages.add(name);return name;}
 const scale=2,padX=5,height=17;
 const canvas=document.createElement('canvas'),ctx=canvas.getContext('2d');
 ctx.font='800 11px Rajdhani, Arial, sans-serif';
 const width=Math.ceil(ctx.measureText(label).width)+padX*2;
 canvas.width=width*scale;canvas.height=height*scale;
 ctx.scale(scale,scale);
 ctx.font='800 11px Rajdhani, Arial, sans-serif';ctx.textAlign='center';ctx.textBaseline='middle';
 const radius=height/2;
 ctx.beginPath();
 if(typeof ctx.roundRect==='function')ctx.roundRect(.75,.75,width-1.5,height-1.5,radius);
 else ctx.rect(.75,.75,width-1.5,height-1.5);
 ctx.fillStyle=level==='high'?'rgba(66,24,37,.94)':'rgba(6,35,49,.92)';ctx.fill();
 ctx.strokeStyle=kind==='tsunami'?'#69daf7':level==='high'?'#fa786d':level==='medium'?'#ffd68b':'#ffcb70';
 ctx.lineWidth=1;ctx.stroke();
 ctx.fillStyle=level==='high'?'#ffb4a4':'#fff5d3';ctx.fillText(label,width/2,height/2+.5);
 map.addImage(name,{width:canvas.width,height:canvas.height,data:ctx.getImageData(0,0,canvas.width,canvas.height).data},{pixelRatio:scale});
 labelImages.add(name);
 return name;
}
function raiseEventLayers(){
 if(!map||!map.getLayer(EVENT_CIRCLE))return;
 const order=map.getStyle().layers.map(layer=>layer.id);
 if(order[order.length-2]===EVENT_CIRCLE&&order[order.length-1]===EVENT_LABEL)return;
 map.moveLayer(EVENT_CIRCLE);map.moveLayer(EVENT_LABEL);
}
function ensureEventLayers(){
 if(!map||!loaded||map.getSource(EVENT_SOURCE))return;
 map.addSource(EVENT_SOURCE,{type:'geojson',data:{type:'FeatureCollection',features:[]}});
 map.addLayer({id:EVENT_CIRCLE,type:'circle',source:EVENT_SOURCE,paint:{
  'circle-radius':['get','radius'],
  'circle-color':['get','color'],
  'circle-opacity':['get','opacity'],
  'circle-stroke-color':['get','strokeColor'],
  'circle-stroke-width':['get','strokeWidth'],
  'circle-stroke-opacity':['get','opacity']
 }});
 // Magnitude for every quake, drawn by the map itself. Collision handling
 // hides lower magnitudes first when zoomed out (sort key = -magnitude);
 // zooming in reveals every label. No DOM pill can drift off the epicenter.
 map.addLayer({id:EVENT_LABEL,type:'symbol',source:EVENT_SOURCE,layout:{
  'icon-image':['get','icon'],
  'icon-size':1,
  'icon-anchor':'top',
  'icon-offset':[0,9],
  'icon-padding':2,
  'icon-allow-overlap':false,
  'icon-ignore-placement':false,
  'symbol-sort-key':['get','sortKey']
 },paint:{'icon-opacity':['get','opacity']}});
}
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
  const before=map.getLayer(EVENT_CIRCLE)?EVENT_CIRCLE:undefined;
  map.addLayer({id:'argos-intensity-fill',type:'fill',source:'argos-intensity',paint:{'fill-color':['get','color'],'fill-opacity':.14}},before);
  map.addLayer({id:'argos-intensity-line',type:'line',source:'argos-intensity',paint:{'line-color':['get','color'],'line-width':1.6,'line-opacity':.85,'line-dasharray':[3,2]}},before);
 }
}
function info(message,canRetry){empty.hidden=true;notice.textContent=message;notice.hidden=false;retry.hidden=!canRetry;}
function clearEventLayer(){
 eventGroups.clear();
 const source=map?.getSource?.(EVENT_SOURCE);
 if(source)source.setData({type:'FeatureCollection',features:[]});
}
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
 ensureEventLayers();
 // Group only events at (nearly) the same coordinates, anchored on the
 // strongest event's epicenter. The feature geometry is that epicenter;
 // MapLibre draws circle + magnitude label from it, so pan/zoom cannot
 // make them drift against the geography (renderWorldCopies included).
 const cells=new Map();
 for(const event of list){
  const key=event.kind==='tsunami'?'tsunami:'+event.id:Math.round(event.longitude*20)+':'+Math.round(event.latitude*20);
  if(!cells.has(key))cells.set(key,[]);
  cells.get(key).push(event);
 }
 const features=[],nextGroups=new Map();
 for(const group of cells.values()){
  const items=[...group].sort((a,b)=>(b.magnitude||-99)-(a.magnitude||-99));
  const item=items[0],many=group.length>1;
  const lon=item.longitude,lat=item.latitude;
  const key=JSON.stringify(items.map(e=>e.id).sort());
  const level=Number.isFinite(item.magnitude)?item.magnitude>=6?'high':item.magnitude>=5?'medium':'low':'low';
  const topLabel=Number.isFinite(item.magnitude)?formatMagnitude(item.magnitude):'';
  const label=many?group.length+' · '+topLabel:topLabel||(item.kind==='tsunami'?'Tsunami':'Sismo');
  const opacity=ageOpacity(Math.max(...items.map(e=>e.eventTime||0)));
  const depth=Number.isFinite(item.depth)?item.depth:null;
  nextGroups.set(key,{items,longitude:lon,latitude:lat,
   zoomIn:many?()=>map.easeTo({center:[lon,lat],zoom:Math.min(MAX_ZOOM,map.getZoom()+2.2),duration:250}):null});
  features.push({type:'Feature',
   geometry:{type:'Point',coordinates:[lon,lat]},
   properties:{
    key,label,count:group.length,kind:item.kind||'earthquake',
    magnitude:Number.isFinite(item.magnitude)?item.magnitude:0,
    sortKey:-(Number.isFinite(item.magnitude)?item.magnitude:0),
    radius:item.kind==='tsunami'?7:magRadius(item.magnitude)+(many?1.5:0),
    color:item.kind==='tsunami'?'#38bdf8':level==='high'?'#e5484d':'#f5b942',
    opacity,
    strokeColor:many?'#61d0e4':'#ffffff',
    strokeWidth:many?2:depth!==null&&depth>=300?2.4:1.4,
    icon:ensureLabelImage(label,level,item.kind||'earthquake')
   }});
 }
 eventGroups=nextGroups;
 map.getSource(EVENT_SOURCE).setData({type:'FeatureCollection',features});raiseEventLayers();
}
// map.project() does not pick the world copy nearest the camera: across
// the date line it projects an epicenter a whole world away from where
// the native layers actually draw it. Shift the longitude by whole turns
// toward the center first, so the projected point is the drawn copy.
function projectNearest(longitude,latitude){
 const center=map.getCenter().lng;
 return map.project([longitude+360*Math.round((center-longitude)/360),latitude]);
}
function eventGroupAt(point){
 if(!map||!loaded||!map.getLayer(EVENT_CIRCLE))return null;
 const box=[[point.x-16,point.y-16],[point.x+16,point.y+28]];
 const found=map.queryRenderedFeatures(box,{layers:[EVENT_LABEL,EVENT_CIRCLE]});
 let best=null;
 for(const feature of found){
  const group=eventGroups.get(feature.properties?.key);
  if(!group)continue;
  const projected=projectNearest(group.longitude,group.latitude);
  const distance=Math.hypot(projected.x-point.x,projected.y-point.y);
  if(!best||distance<best.distance)best={group,distance};
 }
 return best?.group||null;
}
function handleEventClick(event){
 if(!active)return;
 const group=eventGroupAt(event.point);
 if(group)presentEvents(group.items,map.getCanvas(),group.zoomIn);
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
  map.addLayer({id:'tectonic-plates-glow',type:'line',source:'tectonic-plates',paint:{'line-color':'#dc2626','line-width':2,'line-blur':2,'line-opacity':.12}},map.getLayer(EVENT_CIRCLE)?EVENT_CIRCLE:undefined);
  map.addLayer({id:'tectonic-plates',type:'line',source:'tectonic-plates',paint:{'line-color':'#f87171','line-width':1,'line-opacity':.45}},map.getLayer(EVENT_CIRCLE)?EVENT_CIRCLE:undefined);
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
 clearEventLayer();labelImages.clear();if(map){map.remove();map=null;}loaded=false;tileErrors=0;fitted=false;info('Carregando mapa…',false);
 try{
  if(!window.maplibregl||typeof maplibregl.Map!=='function'){info('Não foi possível carregar os recursos do mapa. Toque para tentar novamente.',true);return;}
  map=new maplibregl.Map({container:'map',center:[-53,-14],zoom:3.1,minZoom:MIN_ZOOM,maxZoom:MAX_ZOOM,renderWorldCopies:true,transformConstrain:constrainCamera,pixelRatio:Math.min(window.devicePixelRatio||1,1.25),maxTileCacheSize:96,fadeDuration:0,attributionControl:false,style:{version:8,sources:{imagery:{type:'raster',tiles:['https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}'],tileSize:256,maxzoom:19,attribution:'Imagens © Esri, Maxar, Earthstar Geographics e GIS User Community'},relief:{type:'raster',tiles:['https://server.arcgisonline.com/ArcGIS/rest/services/World_Shaded_Relief/MapServer/tile/{z}/{y}/{x}'],tileSize:256,maxzoom:13,attribution:'Relevo © Esri e colaboradores'},labels:{type:'raster',tiles:['https://server.arcgisonline.com/ArcGIS/rest/services/Reference/World_Boundaries_and_Places/MapServer/tile/{z}/{y}/{x}'],tileSize:256,maxzoom:19}},layers:[{id:'imagery',type:'raster',source:'imagery',paint:{'raster-fade-duration':0,'raster-saturation':.12}},{id:'relief',type:'raster',source:'relief',paint:{'raster-fade-duration':0,'raster-opacity':.32,'raster-saturation':.12}},{id:'labels',type:'raster',source:'labels',paint:{'raster-fade-duration':0,'raster-opacity':.9}}]}});
  map.addControl(new maplibregl.NavigationControl({showCompass:false}),'top-right');
  map.addControl(new maplibregl.AttributionControl({compact:true}),'bottom-right');
  map.on('load',()=>{
   loaded=true;ensureEventLayers();if(tileErrors===0){notice.hidden=true;retry.hidden=true;}
   try{
    if(!window.BrazilSatellite||typeof window.BrazilSatellite.create!=='function')throw Error('Satélite indisponível');
    satellite=window.BrazilSatellite.create({map,host:document.body,enabled:false});satellite.setActive(active);needsReload=false;
   }catch{needsReload=true;info('Não foi possível iniciar o satélite. Toque em Recarregar mapa.',true);}
   try{
    boundaries=window.ArgosBoundaries.create({map,host:document.body,onPlace:nearby,presentPlace:content=>presentSheet('Localidade e sismos próximos',content),
     shouldOpen:point=>!eventGroupAt(point)});
    boundaries?.setActive(active);
   }
   catch{info('Limites administrativos indisponíveis; eventos e imagens permanecem acessíveis.',false);}
   showEvents();showFocus();if(!active)map.stop();
  });
  map.on('click',handleEventClick);
  map.on('styledata',raiseEventLayers);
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
 // Diagnostics for the packaged-map check: rendered native features with
 // their geometry and projected screen point, so anchoring can be asserted
 // after pan/zoom instead of trusting DOM positions.
 inspect(){
  if(!map||!loaded||!map.getLayer(EVENT_CIRCLE))return null;
  const seen=new Set(),features=[];
  for(const feature of map.queryRenderedFeatures({layers:[EVENT_CIRCLE,EVENT_LABEL]})){
   const id=feature.layer.id+':'+feature.properties.key+':'+feature.geometry.coordinates.join(',');
   if(seen.has(id))continue;seen.add(id);
   const [longitude,latitude]=feature.geometry.coordinates,point=projectNearest(longitude,latitude);
   features.push({layer:feature.layer.id,key:feature.properties.key,label:feature.properties.label,
    count:feature.properties.count,magnitude:feature.properties.magnitude,
    longitude,latitude,x:point.x,y:point.y});
  }
  return {zoom:map.getZoom(),center:map.getCenter(),features};
 },
 close(){active=false;satellite?.destroy();satellite=null;boundaries?.destroy();boundaries=null;clearEventLayer();labelImages.clear();map?.remove();map=null;loaded=false;events=[];focus=null;}
};
retry.addEventListener('click',()=>{if(needsReload)window.location.reload();else initialize();});
window.addEventListener('pagehide',()=>window.MonitorMap.close());
initialize();
})();
