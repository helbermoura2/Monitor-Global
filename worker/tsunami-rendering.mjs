import {bulletinSurface} from './image-rendering.mjs';
import {TSUNAMI_FRAME_ART} from './tsunami-frame-art.mjs';
import {coastalMap} from './tsunami-bulletin.mjs';

const cream='#f2e3c8', gold='#c8a36c', muted='#d0c2a9';
const date=time=>Number.isFinite(time)?new Date(time).toLocaleString('pt-BR',{timeZone:'America/Sao_Paulo',day:'2-digit',month:'2-digit',year:'numeric',hour:'2-digit',minute:'2-digit'})+' BRT':'Horário não informado';
let coastPromise;
async function coastalReferences(){
 if(!coastPromise)coastPromise=(async()=>{const controller=new AbortController(),timer=setTimeout(()=>controller.abort(),5000);try{const response=await fetch('https://monitorglobal.top/assets/tsunami/ne-50m-coastal-regions.geojson',{signal:controller.signal});if(!response.ok)throw Error('Coastal references unavailable');return await response.json();}finally{clearTimeout(timer);}})().catch(()=>{coastPromise=null;return {features:[]};});
 return coastPromise;
}

export async function renderTsunamiImage(model,{regions}={}){
 const surface=await bulletinSurface(TSUNAMI_FRAME_ART), p=surface.p, serif=surface.serif;
 const fitted=(font,value,size,width,bold=false)=>{
  let text=String(value||'');
  while(font.measure(text,size,bold)>width && size>12)size--;
  while(font.measure(text,size,bold)>width && text.length>3)text=text.slice(0,-4)+'...';
  return {text,size};
 };
 const center=(font,value,y,size,color=cream,width=700,bold=false)=>{
  const fit=fitted(font,value,size,width,bold);
  font.text(fit.text,(800-font.measure(fit.text,fit.size,bold))/2,y,fit.size,color,bold);
 };
 const line=(y,x=60,w=680)=>p.rect(x,y,w,1,gold);
 const wrap=(value,width,size,maxLines=2)=>{
  const lines=[];let current='';
  for(const word of String(value||'').split(/\s+/)){
   const next=(current+' '+word).trim();
   if(current&&p.measure(next,size)>width){lines.push(current);current=word;}else current=next;
  }
  if(current)lines.push(current);
  if(lines.length>maxLines)lines[maxLines-1]=lines.slice(maxLines-1).join(' ');
  return lines.slice(0,maxLines);
 };
 p.officialLogo(329,32,142,77);
 center(serif,'ARGOS ORBIS',112,27,gold);
 line(146,175,450);
 center(serif,'BOLETIM REGIONAL · '+date(model.primary?.issuedAt),154,19,gold);
 line(181,80,640);
 center(serif,'TSUNAMI',188,65);
 p.rect(70,270,660,43,model.state==='ended'?'#30443e':'#704235');
 center(serif,model.title,276,25,cream,630);
 const label=wrap(model.label,680,19,2);
 label.forEach((text,i)=>center(p,text,326+i*25,19,cream));
 const map=coastalMap(model,regions||await coastalReferences());
 const rect={x:34,y:375,width:732,height:430};
 // Cover the artwork in the map area so missing imagery cannot be mistaken for geography.
 p.rect(rect.x,rect.y,rect.width,rect.height,'#071e28');
 let available=false;
 if(map.frame){
  available=await surface.map(map.frame,rect,{labels:true});
  const f=map.frame,project=([lon,lat])=>{lon+=360*Math.round(((f.minLon+f.maxLon)/2-lon)/360);return [rect.x+(lon-f.minLon)/(f.maxLon-f.minLon)*rect.width,rect.y+(f.maxLat-lat)/(f.maxLat-f.minLat)*rect.height];};
  const stroke=(a,b,color)=>{
   let [x,y]=a,[dx,dy]=[b[0]-x,b[1]-y],lo=0,hi=1;
   const q=[x-rect.x,rect.x+rect.width-x,y-rect.y,rect.y+rect.height-y],d=[-dx,dx,-dy,dy];
   for(let i=0;i<4;i++){if(!d[i]){if(q[i]<0)return;}else{const t=q[i]/d[i];if(d[i]<0)lo=Math.max(lo,t);else hi=Math.min(hi,t);if(lo>hi)return;}}
   const steps=Math.ceil(Math.hypot(dx,dy)*(hi-lo));
   for(let i=0;i<=steps;i++){const t=lo+(hi-lo)*i/Math.max(1,steps);p.dot(x+dx*t,y+dy*t,1.6,color);}
  };
  for(const coast of map.lines)for(let i=1;i<coast.points.length;i++)stroke(project(coast.points[i-1]),project(coast.points[i]),coast.color);
  if(map.origin){const [x,y]=project(map.origin);if(x>=rect.x&&x<=rect.x+rect.width&&y>=rect.y&&y<=rect.y+rect.height){p.dot(x,y,6,cream);p.dot(x,y,4,'#c96c4e');}}
 }
 if(!available)center(p,'Base cartográfica indisponível',390,16,cream);
 p.rect(rect.x,rect.y,rect.width,1,gold);p.rect(rect.x,rect.y+rect.height,rect.width,1,gold);
 center(p,map.origin?'Ponto: origem do sismo · linhas: costas citadas no boletim':'Linhas: costas citadas no boletim',818,12,muted);
 center(serif,'SISMO ASSOCIADO',860,22,gold);
 line(878,58,145);line(878,597,145);
 const host=model.host||{};
 const magnitude=Number.isFinite(host.originMag)?'M '+host.originMag.toFixed(1).replace('.',','):'Não informado';
 const depth=Number.isFinite(host.originDepth)?host.originDepth.toLocaleString('pt-BR')+' km':'Não informada';
 const coords=host.coordinateRole==='earthquake-origin'&&Array.isArray(host.coords)&&host.coords.every(Number.isFinite)
  ?Math.abs(host.coords[1]).toFixed(1).replace('.',',')+'° '+(host.coords[1]>=0?'N':'S')+' · '+Math.abs(host.coords[0]).toFixed(1).replace('.',',')+'° '+(host.coords[0]>=0?'E':'O'):'Não informado';
 const cols=[['MAGNITUDE',magnitude],['PROFUNDIDADE',depth],['EPICENTRO',coords]];
 for(const [i,[label,value]] of cols.entries()){
  const x=46+i*236;
  const title=fitted(p,label,13,218,true);p.text(title.text,x+(218-p.measure(title.text,title.size,true))/2,900,title.size,muted,true);
  const data=fitted(serif,value,23,218);serif.text(data.text,x+(218-serif.measure(data.text,data.size))/2,922,data.size,cream);
  if(i<2)p.rect(x+227,902,1,48,gold);
 }
 line(980);
 center(serif,'SITUAÇÃO POR REGIÃO',990,20,gold);
 const groups=model.groups.slice(0,3);
 for(const [i,g] of groups.entries()){
  const y=1024+i*49;
  const status=g.label+(g.stale?' · atualização indisponível':'');
  const left=fitted(p,status,16,680,true);p.text(left.text,60,y,left.size,g.stale?muted:g.color,true);
  const detail=fitted(p,g.regions.join(' · ')+' · '+g.source+' · '+date(g.issuedAt),14,680);
  p.text(detail.text,60,y+21,detail.size,cream);
 }
 if(model.groups.length>3)center(p,'Outras regiões e detalhes no boletim oficial.',1173,13,muted);
 const heights=[...new Set(model.groups.flatMap(g=>g.rows.map(row=>row.category)).filter(value=>/\d.*(?:meters|metres|metros)/i.test(value||'')))];
 const heightText=heights.length?heights.join(' · ').replace(/LESS THAN/gi,'menor que').replace(/GREATER THAN|MORE THAN/gi,'maior que').replace(/\bTO\b/gi,'a').replace(/METERS|METRES/gi,'m').replace(/(\d)\.(\d)/g,'$1,$2'):'Não informada';
 center(p,'Altura prevista: '+heightText+' · Chegada: não informada',1188,13,muted);
 line(1204);
 const message=model.state==='ended'?'Aviso encerrado apenas nas regiões indicadas. Siga as autoridades locais.':'Nas áreas sob aviso, siga as orientações das autoridades locais.';
 wrap(message,660,19,2).forEach((text,i)=>center(serif,text,1220+i*26,20,cream));
 line(1282);
 center(p,'Consulte a fonte oficial para horários e recomendações completas.',1300,14,muted);
 center(serif,'Fonte: '+[...new Set(model.groups.map(g=>g.source).filter(Boolean))].join(' · '),1340,16,gold);
 p.text('argosorbis.com.br',49,1391,14,cream,true);
 const channel='t.me/argosorbis';p.text(channel,751-p.measure(channel,14,true),1391,14,cream,true);
 return surface.png();
}
