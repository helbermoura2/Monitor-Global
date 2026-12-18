import {bulletinSurface} from './image-rendering.mjs';
import {coastalMap} from './tsunami-bulletin.mjs';
let coastPromise;
async function coastalReferences(){if(!coastPromise){coastPromise=(async()=>{const c=new AbortController(),timer=setTimeout(()=>c.abort(),5000);try{const r=await fetch('https://monitorglobal.top/assets/tsunami/ne-50m-coastal-regions.geojson',{signal:c.signal});if(!r.ok)throw Error('Coastal references unavailable');return await r.json();}finally{clearTimeout(timer);}})().catch(()=>{coastPromise=null;return {features:[]};});}return coastPromise;}
const white='#edf6fa',muted='#a9bfc9',panel='#122b3a',date=t=>Number.isFinite(t)?new Date(t).toLocaleString('pt-BR',{timeZone:'America/Sao_Paulo',day:'2-digit',month:'2-digit',hour:'2-digit',minute:'2-digit'})+' BRT':'Horário não informado';
// Cores legíveis no fundo escuro do cartão (o roxo da ameaça sai daqui;
// o modelo regional mantém as cores próprias para site/TV).
const tone={warning:'#ff867c',threat:'#f0aa50',advisory:'#fb923c',watch:'#fbbf24',noThreat:'#5cc9a6',ended:'#94a3b8',information:'#38bdf8',unknown:'#94a3b8'};
const groupLabel=g=>g.state==='threat'?'Ameaça internacional em avaliação':g.label;
export async function renderTsunamiImage(model,{regions}={}){
 const surface=await bulletinSurface(),p=surface.p,box=(x,y,w,h,c=panel)=>p.roundRect(x,y,w,h,c);
 const fit=(s,z,max,bold=false)=>{s=String(s||'');while(p.measure(s,z,bold)>max&&s.length>3)s=s.slice(0,-4)+'...';return s;};
 const text=(s,x,y,z=14,c=white,b=false,max=724)=>p.text(fit(s,z,max,b),x,y,z,c,b);
 const wrap=(s,z,max,count=2)=>{let current='',out=[];for(const word of String(s).split(/\s+/)){if(p.measure((current+' '+word).trim(),z)>max&&current){out.push(current);current=word;}else current=(current+' '+word).trim();}if(current)out.push(current);return out.slice(0,count).map((line,i)=>i===count-1&&out.length>count?fit(out.slice(i).join(' '),z,max):line);};
 globalThis.QuakeCardLayout.drawBrand(p,'BOLETIM REGIONAL');
 text('TSUNAMI',28,64,44,white,true);
 // Veredito primeiro, na cor do estado das costas citadas.
 const verdict=model.verdict||{text:model.title,tone:model.state},color=tone[verdict.tone]||tone.unknown;
 text(verdict.text,28,124,25,color,true,724);
 const depth=Number.isFinite(model.host?.originDepth)?' · '+model.host.originDepth.toLocaleString('pt-BR')+' km':'';
 const place=model.host?.place?' · '+model.host.place:'';
 text(Number.isFinite(model.host?.originMag)?'Sismo associado M'+model.host.originMag.toFixed(1).replace('.',',')+depth+place:'Sismo associado não informado no boletim',28,158,16,muted,false,724);
 const map=coastalMap(model,regions||await coastalReferences()),rect={x:24,y:188,width:752,height:400};let available=false;
 const stroke=(a,b,c,r=1.5)=>{ // Liang–Barsky clip prevents long/offscreen strokes or painting outside the map.
  let [x,y]=a,[dx,dy]=[b[0]-x,b[1]-y],lo=0,hi=1;const q=[x-rect.x,rect.x+rect.width-x,y-rect.y,rect.y+rect.height-y],d=[-dx,dx,-dy,dy];for(let i=0;i<4;i++){if(!d[i]){if(q[i]<0)return;}else{const t=q[i]/d[i];if(d[i]<0)lo=Math.max(lo,t);else hi=Math.min(hi,t);if(lo>hi)return;}}
  const length=Math.hypot(dx,dy)*(hi-lo),steps=Math.ceil(length);for(let i=0;i<=steps;i++){const t=lo+(hi-lo)*i/Math.max(1,steps);p.dot(x+dx*t,y+dy*t,r,c);}
 };
 // Afasta o zoom até contexto regional: nunca painel de oceano vazio.
 if(map.frame&&(map.frame.maxLon-map.frame.minLon)<11){const cx=(map.frame.minLon+map.frame.maxLon)/2,cy=(map.frame.minLat+map.frame.maxLat)/2,half=5.5;map.frame={...map.frame,minLon:cx-half,maxLon:cx+half,minLat:cy-half*rect.height/rect.width,maxLat:cy+half*rect.height/rect.width,zoom:Math.max(3,Math.min(10,Math.floor(Math.log2(180/half))))};}
 if(map.frame){available=await surface.map(map.frame,rect,{labels:true});const f=map.frame,project=([lon,lat])=>{lon+=360*Math.round(((f.minLon+f.maxLon)/2-lon)/360);return [rect.x+(lon-f.minLon)/(f.maxLon-f.minLon)*rect.width,rect.y+(f.maxLat-lat)/(f.maxLat-f.minLat)*rect.height];};
  for(const l of map.lines)for(let i=1;i<l.points.length;i++)stroke(project(l.points[i-1]),project(l.points[i]),tone[l.official?'warning':model.primary?.state]||l.color,1.8);
  if(map.origin){const [x,y]=project(map.origin);p.dot(x,y,7,white);p.dot(x,y,4.5,'#e79788');const lx=Math.min(600,Math.max(32,x-78)),ly=Math.min(rect.y+rect.height-36,Math.max(rect.y+10,y-42));box(lx,ly,164,27);text('Origem do sismo',lx+10,ly+6,13);}
  const mid=(f.minLat+f.maxLat)/2,kmSpan=(f.maxLon-f.minLon)*111.32*Math.max(.05,Math.cos(mid*Math.PI/180)),target=kmSpan*.17,unit=10**Math.floor(Math.log10(target)),km=[1,2,5,10].map(n=>n*unit).filter(n=>n<=target).at(-1)||unit,w=km/kmSpan*rect.width;
  box(548,rect.y+rect.height-44,210,36);p.rect(560,rect.y+rect.height-18,w,2,white);text('0',560,rect.y+rect.height-38,12);text(km+' km',560+w-30,rect.y+rect.height-38,12);
 }
 if(!available)text('Base cartográfica indisponível',38,206,15,muted);
 let y=rect.y+rect.height+16;
 text('Referências das costas citadas; não representam inundação ou alcance em terra.',28,y,12,muted);y+=21;
 text(map.unmapped.length?'Parte das regiões não possui referência cartográfica: consulte o boletim.':map.cropped?'Mapa centrado no epicentro; há costas citadas fora do enquadramento.':'Situação na emissão de cada boletim; outras costas podem ter situação diferente.',28,y,11,muted);y+=38;
 text('SITUAÇÃO POR REGIÃO',28,y,20,white,true);y+=34;
 // Blocos agrupados por estado: fonte e horário uma única vez por bloco,
 // sem seção de atualizações repetindo a situação.
 const order=g=>g.state==='warning'?0:g.state==='threat'&&g.rows.some(r=>r.scoped)?1:g.state==='advisory'?2:g.state==='watch'?3:g.state==='noThreat'?4:g.state==='ended'?5:g.state==='information'?6:7;
 const shown=[...model.groups].sort((a,b)=>order(a)-order(b)||b.issuedAt-a.issuedAt).slice(0,4);let anyHeight=false;
 for(const g of shown){
  const c=g.stale?tone.unknown:tone[g.state]||tone.unknown,regionLines=wrap(g.regions.join(' · '),16,676,2),h=62+regionLines.length*21;
  box(24,y,752,h);p.rect(24,y,5,h,c);p.dot(48,y+18,5,c);
  text(groupLabel(g)+(g.stale?' · última informação':''),66,y+8,17,c,true,686);
  regionLines.forEach((line,i)=>text(line,48,y+36+i*21,16,white,false,700));
  text(g.source+' · '+date(g.issuedAt)+(g.stale?' · atualização indisponível':''),48,y+36+regionLines.length*21,13,muted,false,400);
  const heights=g.rows.map(r=>r.category).filter(v=>/\d.*(?:meters|metres|metros)/i.test(v));
  if(heights.length){anyHeight=true;text('Previsão: '+[...new Set(heights)].join(' · ').replace(/LESS THAN/gi,'menor que').replace(/GREATER THAN|MORE THAN/gi,'maior que').replace(/TO/gi,'a').replace(/METERS|METRES/gi,'m').replace(/(\d)\.(\d)/g,'$1,$2'),448,y+36+regionLines.length*21,12,muted,false,312);}
  y+=h+16;
 }
 if(model.groups.length>shown.length){text('Outras regiões e detalhes: consulte o boletim oficial.',28,y,13,muted);y+=28;}
 // Altura/chegada não informadas em uma linha, sem caixas.
 text(anyHeight?'Altura prevista por região no boletim · chegada prevista não informada.':'Altura e chegada previstas: não informadas.',28,y+2,15,muted);y+=40;
 box(24,y,752,68);p.rect(24,y,5,68,model.state==='ended'?tone.ended:tone.threat);
 wrap(model.state==='ended'?'Aviso encerrado apenas para as regiões indicadas. Siga as orientações finais da autoridade.':'Nas áreas sob aviso, siga as orientações das autoridades locais.',17,700,2).forEach((line,i)=>text(line,44,y+14+i*23,17,white,true,700));
 y+=92;
 text('A magnitude do sismo, sozinha, não define a ameaça de tsunami.',28,y,13,muted);y+=26;
 text('Consulte a fonte oficial para regiões, horários e recomendações completas.',28,y,13,muted);
 globalThis.QuakeCardLayout.drawFooter(p);
 return surface.png();
}
