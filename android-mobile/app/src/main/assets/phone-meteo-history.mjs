// Local opt-in metadata only. Never store raw weather images, GPS, selected point,
// credentials, arbitrary event payloads, or derive an alert from history.
export const RETENTION=7*86400000,MAX_RECORDS=150,KEY='argos-meteo-history-v1',PREF='argos-meteo-history-enabled-v1',MAX_BYTES=96*1024;
const isTime=x=>Number.isSafeInteger(x)&&x>0;
const cleanText=x=>typeof x==='string'&&x.length>=1&&x.length<=100&&!/[\x00-\x1f\x7f]/.test(x)?x:null;
const sats={ir:'Infravermelho',color:'GeoColor',air:'RGB Air Mass',b08:'Vapor B08',b09:'Vapor B09',b10:'Vapor B10'};
const forecasts={comparison:'GFS / ECMWF / ICON',ensemble:'GEFS',profile:'Perfil GFS'};
export function sanitizeRecord(raw,now=Date.now()){
 if(!raw||!isTime(now)||!isTime(raw.time)||raw.time>now||raw.time<now-RETENTION)return null;
 const storedAt=raw.storedAt??now;
 if(!isTime(storedAt)||storedAt>now||storedAt<raw.time||storedAt<now-RETENTION)return null;
 const {kind,product,time}=raw,b={kind,product,time,storedAt};
 if(kind==='radar'){
  if(!['CAPPI','Storm Tracker'].includes(product)||!cleanText(raw.radar)||!cleanText(raw.owner)||!Number.isInteger(raw.altitude)||raw.altitude<2000||raw.altitude>16000||raw.altitude%1000)return null;
  const out={...b,radar:raw.radar,owner:raw.owner,altitude:raw.altitude};
  if(product==='Storm Tracker'){
   if(!isTime(raw.previousTime)||time-raw.previousTime<180000||time-raw.previousTime>1200000||!Number.isInteger(raw.tracks)||raw.tracks<0||raw.tracks>80)return null;
   Object.assign(out,{previousTime:raw.previousTime,tracks:raw.tracks});
  }
  return out;
 }
 if(kind==='satellite'){
  if(!Object.hasOwn(sats,product)||!Number.isFinite(raw.coverage)||raw.coverage<0||raw.coverage>1.01)return null;
  return {...b,coverage:Math.min(1,raw.coverage)};
 }
 if(kind==='forecast'){
  if(!Object.hasOwn(forecasts,product)||!isTime(raw.from)||!isTime(raw.to)||raw.from<time||raw.to<=raw.from||raw.to-raw.from>24*3600000||(raw.to-raw.from)%3600000||raw.to>time+26*3600000)return null;
  if(product==='comparison'&&(!Number.isInteger(raw.count)||raw.count<1||raw.count>3))return null;
  return {...b,from:raw.from,to:raw.to,...(product==='comparison'?{count:raw.count}:{})};
 }
 return null;
}
export function recordKey(r){
 return JSON.stringify([r.kind,r.product,r.time,r.radar??null,r.owner??null,r.altitude??null,r.previousTime??null,r.kind==='forecast'?r.storedAt:null]);
}
export function prune(records,now=Date.now()){
 if(!Array.isArray(records))return [];
 const byKey=new Map();
 for(const raw of records.slice(0,MAX_RECORDS*2)){
  const r=sanitizeRecord(raw,now);if(!r)continue;const k=recordKey(r);const old=byKey.get(k);if(!old||r.storedAt<old.storedAt)byKey.set(k,r);
 }
 return [...byKey.values()].sort((a,b)=>b.time-a.time||b.storedAt-a.storedAt).slice(0,MAX_RECORDS);
}
export function loadRecords(storage,now=Date.now()){
 try{const raw=storage.getItem(KEY);if(typeof raw!=='string'||raw.length>MAX_BYTES)return [];return prune(JSON.parse(raw),now);}catch{return [];}
}
export function saveRecords(storage,records,now=Date.now()){
 const clean=prune(records,now),raw=JSON.stringify(clean);if(raw.length>MAX_BYTES)throw Error('Limite de histórico');
 storage.setItem(KEY,raw);return clean;
}
export function describe(r){
 if(r.kind==='radar')return {title:r.product+' · '+r.radar,source:'INPE · '+r.owner,details:(r.altitude/1000)+' km'+(r.product==='Storm Tracker'?' · '+r.tracks+' deslocamento(s) estimado(s) entre quadros; não é previsão':' · refletividade observada')};
 if(r.kind==='satellite')return {title:'GOES-19 · '+sats[r.product],source:r.product.startsWith('b')?'INPE / NOAA':'NASA GIBS / NOAA',details:'Cobertura do recorte: '+Math.round(r.coverage*100)+'% · imagem observada; não mede chuva'};
 return {title:forecasts[r.product],source:'Open-Meteo · previsão',details:r.product==='comparison'?r.count+'/3 modelos consultados; horário de rodada não informado':'Consulta prevista; horário de rodada não informado'};
}
