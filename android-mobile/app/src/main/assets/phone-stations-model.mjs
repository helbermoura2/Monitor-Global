// Mobile station data model; catalog entries are not observations.
// AWC METAR API units: Celsius, knots, hPa. No inferred precipitation totals.
export const REGIONS=Object.freeze({N:['AC','AP','AM','PA','RO','RR','TO'],NE:['AL','BA','CE','MA','PB','PE','PI','RN','SE'],CO:['DF','GO','MT','MS'],SE:['ES','MG','RJ','SP'],S:['PR','RS','SC']});
export const ICAOS=Object.freeze({N:['SBEG','SBBE','SBPV','SBRB','SBMQ','SBBV','SBPJ'],NE:['SBSV','SBRF','SBFZ','SBNT','SBSL','SBJP','SBMO','SBTE','SBAR'],CO:['SBBR','SBGO','SBCY','SBCG'],SE:['SBSP','SBGR','SBMT','SBGL','SBRJ','SBCF','SBVT'],S:['SBCT','SBFL','SBPA']});
export const METAR_IDS=Object.freeze(Object.values(ICAOS).flat());
export const MAX_METAR_AGE=2*3600000;
const finite=Number.isFinite;
function number(v,min,max){
 if(typeof v==='string'){if(!/^-?\d+(?:\.\d+)?$/.test(v.trim()))return null;v=Number(v);}
 return typeof v==='number'&&finite(v)&&v>=min&&v<=max?v:null;
}
const region=(uf)=>Object.keys(REGIONS).find(k=>REGIONS[k].includes(uf));
const str=(v,max)=>typeof v==='string'&&v.trim().length>0&&v.trim().length<=max?v.trim():null;
const coords=(lon,lat)=>number(lon,-75,-28)!==null&&number(lat,-35,6)!==null;
export function normalizeInmetCatalog(data,type){
 if(!['T','M'].includes(type)||!Array.isArray(data)||data.length>2000)throw Error('Invalid INMET station catalog');
 const map=new Map();
 for(const x of data){
  if(!x||x.SG_ENTIDADE!=='INMET'||x.CD_SITUACAO!=='Operante'||x.DT_FIM_OPERACAO!==null||x.TP_ESTACAO!==(type==='T'?'Automatica':'Convencional'))continue;
  const code=str(x.CD_ESTACAO,10),name=str(x.DC_NOME,100),uf=x.SG_ESTADO,lon=number(x.VL_LONGITUDE,-75,-28),lat=number(x.VL_LATITUDE,-35,6);
  if(!code||!(type==='T'?/^[A-Z]\d{3}$/:/^\d{5}$/).test(code)||!name||!region(uf)||!coords(lon,lat))continue;
  const item={id:'INMET:'+code,code,name,uf,region:region(uf),lon,lat,altitudeM:number(x.VL_ALTITUDE,-100,3500),source:'INMET',kind:type==='T'?'automatic':'conventional',catalogStatus:'operante',observedAt:null,measurements:null};
  if(!map.has(code))map.set(code,item);
 }
 return [...map.values()].sort((a,b)=>a.code.localeCompare(b.code));
}
export function normalizeMetar(data,now=Date.now(),ids=METAR_IDS){
 if(!Array.isArray(data)||data.length>240||!Array.isArray(ids)||!ids.length||ids.length>60||ids.some(id=>!METAR_IDS.includes(id))||!finite(now))throw Error('Invalid METAR observations');
 const map=new Map();
 for(const x of data){
  if(!x||!ids.includes(x.icaoId)||!Number.isSafeInteger(x.obsTime)||!coords(x.lon,x.lat))continue;
  const observedAt=x.obsTime*1000;
  if(observedAt>now+60000||now-observedAt>MAX_METAR_AGE)continue;
  const raw=str(x.rawOb,1000);if(!raw||!new RegExp('^(?:(?:METAR|SPECI)\\s+)?'+x.icaoId+'\\s+').test(raw))continue;
  const temp=number(x.temp,-90,65),dew=number(x.dewp,-100,65),wind=number(x.wspd,0,250),gust=number(x.wgst,0,300),qnh=number(x.altim,800,1100);
  const dir=number(x.wdir,0,360);
  // Reject flagged fields when AWC reports a nonzero QC bitmask; retain raw observation.
  const cleanQC=x.qcField===0;
  const m={temperatureC:cleanQC?temp:null,dewPointC:cleanQC&&temp!==null&&dew!==null&&dew<=temp+.5?dew:null,windKmh:cleanQC&&wind!==null?wind*1.852:null,gustKmh:cleanQC&&gust!==null?gust*1.852:null,windDirectionDeg:cleanQC&&wind!==null&&wind>0?dir:null,pressureSeaLevelHpa:cleanQC?qnh:null,precipitationMm:null};
  const region=Object.keys(ICAOS).find(k=>ICAOS[k].includes(x.icaoId));
  const item={id:'METAR:'+x.icaoId,code:x.icaoId,name:str(x.name,150)||x.icaoId,region,lon:Number(x.lon),lat:Number(x.lat),altitudeM:number(x.elev,-100,3500),kind:'airport',source:'NOAA Aviation Weather Center',observedAt,raw,quality:cleanQC?'provider_qc_zero':'unknown_or_flagged',measurements:m};
  if(!map.has(x.icaoId)||observedAt>map.get(x.icaoId).observedAt)map.set(x.icaoId,item);
 }
 return [...map.values()].sort((a,b)=>a.code.localeCompare(b.code));
}
export function stationFeatures(stations,bounds){
 if(!Array.isArray(stations)||stations.length>10000||!Array.isArray(bounds)||bounds.length!==4||!bounds.every(finite)||bounds[0]>=bounds[2]||bounds[1]>=bounds[3])throw Error('Invalid station viewport');
 const [w,s,e,n]=bounds;
 return {type:'FeatureCollection',features:stations.filter(x=>x&&typeof x.id==='string'&&coords(x.lon,x.lat)&&x.lon>=w&&x.lon<=e&&x.lat>=s&&x.lat<=n).map(x=>({type:'Feature',id:x.id,geometry:{type:'Point',coordinates:[Number(x.lon),Number(x.lat)]},properties:{id:x.id,name:x.name,code:x.code,kind:x.kind,source:x.source,observedAt:x.observedAt,hasObservation:finite(x.observedAt)&&x.measurements!==null,...(x.kind==='rain_gauge'?{rainBand:x.rainBand,rain24Mm:x.rain24Mm,snapshotAt:x.snapshotAt}:{})}}))};
}
