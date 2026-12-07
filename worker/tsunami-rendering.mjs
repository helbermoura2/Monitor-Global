import {bulletinSurface} from './image-rendering.mjs';
import {coastalMap} from './tsunami-bulletin.mjs';
let coastPromise;
async function coastalReferences(){if(!coastPromise){coastPromise=(async()=>{const c=new AbortController(),timer=setTimeout(()=>c.abort(),5000);try{const r=await fetch('https://monitorglobal.top/assets/tsunami/ne-50m-coastal-regions.geojson',{signal:c.signal});if(!r.ok)throw Error('Coastal references unavailable');return await r.json();}finally{clearTimeout(timer);}})().catch(()=>{coastPromise=null;return {features:[]};});}return coastPromise;}
const white='#edf6fa',muted='#b4c9ce',panel='#142a33',date=t=>Number.isFinite(t)?new Date(t).toLocaleString('pt-BR',{timeZone:'America/Sao_Paulo',day:'2-digit',month:'2-digit',hour:'2-digit',minute:'2-digit'})+' BRT':'Horário não informado';
export async function renderTsunamiImage(model,{regions}={}){
 const surface=await bulletinSurface(),p=surface.p,box=(x,y,w,h,c=panel)=>p.roundRect(x,y,w,h,c);
 const fit=(s,z,max,bold=false)=>{s=String(s||'');while(p.measure(s,z,bold)>max&&s.length>3)s=s.slice(0,-4)+'...';return s;};
 const text=(s,x,y,z=14,c=white,b=false,max=724)=>p.text(fit(s,z,max,b),x,y,z,c,b);
 const lines=(s,x,y,z,max,count=2,c=white)=>{let current='',out=[];for(const word of String(s).split(/\s+/)){if(p.measure((current+' '+word).trim(),z)>max&&current){out.push(current);current=word;}else current=(current+' '+word).trim();}if(current)out.push(current);out.slice(0,count).forEach((s,i)=>text(i===count-1&&out.length>count?out.slice(i).join(' '):s,x,y+i*(z+4),z,c,false,max));};
 const bronze='#d4af37',silver='#edf6fa',center=(v,y,z,c=white,b=true,brand=false)=>{while(p.measure(v,z,b,brand)>728&&z>12)z--;p.text(v,(800-p.measure(v,z,b,brand))/2,y,z,c,b,brand);};
 const levels={warning:['ALERTA VERMELHO','#c90020'],advisory:['ALERTA LARANJA','#ea580c'],watch:['ALERTA AMARELO','#facc15'],information:['INFORMATIVO','#2563eb'],noThreat:['SEM AMEAÇA','#15803d'],ended:['AVISO ENCERRADO','#6b7280'],unknown:['NÃO CONFIRMADO','#64748b']};
 const [level,color]=levels[model.state]||levels.unknown;
 p.gradient(0,0,800,1440,'#03080d','#05263f');
 for(const [inset,c] of [[12,'#77542b'],[16,bronze],[20,'#72502b']]){p.rect(inset,inset,800-2*inset,2,c);p.rect(inset,1440-inset,800-2*inset,2,c);p.rect(inset,inset,2,1440-2*inset,c);p.rect(800-inset,inset,2,1440-2*inset,c);}
 p.officialLogo(340,30,120,84);
 center('ARGOS ORBIS',120,40,bronze,true,true);
 center('MONITORAMENTO GLOBAL',174,18,silver);
 p.rect(100,210,600,1,bronze);
 center('BOLETIM REGIONAL · '+date(model.primary?.issuedAt),222,17,silver);
 center('TSUNAMI',258,70,silver);
 p.gradient(48,350,704,66,color,'#301b24');
 p.rect(48,350,704,2,color);center(level,360,37,model.state==='watch'?'#111111':white);
 center(model.title,430,19,silver,false);
 const map=coastalMap(model,regions||await coastalReferences()),rect={x:30,y:480,width:740,height:700};let available=false;
 if(map.frame){const f=map.frame,mid=(f.minLat+f.maxLat)/2,lon=(f.minLon+f.maxLon)/2,half=Math.max((f.maxLon-f.minLon)/2,(f.maxLat-f.minLat)/2*rect.width/rect.height);map.frame={...f,minLon:lon-half,maxLon:lon+half,minLat:mid-half*rect.height/rect.width,maxLat:mid+half*rect.height/rect.width};}
 const stroke=(a,b,c,r=1.5)=>{ // Liang–Barsky clip prevents long/offscreen strokes or painting outside the map.
  let [x,y]=a,[dx,dy]=[b[0]-x,b[1]-y],lo=0,hi=1;const q=[x-rect.x,rect.x+rect.width-x,y-rect.y,rect.y+rect.height-y],d=[-dx,dx,-dy,dy];for(let i=0;i<4;i++){if(!d[i]){if(q[i]<0)return;}else{const t=q[i]/d[i];if(d[i]<0)lo=Math.max(lo,t);else hi=Math.min(hi,t);if(lo>hi)return;}}
  const length=Math.hypot(dx,dy)*(hi-lo),steps=Math.ceil(length);for(let i=0;i<=steps;i++){const t=lo+(hi-lo)*i/Math.max(1,steps);p.dot(x+dx*t,y+dy*t,r,c);}
 };
 if(map.frame){available=await surface.map(map.frame,rect,{labels:true});const f=map.frame,project=([lon,lat])=>{lon+=360*Math.round(((f.minLon+f.maxLon)/2-lon)/360);return [rect.x+(lon-f.minLon)/(f.maxLon-f.minLon)*rect.width,rect.y+(f.maxLat-lat)/(f.maxLat-f.minLat)*rect.height];};
  for(const l of map.lines)for(let i=1;i<l.points.length;i++)stroke(project(l.points[i-1]),project(l.points[i]),l.color,2.2);
  if(map.origin){const [x,y]=project(map.origin);if(x>rect.x+40&&x<rect.x+rect.width-40&&y>rect.y+40&&y<rect.y+rect.height-40){for(const radius of [12,24,36])p.arc(x,y,radius,1,0,360,'#c90020');p.dot(x,y,5,white);const mag=Number.isFinite(model.host?.originMag)?'M '+model.host.originMag.toFixed(1).replace('.',','):'Epicentro';text(mag,Math.min(650,x+15),Math.min(1140,y+18),20,white,true,110);}}

 }
 if(!available)center('Base cartográfica indisponível',780,20,muted);
 if(!map.lines.length)center('Costas não delimitadas no boletim',820,19,muted);
 p.rect(48,1192,704,1,bronze);
 center(fit(model.label,24,700,true),1205,24,silver);
 center('Costas citadas · não representa inundação',1250,15,muted,false);
 center('Fonte: '+(model.primary?.source||'Não informada'),1280,17,bronze);
 p.rect(48,1330,704,1,bronze);
 center('argosorbis.com.br     |     t.me/argosorbis',1350,20,silver);
 return surface.png();
}
