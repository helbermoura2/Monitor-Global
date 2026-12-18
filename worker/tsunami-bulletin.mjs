import '../js/tsunami-link.js';
import '../js/tsunami-regional-model.js';
import '../js/tsunami-map-model.js';
const T=globalThis.TsunamiLink,R=globalThis.TsunamiRegional,M=globalThis.TsunamiMapModel;
export const TSUNAMI_CARD_VERSION='tsunami-coastal-v2';
export function related(a,b){if(a.officialEventId&&b.officialEventId&&a.officialEventId!==b.officialEventId&&(a.officialEventId.split(':')[0]===b.officialEventId.split(':')[0]||a.source===b.source))return false;return T.sameEvent(a,b)||T.origin(a)&&T.origin(b)&&Number.isFinite(a.originTime)&&Number.isFinite(b.originTime)&&Math.abs(a.originTime-b.originTime)<=120000&&T.distance(a.coords,b.coords)<=100;}
export function compactBulletin(a){const out={};for(const k of ['id','source','feedKey','time','coords','coordinateRole','originTime','originMag','originDepth','officialEventId','hazardNature','warningLevel','cancelled','official','expiresAt','bulletinNr'])if(a[k]!==undefined)out[k]=a[k];for(const k of ['place','detail','description','link','bulletinUrl'])if(a[k])out[k]=String(a[k]).slice(0,k==='detail'||k==='description'?2400:700);for(const k of ['affectedAreas','coverageAreas'])if(Array.isArray(a[k]))out[k]=a[k].slice(0,80).map(x=>typeof x==='string'?{name:x.slice(0,120)}:Object.fromEntries(Object.entries(x).filter(([key])=>['name','category','radiusKm','scopeNote'].includes(key)).map(([key,value])=>[key,typeof value==='string'?value.slice(0,key==='scopeNote'?240:160):value])));if(a.warningGeometry&&JSON.stringify(a.warningGeometry).length<60000)out.warningGeometry=a.warningGeometry;out.type='tsunami';return out;}
export function reconcile(previous,feed,now=Date.now()){
 const fresh=T.latest(feed?.items||[],now),latest=T.latest([...(previous||[]),...fresh],now),ids=new Set(fresh.map(a=>a.id));
 return latest.slice(0,12).map(a=>{if(a.cancelled&&!a.affectedAreas?.length&&!a.coverageAreas?.length){const old=(previous||[]).find(b=>(b.feedKey||b.source)===(a.feedKey||a.source)&&related(a,b));if(old)a={...a,affectedAreas:[...old.affectedAreas||[],...old.coverageAreas||[]].map(x=>({...typeof x==='string'?{name:x}:x,category:'Cancellation',scopeNote:'Último alcance informado pelo mesmo produto, agora encerrado.'}))};}return {...compactBulletin(a),_tsunamiStale:!ids.has(a.id)||feed?.ok!==true||!!feed.sources?.length&&!feed.sources.some(s=>s.ok&&(s.feedKey||s.source)===(a.feedKey||a.source))};});
}
export function bulletinModel(bulletins,history=[]){
 const rows=bulletins.flatMap(a=>R.rows(a)),groups=R.summarize(rows),primary=groups.find(g=>g.active&&!g.stale)||groups[0];
 const state=primary?.stale?'unknown':primary?.state||'unknown';
 // Veredito primeiro: o estado das costas nomeadas manda no título. Uma
 // ameaça internacional sem regiões detalhadas não abre o cartão quando as
 // costas citadas estão sem ameaça; ela aparece no bloco próprio, em âmbar.
 const fresh=groups.filter(g=>!g.stale),named=fresh.filter(g=>g.rows.some(r=>r.scoped)),namedState=s=>named.some(g=>g.state===s);
 const verdict=!fresh.length?{text:'Atualização indisponível; consulte a fonte oficial',tone:'unknown'}
  :namedState('warning')?{text:'Aviso de tsunami para as costas citadas',tone:'warning'}
  :namedState('threat')?{text:'Ameaça de tsunami para as costas citadas',tone:'threat'}
  :namedState('advisory')?{text:'Atenção para tsunami nas costas citadas',tone:'advisory'}
  :namedState('watch')?{text:'Vigilância de tsunami nas costas citadas',tone:'watch'}
  :named.length&&named.every(g=>['noThreat','ended'].includes(g.state))?{text:namedState('noThreat')?'Sem ameaça para as costas citadas':'Aviso encerrado nas regiões citadas',tone:'noThreat'}
  :fresh.some(g=>g.state==='threat')?{text:'Ameaça internacional em avaliação',tone:'threat'}
  :{text:{ended:'Aviso encerrado nas regiões citadas',noThreat:'Sem ameaça para as costas citadas',information:'Boletim informativo de tsunami',unknown:'Situação não confirmada; consulte a fonte oficial'}[state]||'Situação de tsunami por região',tone:state};
 const title=verdict.text;
 const host=bulletins.find(a=>a.id===primary?.rows[0]?.bulletinId)||bulletins[0];
 const label=primary?.regions.join(' · ')||'Regiões do boletim';
 const version=JSON.stringify([TSUNAMI_CARD_VERSION,bulletins.map(a=>[a.id,a.feedKey,a.time,a._tsunamiStale,a.cancelled,a.hazardNature,a.warningLevel,a.affectedAreas,a.coverageAreas,a.warningGeometry])]);
 return {bulletins,rows,groups,primary,state,title,verdict,label,host,history:history.slice(-2),version};
}
export function updateHistory(history,oldBulletins,bulletins){
 const updates=bulletins.filter(a=>!a._tsunamiStale&&!oldBulletins?.some(b=>b.id===a.id&&b.time>=a.time)).flatMap(a=>R.summarize(R.rows(a)).map(g=>({time:a.time,source:a.source,state:g.state,label:g.label,regions:g.regions.slice(0,8)})));
 return [...history||[],...updates].sort((a,b)=>a.time-b.time).filter((a,i,all)=>!all.slice(0,i).some(b=>JSON.stringify(a)===JSON.stringify(b))).slice(-2);
}
const lineStrings=g=>g?.type==='LineString'?[g.coordinates]:g?.type==='MultiLineString'?g.coordinates:g?.type==='Polygon'?g.coordinates:g?.type==='MultiPolygon'?g.coordinates.flat():[];
// Clip each coast segment to the distance explicitly stated by the authority.
function radiusClip(lines,origin,radius){if(!origin||!Number.isFinite(radius))return lines;const inside=p=>T.distance(origin,p)<=radius,result=[];
 for(const points of lines){let run=[];const flush=()=>{if(run.length>1)result.push(run);run=[];};for(let i=1;i<points.length;i++){const near=p=>[p[0]+360*Math.round((origin[0]-p[0])/360),p[1]],a=near(points[i-1]),b=near(points[i]),ia=inside(a),ib=inside(b);if(ia&&!run.length)run.push(a);if(ia!==ib){let lo=0,hi=1;for(let j=0;j<24;j++){const t=(lo+hi)/2,p=[a[0]+(b[0]-a[0])*t,a[1]+(b[1]-a[1])*t];if(inside(p)===ia)lo=t;else hi=t;}const t=(lo+hi)/2,p=[a[0]+(b[0]-a[0])*t,a[1]+(b[1]-a[1])*t];run.push(p);if(ia)flush();}if(ib)run.push(b);else flush();}flush();}return result;
}
// Clip coast polylines to the map window (Liang-Barsky per segment,
// runs preserved). Anything outside sets `cropped` so callers can
// disclose that cited coasts extend beyond the frame.
function clipLinesToFrame(lines,frame){
 const center=(frame.minLon+frame.maxLon)/2;
 const inside=p=>p[0]>=frame.minLon&&p[0]<=frame.maxLon&&p[1]>=frame.minLat&&p[1]<=frame.maxLat;
 let cropped=false;const out=[];
 for(const line of lines){
  const pts=line.points.map(p=>[p[0]+360*Math.round((center-p[0])/360),p[1]]);
  let run=[];const flush=()=>{if(run.length>1)out.push({...line,points:run});run=[];};
  for(let i=1;i<pts.length;i++){
   const a=pts[i-1],b=pts[i];
   if(!inside(a)||!inside(b))cropped=true;
   const dx=b[0]-a[0],dy=b[1]-a[1];let lo=0,hi=1,ok=true;
   const q=[a[0]-frame.minLon,frame.maxLon-a[0],a[1]-frame.minLat,frame.maxLat-a[1]],d=[-dx,dx,-dy,dy];
   for(let j=0;j<4;j++){if(!d[j]){if(q[j]<0){ok=false;break;}}else{const t=q[j]/d[j];if(d[j]<0)lo=Math.max(lo,t);else hi=Math.min(hi,t);if(lo>hi){ok=false;break;}}}
   if(!ok){flush();continue;}
   const start=[a[0]+dx*lo,a[1]+dy*lo],end=[a[0]+dx*hi,a[1]+dy*hi];
   const last=run[run.length-1];
   if(!last||Math.abs(last[0]-start[0])>1e-9||Math.abs(last[1]-start[1])>1e-9){flush();run=[start];}
   run.push(end);
   if(hi<1)flush();
  }
  flush();
 }
 return {lines:out,cropped};
}
export function coastalMap(model,regions){
 const lines=[],unmapped=[],chosen=model.primary?.rows||[];
 for(const row of chosen){const a=model.bulletins.find(a=>a.id===row.bulletinId),area=[...a?.affectedAreas||[],...a?.coverageAreas||[]].find(x=>x.name===row.region);
  const item={...a,hazardNature:row.state==='threat'?'threat':row.active?'warning':'bulletin',cancelled:row.state==='ended',affectedAreas:row.scoped?[{name:row.region,category:row.state==='noThreat'?'No tsunami threat':row.category}]:[],coverageAreas:[]};
  const map=M.build(item,regions);unmapped.push(...map.unmapped);
  for(const f of map.data.features.filter(f=>f.properties.band==='shoreline'||f.properties.kind==='official'))for(const points of radiusClip(lineStrings(f.geometry),T.origin(a)?a.coords:null,area?.radiusKm))if(points.length>1)lines.push({points,color:row.stale?'#94a3b8':row.color,official:f.properties.kind==='official'});
 }
 const points=lines.flatMap(l=>l.points),origin=T.origin(model.host)?model.host.coords:null;
 if(!points.length&&!origin)return {lines,unmapped,frame:null,origin,cropped:false};
 // Window centered on the epicenter with a hard cap (~15 degrees
 // half-width): framing every cited coast whole (Japan+Russia+
 // Alaska+Hawaii) produced a 196-degree frame with invalid
 // latitude and an unreadable dot in a dark ocean. Cited coasts
 // outside the window are clipped and reported via `cropped`, so
 // the caption can say so honestly instead of pretending the map
 // shows the whole bulletin scope.
 const MAX_HALF=15,ASPECT=800/430;
 let center,midY,half;
 if(origin){
  const anchor=points.length?M.longitudeBounds(points.map(p=>p[0])):[origin[0],origin[0]];
  center=origin[0]+360*Math.round(((anchor[0]+anchor[1])/2-origin[0])/360);
  midY=origin[1];
  let need=.35;
  for(const p of points){
   const lon=p[0]+360*Math.round((center-p[0])/360);
   need=Math.max(need,Math.abs(lon-center),Math.abs(p[1]-midY)*ASPECT);
  }
  half=Math.min(MAX_HALF,need*1.12);
 }else{
  const [west,east]=M.longitudeBounds(points.map(p=>p[0])),ys=points.map(p=>p[1]);
  center=(west+east)/2;midY=(Math.min(...ys)+Math.max(...ys))/2;
  half=Math.min(MAX_HALF,Math.max(.35,(east-west)/2,(Math.max(...ys)-Math.min(...ys))*ASPECT/2)*1.15);
 }
 const latSpan=half/ASPECT;
 midY=Math.max(-85+latSpan,Math.min(85-latSpan,midY));
 const frame={width:800,height:430,minLon:center-half,maxLon:center+half,minLat:midY-latSpan,maxLat:midY+latSpan,zoom:Math.max(3,Math.min(10,Math.floor(Math.log2(180/half))))};
 const clipped=clipLinesToFrame(lines,frame);
 return {lines:clipped.lines,unmapped,frame,origin,cropped:clipped.cropped};
}
export function bulletinCaption(model){const plain=s=>String(s||'').replace(/[\*_`\[\]]/g,''),date=t=>new Date(t).toLocaleString('pt-BR',{timeZone:'America/Sao_Paulo'})+' BRT';
 let text='🌊 Boletim regional de tsunami\n'+model.title+'\n';for(const g of model.groups.slice(0,4))text+='\n'+plain(g.regions.join(' · '))+'\n'+plain(g.label)+(g.stale?' · última informação; atualização indisponível':'')+'\n'+plain(g.source)+' · '+date(g.issuedAt)+'\n';
 text+='\nCada situação vale só para as costas citadas. As referências no mapa não representam inundação. Siga as autoridades locais.\n';const links=[...new Set(model.bulletins.map(a=>a.bulletinUrl||a.link).filter(u=>{try{return new URL(u).protocol==='https:';}catch{return false;}}))];if(links[0])text+='\nBoletim oficial: '+links[0]+'\n';return text.slice(0,980)+'\nhttps://monitorglobal.top';
}
