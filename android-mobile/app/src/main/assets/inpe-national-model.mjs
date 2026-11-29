// INPE CAPPI 3 km: national, bounded discovery and strongest observed reflectivity.
import {discover} from './inpe-radar-catalog.mjs';
import {selectCappi,officialCappiUrl,MAX_AGE} from './inpe-radar-layer-model.mjs';
import {DBZ_PALETTE} from './inpe-radar-grid.mjs';
export const BOUNDS=[-77,-35,-25,7], SIZE=2048, REFRESH=300000;
const merc=lat=>Math.log(Math.tan(Math.PI/4+lat*Math.PI/360));
const palette=DBZ_PALETTE.map(([,hex])=>[parseInt(hex.slice(1,3),16),parseInt(hex.slice(3,5),16),parseInt(hex.slice(5,7),16),255]);
const colorRank=new Map(palette.map(([r,g,b],i)=>[(r<<16)|(g<<8)|b,i+1]));
export function nationalTiles(){
 const tiles=[];
 for(let x=BOUNDS[0];x<BOUNDS[2];x+=10)for(let y=BOUNDS[1];y<BOUNDS[3];y+=10)tiles.push([x,y,Math.min(x+10,BOUNDS[2]),Math.min(y+10,BOUNDS[3])]);
 return tiles;
}
function split(b){const [w,s,e,n]=b;if(e-w>=n-s){const m=(w+e)/2;return [[w,s,m,n],[m,s,e,n]];}const m=(s+n)/2;return [[w,s,e,m],[w,m,e,n]];}
// Try recent real CAPPI observations and alternate 3 km data, never stale or synthetic.
export function nationalCandidates(frames,now=Date.now()){
 const candidates=[],seen=new Set();
 for(const frame of [...frames].sort((a,b)=>b.time-a.time)){
  if(!selectCappi(frame,3000,now))continue;
  for(const product of ['cappi3km','cappi15l']){
   const href=officialCappiUrl(frame.products?.[product]?.href,product);
   if(href&&!seen.has(href)){seen.add(href);candidates.push({frame,selection:{product,href,altitude:3000}});}
  }
  if(candidates.length>=4)break;
 }
 return candidates.slice(0,4);
}
export async function discoverNational({now=Date.now(),signal,lookup=discover,budget=96,onProgress=()=>{}}={}){
 const queue=nationalTiles().map(bounds=>({bounds,depth:0})),groups=new Map();let calls=0,failed=0,partial=false;
 while(queue.length&&!signal?.aborted&&calls<budget){
  const batch=queue.splice(0,Math.min(3,budget-calls));calls+=batch.length;
  await Promise.all(batch.map(async({bounds,depth})=>{
   try{
    const c=new AbortController(),abort=()=>c.abort();
    signal?.addEventListener('abort',abort,{once:true});if(signal?.aborted)c.abort();
    const timer=setTimeout(abort,15000);
    let data;
    try{data=await lookup(bounds,{now,signal:c.signal});}finally{clearTimeout(timer);signal?.removeEventListener('abort',abort);}
    for(const radar of data.radars||[]){
     const key=radar.owner+'|'+radar.radar,prior=groups.get(key)||new Map();
     for(const frame of radar.frames||[])prior.set(frame.id,frame);
     groups.set(key,prior);
    }
    if(data.partial){if(depth<5)queue.push(...split(bounds).map(b=>({bounds:b,depth:depth+1})));else partial=true;}
   }catch{failed++;}
  }));
  onProgress({calls,found:groups.size});
 }
 const radars=[...groups].map(([key,frames])=>{
  const recent=[...frames.values()].sort((a,b)=>b.time-a.time);
  const candidates=nationalCandidates(recent,now),frame=candidates[0]?.frame;
  return {key,radar:recent[0]?.radar,owner:recent[0]?.owner,frame,candidates};
 }).sort((a,b)=>a.key.localeCompare(b.key));
 return {radars,calls,failed,partial:partial||failed>0||queue.length>0||!!signal?.aborted};
}
export function createMosaic(size=SIZE,bounds=BOUNDS){
 if(!Number.isInteger(size)||size<1||size>SIZE)throw Error('Invalid mosaic size');
 const [w,s,e,n]=bounds;
 const top=merc(n),bottom=merc(s),ranks=new Uint8Array(size*size);
 return {size,bounds:[...bounds],ranks,coordinates:[[w,n],[e,n],[e,s],[w,s]],add(frame){
  const {rgba,coordinates}=frame;
  const width=Math.sqrt(rgba?.length/4);
  if(!(rgba instanceof Uint8ClampedArray)||!Number.isInteger(width)||width<1||width>512||!Array.isArray(coordinates)||coordinates.length!==4||!coordinates.every(p=>Array.isArray(p)&&p.length===2&&p.every(Number.isFinite)))throw Error('Invalid radar grid');
  const [fw,fn]=coordinates[0],[fe,fs]=coordinates[2];
  if(!(fw<fe&&fs<fn&&fs>-85&&fn<85&&coordinates[1][0]===fe&&coordinates[1][1]===fn&&coordinates[3][0]===fw&&coordinates[3][1]===fs))throw Error('Invalid radar bounds');
  const ft=merc(fn),fb=merc(fs);
  const x0=Math.max(0,Math.floor((fw-w)/(e-w)*size)),x1=Math.min(size,Math.ceil((fe-w)/(e-w)*size));
  const y0=Math.max(0,Math.floor((top-ft)/(top-bottom)*size)),y1=Math.min(size,Math.ceil((top-fb)/(top-bottom)*size));
  for(let y=y0;y<y1;y++){
   const my=top-(y+.5)*(top-bottom)/size;
   const sy=Math.floor((ft-my)/(ft-fb)*width);if(sy<0||sy>=width)continue;
   for(let x=x0;x<x1;x++){
    const lon=w+(x+.5)*(e-w)/size,sx=Math.floor((lon-fw)/(fe-fw)*width);if(sx<0||sx>=width)continue;
    const i=(sy*width+sx)*4;if(!rgba[i+3])continue;
    const rank=colorRank.get((rgba[i]<<16)|(rgba[i+1]<<8)|rgba[i+2])||0,index=y*size+x;
    if(rank>ranks[index])ranks[index]=rank;
   }
  }
 },rgba(){
  const out=new Uint8ClampedArray(size*size*4);
  for(let i=0;i<ranks.length;i++)if(ranks[i])out.set(palette[ranks[i]-1],i*4);
  return out;
 }};
}
export function freshSnapshots(snapshots,now=Date.now()){return snapshots.filter(s=>Number.isFinite(s.oldest)&&now-s.oldest<=MAX_AGE&&s.oldest<=now+60000).slice(-4);}
