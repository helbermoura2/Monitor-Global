import './js/tsunami-link.js';
import './js/tsunami-regional-model.js';
import './js/tsunami-bulletin-origin.js';
// NOAA Atom entries carry the region in <title>; bulletin category is in summary/feed.
const clean=s=>String(s||'').replace(/<!\[CDATA\[([\s\S]*?)\]\]>/g,'$1').replace(/<[^>]*>/g,' ').replace(/&lt;/g,'<').replace(/&gt;/g,'>').replace(/&amp;/g,'&').replace(/&quot;/g,'"').replace(/&#39;|&apos;/g,"'").replace(/\s+/g,' ').trim();
const tag=(s,n)=>{const m=s.match(new RegExp('<(?:[\\w-]+:)?'+n+'\\b[^>]*>([\\s\\S]*?)<\\/(?:[\\w-]+:)?'+n+'>','i'));return m?clean(m[1]):'';};
const numeric=value=>value!==null&&value!==undefined&&String(value).trim()!==''&&Number.isFinite(Number(value))?Number(value):null;
function originText(text){
 // Read only the origin field and its continuation lines, not the issuance date.
 const field=text.match(/(?:ORIGIN TIME|TIEMPO DE ORIGEN)\s+([^\n]+(?:\n[ \t]+\d[^\n]*)*)/i)?.[1]||'';
 const offsets={UTC:0,CHST:10,HST:-10,AKDT:-8,AKST:-9,PDT:-7,PST:-8};
 const matches=[...field.matchAll(/(\d{1,2})(\d{2})(?::?(\d{2}))?\s*(AM|PM)?\s+(UTC|CHST|HST|AKDT|AKST|PDT|PST)\s+([A-Z]{3})\s+(\d{1,2})\s+(\d{4})/gi)];
 const m=matches.find(m=>m[5].toUpperCase()==='UTC')||matches[0];if(!m)return null;
 const months=['JAN','FEB','MAR','APR','MAY','JUN','JUL','AUG','SEP','OCT','NOV','DEC'],month=months.indexOf(m[6].toUpperCase());
 let hour=Number(m[1]);
 if(month<0||hour>23||Number(m[2])>59||Number(m[3]||0)>59||Number(m[7])<1||Number(m[7])>31)return null;
 if(m[4]){if(hour<1||hour>12)return null;hour=hour%12+(m[4].toUpperCase()==='PM'?12:0);}
 const local=Date.UTC(Number(m[8]),month,Number(m[7]),hour,Number(m[2]),Number(m[3]||0));
 return new Date(local).getUTCMonth()===month?local-offsets[m[5].toUpperCase()]*3600000:null;
}
export function parseTsunamiAtom(xml,source){
 const feed=xml.split(/<(?:[\w-]+:)?entry\b/i)[0],feedTitle=tag(feed,'title');
 return [...xml.matchAll(/<(?:[\w-]+:)?entry\b[^>]*>([\s\S]*?)<\/(?:[\w-]+:)?entry>/gi)].flatMap(([,entry])=>{
  const summary=tag(entry,'summary')||tag(entry,'content'),region=tag(entry,'title'),time=Date.parse(tag(entry,'updated')||tag(entry,'published'));
  if(!Number.isFinite(time))return [];
  const category=summary.match(/Category:\s*(Warning|Watch|Advisory|Information|Cancellation|Cancel(?:led)?)/i)?.[1]||feedTitle;
  const text=category.toLowerCase(),cancelled=/cancel|no tsunami warning|warning.*ended/.test(text),information=cancelled||/information/.test(text);
  const warningLevel=cancelled?'Encerrado':information?'Informativo':/warning/.test(text)?'Aviso':/watch/.test(text)?'Vigilância':/advisory/.test(text)?'Atenção':'Informativo';
  const warning=['Aviso','Vigilância','Atenção'].includes(warningLevel);
  const coastal=source==='NTWC'&&warning?ntwcCoastalAreas(summary):[];
  const lat=Number(tag(entry,'lat')),lng=Number(tag(entry,'long'));
  const coords=tag(entry,'lat')&&tag(entry,'long')&&Number.isFinite(lat)&&Number.isFinite(lng)&&Math.abs(lat)<=90&&Math.abs(lng)<=180?[lng,lat]:null;
  const links=[...entry.matchAll(/<link\b([^>]*)>/gi)].map(([,attrs])=>({rel:attrs.match(/rel=["']([^"']*)/i)?.[1],url:attrs.match(/href=["']([^"']*)/i)?.[1]}));
  const link=links.find(l=>l.rel==='alternate')?.url||links.find(l=>l.url)?.url||'https://www.tsunami.gov/';
  const bulletinId=tag(entry,'id')||link;
  const officialEventId=link.match(/\/events\/(PHEB|PAAQ)\/\d{4}\/\d{2}\/\d{2}\/([^/]+)\//)?.slice(1).join(':')||null;
  const originMag=numeric(summary.match(/(?:Preliminary )?Magnitude:\s*(\d+(?:\.\d+)?)/i)?.[1]);
  return [{id:'TS-'+source+'-'+bulletinId,source,type:'tsunami',title:feedTitle||'Boletim de tsunami',place:region||'Área do boletim oficial',description:summary,detail:summary,link,time,coords,coordinateRole:'earthquake-origin',affectedAreas:coastal,coverageAreas:informationAreas(summary,summary),originTime:originText(summary),originMag,officialEventId,hazardNature:warning?'warning':'bulletin',warningLevel,severityLabel:warningLevel,displayLabel:'Tsunami · '+warningLevel,sev:warningLevel==='Aviso'?4:warningLevel==='Atenção'?3:warning?2:0,cancelled,official:true}];
 });
}
export function parseTsunamiProduct(text,code){
 // These official products are JSON object literals in a JS assignment. Never execute them.
 const first=text.indexOf('{'),last=text.lastIndexOf('}');if(first<0||last<first)throw Error('Produto inválido');
 const p=JSON.parse(text.slice(first,last+1));
 const time=Date.parse(p.bulletinIssueTime);if(!Number.isFinite(time))throw Error('Data inválida');
 const area=(p.alerts?.areaList||[]).flat(Infinity).filter(a=>a&&typeof a==='object'&&a.zone);
 const segments=p.segments||[],categories=[...area,...segments].map(a=>String(a.category||''));
 const threat=categories.some(c=>!/cancel|no threat|no tsunami/i.test(c)&&/meters|metres|warning|watch|advisory|threat/i.test(c));
 const cancelled=!threat&&categories.some(c=>/cancel|no threat|no tsunami/i.test(c));
 const label=cancelled?'Encerrado':threat?'Ameaça internacional':'Informativo';
 const lat=numeric(p.eventLat),lng=numeric(p.eventLon),coords=Number.isFinite(lat)&&Number.isFinite(lng)&&Math.abs(lat)<=90&&Math.abs(lng)<=180?[lng,lat]:null;
 const details=area.map(a=>clean(a.zone)+': '+clean(a.category));
 const dir=String(p.eventDir||'');if(!/^\/events\/PHEB\/\d{4}\/\d{2}\/\d{2}\/[a-zA-Z0-9_-]+\/\d+\/[A-Z0-9]+\/$/.test(dir))throw Error('Caminho inválido');
 const source='PTWC',feedKey='PTWC-'+code;
 return [{id:'TS-'+feedKey+'-'+p.twcEventID+'-'+p.bulletinNr,feedKey,source,type:'tsunami',title:'PTWC · '+label,place:area.length?[...new Set(area.map(a=>clean(a.zone)))].join(' · '):clean(p.quakeLocation)||'Região do boletim PTWC',time,coords,coordinateRole:'earthquake-origin',originTime:Date.parse(p.originTime),originMag:numeric(p.eventMagnitude),originDepth:/^kilometers?$/i.test(p.eventDepthType||'')?numeric(p.eventDepth):/^meters?$/i.test(p.eventDepthType||'')&&numeric(p.eventDepth)!==null?numeric(p.eventDepth)/1000:null,bulletinNr:p.bulletinNr,officialEventId:'PHEB:'+p.twcEventID,affectedAreas:area.map(a=>({name:clean(a.zone),category:clean(a.category)})),detail:(threat?'Ameaça de tsunami estimada pelo PTWC. Autoridades locais definem as medidas para cada costa. ':'Boletim informativo do PTWC. ')+(details.length?'Faixas previstas no boletim: '+details.join('; ')+'. ':segments.map(a=>clean(a.recommendedActions||a.headline)).join(' ')),link:'https://www.tsunami.gov'+dir+code+'.txt',hazardNature:threat?'threat':'bulletin',warningLevel:label,displayLabel:'Tsunami · '+label,severityLabel:label,sev:threat?4:0,cancelled,official:true}];
}
// Avoid retrying a known rejected upstream on every 20-second refresh.
// Per-isolate only: NWS fallback keeps polling at the existing cadence.
const rejectedTsunamiFeeds=new Map(),REJECTED_FEED_MAX_DELAY_MS=120000;
function rejectedFeedDelay(header,now){
 if(!header)return 0;
 const seconds=Number(header),milliseconds=Number.isFinite(seconds)?seconds*1000:Date.parse(header)-now;
 return Number.isFinite(milliseconds)?Math.max(0,Math.min(REJECTED_FEED_MAX_DELAY_MS,milliseconds)):0;
}
let cache=null,inflight=null;
export async function getOfficialTsunamis(){
 if(cache&&Date.now()-cache.at<20000)return cache.data;
 if(inflight)return inflight;
 inflight=(async()=>{
  const definitions=[['PTWC','PHEB',false],['NTWC','PAAQ',false],...['WEPA40','WEPA42','WECA41','WECA43'].map(code=>['PTWC',code,true])];
  const sources=await Promise.all(definitions.map(async([source,code,product])=>{
   const feedKey=product?'PTWC-'+code:source+'-General',now=Date.now(),rejected=rejectedTsunamiFeeds.get(feedKey);
   if(rejected&&rejected.next>now)return {source,feedKey,ok:false,items:[],error:'HTTP '+rejected.status,httpStatus:rejected.status,retryAfterSeconds:Math.ceil((rejected.next-now)/1000)};
   const controller=new AbortController(),timer=setTimeout(()=>controller.abort(),12000);
   try{
    const r=await fetch(product?'https://www.tsunami.gov/events/js/PHEB'+code+'.js':'https://www.tsunami.gov/events/xml/'+code+'Atom.xml',{signal:controller.signal,headers:{Accept:product?'application/javascript, application/json, */*':'application/atom+xml'}});
    if(!r.ok){
     if(r.status>=400&&r.status<500&&r.status!==408){
      const failures=rejected?.status===r.status?Math.min(rejected.failures+1,3):1;
      const delay=Math.max(Math.min(REJECTED_FEED_MAX_DELAY_MS,60000*2**(failures-1)),rejectedFeedDelay(r.headers.get('Retry-After'),Date.now()));
      rejectedTsunamiFeeds.set(feedKey,{status:r.status,failures,next:Date.now()+delay});
     }else rejectedTsunamiFeeds.delete(feedKey);
     return {source,feedKey,ok:false,items:[],error:'HTTP '+r.status,httpStatus:r.status};
    }
    rejectedTsunamiFeeds.delete(feedKey);
    const text=await r.text();if(!product&&!/<(?:[\w-]+:)?feed\b/i.test(text))throw Error('Feed inválido');
    const items=(product?parseTsunamiProduct(text,code):parseTsunamiAtom(text,source)).map(item=>({...item,feedKey}));
    return {source,feedKey,ok:true,items:items.filter(item=>Date.now()-item.time<=72*3600000)};
   }catch(e){return {source,feedKey,ok:false,items:[],error:e.message};}finally{clearTimeout(timer);}
  }));
  if(sources.some(s=>!s.ok))sources.push(...await getNwsTsunamis());
  const data={source:'TSUNAMI-GOV',ok:sources.some(s=>s.ok),sources,items:globalThis.TsunamiLink.latest(sources.flatMap(s=>s.items))};
  cache={at:Date.now(),data};return data;
 })().finally(()=>inflight=null);return inflight;
}
// NWS republishes PTWC/NTWC text products on a separate official infrastructure.
// Read the latest bulletin for each product, never replay a superseded warning.
export function tsunamiForecastAreas(text){
 const section=String(text).split(/TSUNAMI THREAT FORECAST[^\n]*\n[-]+/i)[1]?.split(/RECOMMENDED ACTIONS/i)[0]||'';
 const areas=[];
 for(const block of section.split(/\n\s*\*/)){
  const m=block.match(/(?:POSSIBLE ALONG SOME COASTS OF|FOR THE COASTS OF)\s+([\s\S]+?)(?=(?<!\.)\.(?!\.)|$)/i);
  if(!m)continue;
  const category=block.match(/(?:REACHING|BE|TO BE)\s+((?:LESS THAN |MORE THAN )?\d+(?:\.\d+)?(?:\s+TO\s+\d+(?:\.\d+)?)?\s+METERS)/i)?.[1];
  if(!category)continue;
  for(const name of m[1].split(/\.{3}/).map(n=>clean(n).replace(/^AND\s+/i,'')).filter(Boolean))areas.push({name,category});
 }
 return areas;
}
export function evaluationThreatAreas(evaluation){
 if(!/HAZARDOUS TSUNAMI WAVES/i.test(evaluation))return [];
 const m=evaluation.match(/(?:ALONG(?: THE| SOME)? COASTS OF|FOR THE COASTS OF)\s+([\s\S]+?)(?=(?<!\.)\.(?!\.)|$)/i);if(!m)return [];
 const radius=evaluation.match(/WITHIN\s+(\d+(?:\.\d+)?)\s+KM[\s\S]{0,100}EPICENTER/i),radiusKm=radius?Number(radius[1]):null;
 return m[1].split(/\.{3}/).map(n=>clean(n).replace(/^AND\s+/i,'')).filter(Boolean).slice(0,30).map(name=>({name,category:'Warning',...(radiusKm>0&&radiusKm<20000?{radiusKm,scopeNote:'Trechos costeiros a até '+radiusKm+' km do epicentro, conforme o boletim.'}:{})}));
}
function informationAreas(evaluation,text){
 // Only the scope of an explicit no-threat statement; never use quake location.
 let scope=evaluation.match(/(?:NO TSUNAMI (?:THREAT|DANGER)(?: EXISTS)? (?:TO|FOR)|NO TSUNAMI DANGER FOR)\s+([\s\S]+?)(?=\.\s*(?:\*|$))/i)?.[1]||'';
 if(!scope&&/no existe peligro de tsunami/i.test(evaluation))scope=text.match(/MENSAJE INFORMATIVO DE TSUNAMI PARA\s+([\s\S]+?)\.\.\./i)?.[1]?.replace(/COLUMBIA BRITANICA/gi,'British Columbia')||'';
 const names=['Alaska','British Columbia','Washington','Oregon','California','Guam','Rota','Tinian','Saipan','Hawaii','American Samoa','Samoa'];
 const areas=names.filter(name=>new RegExp('\\b'+name+'\\b','i').test(scope)&&!(name==='Samoa'&&/American Samoa/i.test(scope)&&!/(?:or|and|\.\.\.)\s+Samoa/i.test(scope))).map(name=>({name,category:'No tsunami threat'}));
 if(/U\.S\. West Coast/i.test(evaluation)&&/no tsunami danger/i.test(evaluation))for(const name of ['Washington','Oregon','California'])if(!areas.some(a=>a.name===name))areas.push({name,category:'No tsunami threat'});
 return areas;
}
// Extract explicit NTWC coastal sections without inferring scope from epicenter.
export function ntwcCoastalAreas(text){
 const areas=[];
 const blocks=String(text).split(/\r?\n/);
 let category=null;
 for(const line of blocks){
  const heading=line.match(/^\s*(?:\*+\s*)?(?:TSUNAMI\s+)?(WARNING|ADVISORY|WATCH)\s+(?:IS\s+)?(?:IN EFFECT|AREAS?)\s*[:.]?\s*$/i);
  if(heading){category=heading[1].toLowerCase();continue;}
  if(/^\s*(?:\*+\s*)?(?:IMPACTS|RECOMMENDED ACTIONS|PRELIMINARY EARTHQUAKE|OBSERVATIONS|EVALUATION|NEXT UPDATE|INFORMATION STATEMENT)\b/i.test(line)){category=null;continue;}
  if(category&&/^\s*\*\s+/.test(line)){const name=clean(line.replace(/^\s*\*\s+/,'')).replace(/\s*[.;]$/,'');if(name)areas.push({name,category});}
 }
 return areas;
}
export function parseNwsTsunamiProduct(p){
 const source=p.issuingOffice==='PHEB'?'PTWC':p.issuingOffice==='PAAQ'?'NTWC':null;
 const time=Date.parse(p.issuanceTime),text=String(p.productText||'');
 if(!source||!Number.isFinite(time)||!text.trim()||!/^\w{6}$/.test(p.wmoCollectiveId||''))throw Error('Boletim NWS inválido');
 const evaluation=clean(text.split(/(?:EVALUATION|EVALUACI[ÓO]N)\s*\n[-]+/i)[1]?.split(/\n[A-Z][A-Z .-]+\n[-]+/)[0]||text.slice(0,1800));
 const cancelled=p.productCode!=='TIB'&&/THREAT HAS (?:NOW )?PASSED|NO (?:LONGER A |FURTHER )?TSUNAMI THREAT|(?:WARNING|WATCH|ADVISORY)[\s\S]{0,60}(?:CANCELLED|CANCELED)|FINAL (?:TSUNAMI )?MESSAGE/i.test(evaluation);
 const threat=!cancelled&&/HAZARDOUS TSUNAMI WAVES (?:ARE|FROM)|TSUNAMI (?:WARNING|WATCH|ADVISORY) (?:IS|IN EFFECT|REMAINS)|WIDESPREAD\s+HAZARDOUS TSUNAMI WAVES/i.test(evaluation);
 const coastal=source==='NTWC'&&!cancelled?ntwcCoastalAreas(text):[];
 const level=cancelled?'Encerrado':coastal.some(a=>a.category==='warning')?'Aviso':coastal.some(a=>a.category==='advisory')?'Atenção':coastal.some(a=>a.category==='watch')?'Vigilância':threat?'Ameaça internacional':'Informativo';
 const match=text.match(/(?:COORDINATES|COORDENADAS)\s+(\d+(?:\.\d+)?)\s+(NORTH|SOUTH|NORTE|SUR)\s+(\d+(?:\.\d+)?)\s+(EAST|WEST|ESTE|OESTE)/i);
 const coords=match?[Number(match[3])*(/^(WEST|OESTE)$/i.test(match[4])?-1:1),Number(match[1])*(/^(SOUTH|SUR)$/i.test(match[2])?-1:1)]:null;
 const forecast=text.split(/TSUNAMI THREAT FORECAST[^\n]*\n[-]+/i)[1]?.split(/RECOMMENDED ACTIONS/)[0]||evaluation;
 const location=text.match(/\* (?:LOCATION|LOCALIZACION)\s+([^\n]+)/i)?.[1]?.trim().replace(/^(?:in|en)\s+/i,'')||'Área do boletim oficial';
 const explicit=globalThis.TsunamiBulletinOrigin.parse(text);
 return [{id:'TS-NWS-'+p.id,feedKey:source+'-'+p.wmoCollectiveId,source,type:'tsunami',title:source+' · '+level,place:location==='Área do boletim oficial'?(explicit.place||location):location,time,coords:coords||explicit.coords,originDepth:explicit.originDepth,coordinateRole:'earthquake-origin',affectedAreas:coastal.length?coastal:tsunamiForecastAreas(text).length?tsunamiForecastAreas(text):threat?evaluationThreatAreas(evaluation):[],coverageAreas:informationAreas(evaluation,text),originTime:originText(text)||explicit.originTime,originMag:numeric(text.match(/\* (?:MAGNITUDE|MAGNITUD)\s+(\d+(?:\.\d+)?)/i)?.[1])??explicit.originMag,detail:'Boletim oficial '+source+', republicado pelo NWS. '+clean(forecast)+' Autoridades nacionais definem as medidas para cada costa.',description:clean(text),link:'https://api.weather.gov/products/'+p.id,bulletinUrl:'https://api.weather.gov/products/'+p.id,hazardNature:coastal.length?'warning':threat?'threat':'bulletin',warningLevel:level,severityLabel:level,displayLabel:'Tsunami · '+level,sev:level==='Aviso'?4:level==='Atenção'?3:level==='Vigilância'?2:threat?4:0,cancelled,official:true}];
}
async function nwsJson(url){const r=await fetch(url,{signal:AbortSignal.timeout(10000),headers:{Accept:'application/geo+json','User-Agent':'MonitorGlobal (https://monitorglobal.top)'}});if(!r.ok)throw Error('NWS HTTP '+r.status);return r.json();}
export async function getNwsTsunamis(){
 const catalogs=await Promise.all(['TSU','TIB'].map(async type=>{try{return {ok:true,entries:(await nwsJson('https://api.weather.gov/products/types/'+type))['@graph']||[]};}catch(e){return {ok:false,error:e.message,entries:[]};}}));
 const latest=new Map();
 for(const p of catalogs.flatMap(c=>c.entries).sort((a,b)=>Date.parse(b.issuanceTime)-Date.parse(a.issuanceTime))){if(!['PHEB','PAAQ'].includes(p.issuingOffice)||Date.now()-Date.parse(p.issuanceTime)>72*3600000||!/^[a-f\d-]{36}$/.test(p.id))continue;const key=p.issuingOffice+'-'+p.wmoCollectiveId;if(!latest.has(key))latest.set(key,p);}
 const sources=await Promise.all([...latest.values()].slice(0,12).map(async p=>{const source=p.issuingOffice==='PHEB'?'PTWC':'NTWC',feedKey=source+'-'+p.wmoCollectiveId;try{return {source,feedKey,ok:true,items:parseNwsTsunamiProduct(await nwsJson('https://api.weather.gov/products/'+p.id))};}catch(e){return {source,feedKey,ok:false,items:[],error:e.message};}}));
 if(!sources.length)sources.push({source:'PTWC',feedKey:'PTWC-NWS',ok:catalogs.every(c=>c.ok),items:[],error:catalogs.find(c=>!c.ok)?.error});
 return sources;
}
