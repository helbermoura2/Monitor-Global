/* Radar AI: observed frames, RainViewer nowcast, plus Argos 2h extrapolation (own motion estimate). Provider paths are opaque identifiers, not timestamps. */
(function(root){'use strict';
const ORIGIN='https://tilecache.rainviewer.com',FRAME_MS=900,CACHE_MS=10*60000,RETRY_MS=30000;
function validFrame(f){return f&&Number.isSafeInteger(f.time)&&f.time>0&&typeof f.path==='string'&&/^\/v2\/radar\/[A-Za-z0-9_-]{1,64}$/.test(f.path);}
function parseMetadata(data,now=Date.now()){
 if(!data||data.host!==ORIGIN||!Array.isArray(data.radar?.past)||data.radar.past.length>40)return [];
 const past=new Map();for(const f of data.radar.past){if(validFrame(f)&&f.time*1000<=now+60000&&now-f.time*1000<3*3600000)past.set(f.time,{time:f.time,path:f.path,kind:'observed'});}
 const observed=[...past.values()].sort((a,b)=>a.time-b.time).slice(-6);
 if(!observed.length)return [];
 const future=new Map(),rawNowcast=Array.isArray(data.radar.nowcast)?data.radar.nowcast:[];
 if(rawNowcast.length<=10)for(const f of rawNowcast){if(validFrame(f)&&f.time*1000>now-60000&&f.time*1000<=now+90*60000&&!past.has(f.time))future.set(f.time,{time:f.time,path:f.path,kind:'nowcast'});}
 return observed.concat([...future.values()].sort((a,b)=>a.time-b.time).slice(0,4));
}

const CARDINALS=['norte','nordeste','leste','sudeste','sul','sudoeste','oeste','noroeste'];
function cardinalName(vx,vy){const deg=(Math.atan2(vx,vy)*180/Math.PI+360)%360;return CARDINALS[Math.round(deg/45)%8];}
/* Motion by grid cross-correlation between two echo masks (row-major, y down).
   Returns east/north velocity km/h plus overlap confidence, or null when unreliable. */
function estimateMotion(a,b,w,h,cellKm,dtMinutes){
 if(!a||!b||a.length!==w*h||b.length!==w*h||!(cellKm>0)||!(dtMinutes>=5))return null;
 let countA=0,countB=0;for(let i=0;i<a.length;i++){if(a[i])countA++;if(b[i])countB++;}
 if(countA<20||countB<20)return null;
 let best=null;
 for(let dy=-16;dy<=16;dy++)for(let dx=-16;dx<=16;dx++){
  let score=0;
  for(let y=0;y<h;y++){const y2=y+dy;if(y2<0||y2>=h)continue;const rowA=y*w,rowB=y2*w;
   for(let x=0;x<w;x++){if(!a[rowA+x])continue;const x2=x+dx;if(x2>=0&&x2<w&&b[rowB+x2])score++;}}
  if(!best||score>best.score)best={dx,dy,score};
 }
 const confidence=best.score/Math.min(countA,countB);
 const hours=dtMinutes/60,vx=best.dx*cellKm/hours,vy=-best.dy*cellKm/hours,speed=Math.hypot(vx,vy);
 if(confidence<0.35||speed<5||speed>120)return null;
 return {vx,vy,speed,confidence,dx:best.dx,dy:best.dy};
}
/* Arrival of the echo field at the grid centre, moving at vx/vy km/h (east/north). */
function arrivalEstimate(mask,w,h,cellKm,vx,vy){
 const speed=Math.hypot(vx,vy);let rainNow=false,bestHours=null,cx=0,cy=0,cn=0;
 for(let y=0;y<h;y++)for(let x=0;x<w;x++){
  if(!mask[y*w+x])continue;
  const px=(x-(w-1)/2)*cellKm,py=-((y-(h-1)/2)*cellKm),dist=Math.hypot(px,py);
  if(dist<=8)rainNow=true;
  if(dist<=120){cx+=px;cy+=py;cn++;}
  if(speed>=5){
   const t=-(px*vx+py*vy)/(speed*speed);
   if(t>0.03&&t<=2&&Math.hypot(px+vx*t,py+vy*t)<=12&&(bestHours===null||t<bestHours))bestHours=t;
  }
 }
 return {rainNow,etaHours:bestHours,centroid:cn?{x:cx/cn,y:cy/cn}:null,echoCells:cn};
}
function projectedFrameTimes(baseTimeSec,nowMs){
 const limit=Math.floor(nowMs/1000)+7200,times=[];
 for(let t=baseTimeSec+900;t<=limit&&times.length<8;t+=900)times.push(t);
 return times;
}
function offsetDegrees(vx,vy,dtHours,lat){
 return {dLon:vx*dtHours/(111.32*Math.max(0.2,Math.cos(lat*Math.PI/180))),dLat:vy*dtHours/110.57};
}
function tileUrl(frame){return ORIGIN+frame.path+'/256/{z}/{x}/{y}/2/1_1.png';}
function create(map,host,onChange=()=>{}){
 let enabled=false,closed=false,active=true,frames=[],index=0,projectionInfo=null,playTimer=0,lastSuccess=0,lastAttempt=0,nextAttempt=0,request=null,sourceTime=0,pendingTime=0,ticket=0,wanted=-1,waiting=false,messageText='';
 const source='br-historical-radar',layer='br-historical-radar-layer';
 const panel=document.createElement('section');panel.className='radar-control';panel.hidden=true;panel.setAttribute('aria-label','Radar meteorológico observado');
 const heading=document.createElement('strong');heading.textContent='RADAR AI · CHUVA';
 const actions=document.createElement('div');actions.className='radar-actions';
 const play=document.createElement('button');play.type='button';play.textContent='▶ Animar';play.disabled=true;play.dataset.radar='play';
 const latest=document.createElement('button');latest.type='button';latest.textContent='Atualizar radar';latest.dataset.radar='refresh';
 const slider=document.createElement('input');slider.type='range';slider.min='0';slider.max='0';slider.value='0';slider.disabled=true;slider.setAttribute('aria-label','Horário do radar');
 const status=document.createElement('small');status.setAttribute('role','status');status.dataset.radar='status';
 const trend=document.createElement('small');trend.dataset.radar='trend';trend.setAttribute('role','status');
 const projection=document.createElement('small');projection.dataset.radar='projection';projection.setAttribute('role','status');
 const credit=document.createElement('small'),link=document.createElement('a');link.href='https://www.rainviewer.com/';link.textContent='RainViewer';link.target='_blank';link.rel='noopener';
 credit.append('Observado + nowcast RainViewer + projeção Argos de até 2 h por extrapolação do movimento das células · ',link,' · estimativa, não é alerta oficial');
 const scale=document.createElement('div');scale.className='radar-scale';scale.setAttribute('aria-label','Escala aproximada de chuva no radar');
 for(const entry of root.PhoneStormSignals?.legend||[]){
  const stop=document.createElement('span'),swatch=document.createElement('i');swatch.style.backgroundColor=entry.hex;
  stop.append(swatch,entry.rate.toLocaleString('pt-BR',{maximumFractionDigits:1}));scale.append(stop);
 }
 const caption=document.createElement('small');caption.textContent='mm/h aproximados · conversão de refletividade (Z–R)';
 const caution=document.createElement('small');caution.textContent='Áreas sem ecos podem estar sem cobertura. Isso não confirma ausência de chuva.';
 const legend=host.ownerDocument?.getElementById('radar-key');
 if(legend){
  const title=document.createElement('strong');title.textContent='Intensidade da chuva no radar';
  legend.append(title,scale,caption);
  host.ownerDocument.getElementById('radar-mini-key')?.append(scale.cloneNode(true));
 }
 const notes=document.createElement('details'),notesTitle=document.createElement('summary');
 notesTitle.textContent='Fonte e cobertura do radar';notes.append(notesTitle,credit,caution);
 actions.append(play,latest);panel.append(heading,actions,slider,status,trend,projection);
 if(!legend)panel.append(scale,caption);
 panel.append(notes);host.appendChild(panel);
 function latestObserved(){return frames.filter(f=>f.kind!=='nowcast').at(-1)||null;}
 function nowIndex(){const at=frames.findIndex(f=>f.kind==='nowcast');return at>0?at-1:Math.max(0,frames.length-1);}
 function notify(){onChange({enabled,sourceTime,loading:!!request,frames:frames.length,message:messageText,latest:latestObserved()});}
 function message(text){messageText=text;status.textContent=text;notify();}
 function stop(){clearTimeout(playTimer);playTimer=0;play.textContent='▶ Animar';}
 function clear(){if(map.getLayer(layer))map.removeLayer(layer);if(map.getSource(source))map.removeSource(source);try{if(map.getLayer(projLayer))map.removeLayer(projLayer);if(map.getSource(projSource))map.removeSource(projSource);}catch(e){}clearTrajectory();sourceTime=0;pendingTime=0;}
 function fresh(){const last=latestObserved();return !!last&&Date.now()-last.time*1000<3*3600000;}
 function show(n,manual=true){
  if(manual)stop();if(!enabled||!active||closed||!frames[n])return;
  wanted=n;if(!map.isStyleLoaded()&&!map.getSource(source)){waiting=true;return;}
  waiting=false;index=n;slider.value=String(n);const frame=frames[n];
  if(frame.kind==='projected'&&showProjected(frame)){pendingTime=0;sourceTime=frame.time*1000;const delta=Math.round((sourceTime-Date.now())/60000);message('Projeção Argos · '+clock(sourceTime)+' · em ~'+Math.max(0,delta)+' min · estimativa por extrapolação (até 2 h)');return;}
  hideProjected();try{if(map.getLayer(layer))map.setLayoutProperty(layer,'visibility','visible');}catch(e){}
  const tiles=[tileUrl(frame)],current=map.getSource(source);
  if(current&&typeof current.setTiles==='function')current.setTiles(tiles);
  else {clear();map.addSource(source,{type:'raster',tiles,tileSize:256,minzoom:0,maxzoom:7,attribution:'Radar: RainViewer'});map.addLayer({id:layer,type:'raster',source,paint:{'raster-opacity':0.75,'raster-fade-duration':window.matchMedia?.('(prefers-reduced-motion: reduce)').matches?0:150}});}
  pendingTime=frame.time*1000;sourceTime=0;
  message('Carregando '+(frame.kind==='nowcast'?'previsão':frame.kind==='projected'?'projeção':'quadro observado')+' · '+clock(pendingTime)+'…');
 }
 function clock(time){return new Date(time).toLocaleString('pt-BR',{timeZone:'America/Sao_Paulo',day:'2-digit',month:'2-digit',hour:'2-digit',minute:'2-digit'})+' BRT';}
 function styleReady(){
  if(waiting&&enabled&&active&&!closed&&map.isStyleLoaded()){show(wanted,false);return;}
  if(!pendingTime||!enabled||!active||closed||map.isSourceLoaded?.(source)===false)return;
  sourceTime=pendingTime;pendingTime=0;
  const frame=frames[index],delta=Math.round((sourceTime-Date.now())/60000);
  if(frame?.kind==='projected')message('Projeção Argos · '+clock(sourceTime)+' · estimativa por extrapolação (até 2 h)');
  else if(frame?.kind==='nowcast')message('Previsão de curto prazo · '+clock(sourceTime)+' · em ~'+Math.max(0,delta)+' min · estimativa');
  else{const age=Math.max(0,-delta);message('Quadro observado · '+clock(sourceTime)+' · há '+age+' min'+(age>30?' · imagem defasada':''));}
 }
 function tileError(event){if(enabled&&active&&event.sourceId===source){stop();clear();message('Não foi possível carregar a imagem do radar. Toque em Atualizar radar para tentar novamente.');}}
 map.on('idle',styleReady);map.on('error',tileError);

 const projSource='br-radar-projected',projLayer='br-radar-projected-layer',trajSource='br-radar-trajectory';
 function hideProjected(){try{if(map.getLayer(projLayer))map.setLayoutProperty(projLayer,'visibility','none');}catch(e){}}
 function clearTrajectory(){try{if(map.getLayer(trajSource+'-line'))map.removeLayer(trajSource+'-line');if(map.getLayer(trajSource+'-points'))map.removeLayer(trajSource+'-points');if(map.getSource(trajSource))map.removeSource(trajSource);}catch(e){}}
 function tileXY(lat,lon,z){const n=2**z;return {x:Math.floor((lon+180)/360*n),y:Math.floor((1-Math.asinh(Math.tan(lat*Math.PI/180))/Math.PI)/2*n)};}
 function tileBounds(x,y,z){const n=2**z,lon=x/n*360-180,lat=Math.atan(Math.sinh(Math.PI*(1-2*y/n)))*180/Math.PI;return {lon,lat};}
 function loadTile(url){return new Promise((resolve,reject)=>{const img=new Image();img.crossOrigin='anonymous';img.onload=()=>resolve(img);img.onerror=reject;img.src=url;});}
 async function mosaic(frame,center){
  const z=7,c=tileXY(center.lat,center.lng,z),canvas=document.createElement('canvas');
  if(!canvas.getContext)return null;canvas.width=768;canvas.height=768;const ctx=canvas.getContext('2d');if(!ctx)return null;
  const jobs=[];
  for(let dy=-1;dy<=1;dy++)for(let dx=-1;dx<=1;dx++){
   const url=ORIGIN+frame.path+'/256/'+z+'/'+(c.x+dx)+'/'+(c.y+dy)+'/2/1_1.png';
   jobs.push(loadTile(url).then(img=>ctx.drawImage(img,(dx+1)*256,(dy+1)*256)).catch(()=>{}));
  }
  await Promise.all(jobs);
  const nw=tileBounds(c.x-1,c.y-1,z),se=tileBounds(c.x+2,c.y+2,z);
  return {canvas,bounds:{west:nw.lon,north:nw.lat,east:se.lon,south:se.lat}};
 }
 function echoGrid(canvas){
  const ctx=canvas.getContext('2d'),data=ctx.getImageData(0,0,768,768).data,grid=new Uint8Array(96*96);
  for(let gy=0;gy<96;gy++)for(let gx=0;gx<96;gx++){
   let hit=0;
   for(let y=0;y<8;y+=2)for(let x=0;x<8;x+=2){if(data[(((gy*8+y)*768)+(gx*8+x))*4+3]>40)hit++;}
   grid[gy*96+gx]=hit>=3?1:0;
  }
  return grid;
 }
 function drawTrajectory(info,center){
  clearTrajectory();
  if(!info?.arrival?.centroid||!map.isStyleLoaded?.())return;
  const {vx,vy}=info.motion,cent=info.arrival.centroid;
  const startOff=offsetDegrees(cent.x,cent.y,1,center.lat);
  const start=[center.lng+startOff.dLon,center.lat+startOff.dLat];
  const pts=[0,1,2].map(h=>{const o=offsetDegrees(vx,vy,h,center.lat);return [start[0]+o.dLon,start[1]+o.dLat];});
  try{
   map.addSource(trajSource,{type:'geojson',data:{type:'FeatureCollection',features:[
    {type:'Feature',geometry:{type:'LineString',coordinates:pts},properties:{}},
    ...pts.slice(1).map(c=>({type:'Feature',geometry:{type:'Point',coordinates:c},properties:{}}))]}});
   map.addLayer({id:trajSource+'-line',type:'line',source:trajSource,filter:['==',['geometry-type'],'LineString'],paint:{'line-color':'#ffb020','line-width':3,'line-dasharray':[2,1.5],'line-opacity':0.9}});
   map.addLayer({id:trajSource+'-points',type:'circle',source:trajSource,filter:['==',['geometry-type'],'Point'],paint:{'circle-radius':6,'circle-color':'#ffb020','circle-stroke-color':'#111','circle-stroke-width':2}});
  }catch(e){clearTrajectory();}
 }
 async function buildProjection(){
  projectionInfo=null;clearTrajectory();
  const center=map.getCenter?.(),observed=frames.filter(f=>f.kind==='observed');
  if(!center||typeof Image==='undefined'||observed.length<2){projection.textContent='Projeção de 2 h indisponível nesta consulta.';return;}
  const latest=observed.at(-1);
  const older=[...observed].reverse().find(f=>latest.time-f.time>=1200)||observed[0];
  if(latest.time-older.time<600){projection.textContent='Projeção de 2 h indisponível: quadros observados insuficientes.';return;}
  try{
   const mine=frames,[mOld,mNew]=await Promise.all([mosaic(older,center),mosaic(latest,center)]);
   if(!mOld||!mNew||closed||!enabled||frames!==mine)return;
   const cellKm=(3*40075*Math.cos(center.lat*Math.PI/180)/128)/96;
   const gridNew=echoGrid(mNew.canvas);
   const motion=estimateMotion(echoGrid(mOld.canvas),gridNew,96,96,cellKm,(latest.time-older.time)/60);
   if(!motion){projection.textContent='Projeção de 2 h indisponível: movimento das células não confiável nesta consulta (pouca chuva ou deslocamento irregular).';return;}
   const arrival=arrivalEstimate(gridNew,96,96,cellKm,motion.vx,motion.vy);
   const base=frames.at(-1);
   projectionInfo={motion,arrival,center:{lat:center.lat,lng:center.lng},mosaic:mNew,baseTime:base.time};
   const times=projectedFrameTimes(base.time,Date.now());
   for(const t of times)frames.push({time:t,path:base.path,kind:'projected',offsetHours:(t-latest.time)/3600});
   slider.max=String(frames.length-1);slider.disabled=frames.length<2;play.disabled=frames.length<2;
   const dir=cardinalName(motion.vx,motion.vy),speed=Math.round(motion.speed);
   let eta;
   if(arrival.rainNow)eta='chuva sobre o ponto agora';
   else if(arrival.etaHours!==null)eta='chegada estimada ~'+clock(Date.now()+arrival.etaHours*3600000).slice(7);
   else eta='sem chuva a caminho nas próximas 2 h';
   projection.textContent='Projeção 2 h: chuva se deslocando para '+dir+' a ~'+speed+' km/h · '+eta+' · estimativa por extrapolação';
   trend.textContent='Animação: observado + nowcast + projeção Argos até '+clock(frames.at(-1).time*1000)+' · estimativa';
   drawTrajectory(projectionInfo,center);
  }catch(e){projection.textContent='Projeção de 2 h indisponível nesta consulta.';}
 }
 function showProjected(frame){
  const info=projectionInfo;if(!info)return false;
  const o=offsetDegrees(info.motion.vx,info.motion.vy,frame.offsetHours,info.center.lat),b=info.mosaic.bounds;
  const coords=[[b.west+o.dLon,b.north+o.dLat],[b.east+o.dLon,b.north+o.dLat],[b.east+o.dLon,b.south+o.dLat],[b.west+o.dLon,b.south+o.dLat]];
  try{
   const existing=map.getSource(projSource);
   if(existing&&typeof existing.setCoordinates==='function'){existing.setCoordinates(coords);map.setLayoutProperty(projLayer,'visibility','visible');}
   else{
    if(map.getLayer(projLayer))map.removeLayer(projLayer);if(existing)map.removeSource(projSource);
    map.addSource(projSource,{type:'image',url:info.mosaic.canvas.toDataURL('image/png'),coordinates:coords});
    map.addLayer({id:projLayer,type:'raster',source:projSource,paint:{'raster-opacity':0.75,'raster-fade-duration':0}});
   }
   if(map.getLayer(layer))map.setLayoutProperty(layer,'visibility','none');
   return true;
  }catch(e){return false;}
 }
 async function update(force=false){
  if(!active||closed||!enabled||request)return;
  const now=Date.now();if(!force&&fresh()&&now-lastSuccess<CACHE_MS){show(index);return;}if(!force&&now<nextAttempt){message(fresh()?'Mantendo os quadros disponíveis. Nova consulta em instantes.':'Falha na consulta anterior. Toque em Atualizar radar para tentar novamente.');return;}
  // Manual retries remain usable after failure/abort, but rapid taps cannot flood the provider.
  if(force&&now-lastAttempt<5000){message('Aguarde alguns segundos antes de consultar novamente.');return;}
  lastAttempt=now;const c=new AbortController(),id=++ticket;request=c;latest.disabled=true;notify();const timer=setTimeout(()=>c.abort(),10000);message('Consultando radar histórico…');
  try{
   const r=await fetch('https://api.rainviewer.com/public/weather-maps.json',{signal:c.signal,credentials:'omit',redirect:'error'});
   if(!r.ok||Number(r.headers.get('content-length')||0)>30000)throw Error('metadata unavailable');const raw=await r.text();if(raw.length>30000)throw Error('metadata oversized');const good=parseMetadata(JSON.parse(raw),Date.now());if(!good.length)throw Error('no recent frames');
   if(id!==ticket||closed||!active||!enabled)return;
   frames=good;lastSuccess=Date.now();nextAttempt=0;slider.max=String(good.length-1);slider.disabled=good.length<2;play.disabled=good.length<2;const future=good.filter(f=>f.kind==='nowcast');trend.textContent=future.length?'Animação: quadros observados + previsão até '+clock(future.at(-1).time*1000)+' · estimativa de curto prazo':'Sem previsão de curto prazo nesta consulta · só quadros observados';show(nowIndex());buildProjection();
  }catch(e){if(id===ticket&&!closed&&active&&enabled){nextAttempt=Date.now()+RETRY_MS;if(!fresh()){frames=[];slider.disabled=true;play.disabled=true;clear();}message(fresh()?'Falha na atualização. Mantendo o horário dos quadros disponíveis.':'Radar indisponível no momento. Toque em Atualizar radar para tentar novamente.');}}
  finally{clearTimeout(timer);if(request===c){request=null;latest.disabled=false;notify();}}
 }
 function cancel(){ticket++;lastAttempt=0;const old=request;request=null;latest.disabled=false;old?.abort();}
 function tick(){if(!enabled||!active||closed||frames.length<2||!fresh()){stop();return;}index=(index+1)%frames.length;show(index,false);play.textContent='Ⅱ Pausar';playTimer=setTimeout(tick,FRAME_MS);}
 function toggle(next){if(closed)return;enabled=!!next;panel.hidden=!enabled;stop();if(!enabled){cancel();clear();notify();return;}if(fresh())show(index);else update();notify();}
 play.addEventListener('click',()=>{if(playTimer){stop();return;}if(frames.length>1)tick();});slider.addEventListener('input',()=>show(Number(slider.value)));latest.addEventListener('click',()=>update(true));
 return {toggle,get enabled(){return enabled;},get state(){return {enabled,sourceTime,frames:frames.length,loading:!!request,message:messageText,latest:latestObserved()};},setActive(v){active=!!v;if(!active){stop();cancel();waiting=false;clear();}else if(enabled){if(fresh())show(index);else update();}},destroy(){if(closed)return;closed=true;enabled=false;stop();cancel();waiting=false;map.off('idle',styleReady);map.off('error',tileError);clear();panel.remove();}};
}
root.PhoneBrazilRadar={create,parseMetadata,tileUrl,estimateMotion,arrivalEstimate,projectedFrameTimes,cardinalName,offsetDegrees};
})(window);
