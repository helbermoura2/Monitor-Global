import {MAX_AGE,MIN_INTERVAL,MAX_INTERVAL,track,observedFeatures} from './phone-storm-tracker.mjs';
const ORIGIN='https://tilecache.rainviewer.com',META='https://api.rainviewer.com/public/weather-maps.json';
const SIZE=256;
const BRAZIL=[-74,-34,-34,6];
const radians=Math.PI/180;
const merc=lat=>Math.asinh(Math.tan(lat*radians));
const latitude=y=>Math.atan(Math.sinh(y))/radians;
const longitude=(x,n)=>x/n*360-180;
const row=(lat,n)=>(1-merc(lat)/Math.PI)*n/2;

export function recentPair(frames,now){
 const past=frames.filter(f=>f.time*1000<=now&&now-f.time*1000<=MAX_AGE);
 const latest=past.at(-1);
 if(!latest)return null;
 const previous=past.slice(0,-1).reverse().find(f=>f.path!==latest.path&&
  (latest.time-f.time)*1000>=MIN_INTERVAL&&(latest.time-f.time)*1000<=MAX_INTERVAL);
 return previous?[previous,latest]:null;
}
export function tileRegion(point){
 const z=point?7:5,n=2**z;
 const [w,s,e,b]=point?[point.lon,point.lat,point.lon,point.lat]:BRAZIL;
 const left=Math.floor((w+180)/360*n),right=Math.floor((e+180)/360*n);
 const top=Math.floor(row(b,n)),bottom=Math.floor(row(s,n));
 const coordinates=[[longitude(left,n),latitude(Math.PI*(1-2*top/n))],
  [longitude(right+1,n),latitude(Math.PI*(1-2*top/n))],[longitude(right+1,n),latitude(Math.PI*(1-2*(bottom+1)/n))],
  [longitude(left,n),latitude(Math.PI*(1-2*(bottom+1)/n))]];
 return {z,n,left,top,right,bottom,coordinates};
}
export function radarGrid(pixels,mask,x,y,n,reflectivity){
 const north=latitude(Math.PI*(1-2*y/n)),south=latitude(Math.PI*(1-2*(y+1)/n));
 const lon=Array.from({length:SIZE},(_,i)=>longitude(x+(i+.5)/SIZE,n));
 const lat=Array.from({length:SIZE},(_,i)=>north+(south-north)*(i+.5)/SIZE);
 const values=new Int16Array(SIZE*SIZE);values.fill(-99);
 for(let j=0;j<SIZE;j++){
  const sourceRow=Math.min(SIZE-1,Math.max(0,Math.floor((row(lat[j],n)-y)*SIZE)));
  for(let i=0;i<SIZE;i++){
   const k=(sourceRow*SIZE+i)*4;
   if(mask[k+3]>=32)continue;
   if(pixels[k+3]===0){values[j*SIZE+i]=-30;continue;}
   const dbz=reflectivity(pixels[k],pixels[k+1],pixels[k+2],255);
   if(dbz!==null)values[j*SIZE+i]=dbz;
  }
 }
 return {lon,lat,values};
}
async function read(url,signal,limit){
 const response=await fetch(url,{signal,credentials:'omit',redirect:'manual'});
 if(!response.ok||Number(response.headers.get('content-length'))>limit)throw Error('Fonte indisponível');
 const blob=await response.blob();
 if(blob.size>limit)throw Error('Arquivo acima do limite');
 return blob;
}
async function pixels(url,signal){
 const bitmap=await createImageBitmap(await read(url,signal,550000));
 try{
  if(bitmap.width!==SIZE||bitmap.height!==SIZE)throw Error('Grade incompatível');
  const canvas=document.createElement('canvas');canvas.width=canvas.height=SIZE;
  const ctx=canvas.getContext('2d',{willReadFrequently:true});
  ctx.drawImage(bitmap,0,0);
  return ctx.getImageData(0,0,SIZE,SIZE);
 }finally{bitmap.close();}
}
export async function scanRainViewer(point,signal,now=Date.now()){
 const radar=window.PhoneBrazilRadar,reflectivity=window.PhoneStormSignals.reflectivity;
 const data=JSON.parse(await (await read(META,signal,40000)).text());
 const pair=recentPair(radar.parseMetadata(data,now),now);
 if(!pair)throw Error('RainViewer também está sem dois horários recentes comparáveis');
 const region=tileRegion(point),{z,n,left,right,top,bottom,coordinates}=region;
 const canvas=document.createElement('canvas');canvas.width=(right-left+1)*SIZE;canvas.height=(bottom-top+1)*SIZE;
 const ctx=canvas.getContext('2d'),tiles=[],features=[],tracks=[];
 let checked=0;
 for(let x=left;x<=right;x++)for(let y=top;y<=bottom;y++)tiles.push([x,y]);
 for(let i=0;i<tiles.length;i+=4){
  signal.throwIfAborted();
  await Promise.allSettled(tiles.slice(i,i+4).map(async ([x,y])=>{
   const mask=(await pixels(`${ORIGIN}/v2/coverage/0/256/${z}/${x}/${y}/0/0_0.png`,signal)).data;
   if(!mask.some((v,index)=>index%4===3&&v<32))return;
   const frames=await Promise.all(pair.map(frame=>pixels(radar.tileUrl(frame).replace('{z}',z).replace('{x}',x).replace('{y}',y).replace('/2/1_1.png','/2/0_1.png'),signal)));
   const grids=frames.map((image,index)=>({...radarGrid(image.data,mask,x,y,n,reflectivity),
    time:pair[index].time*1000,radar:`${z}/${x}/${y}`,owner:'RainViewer',product:'rainviewer',altitude:null}));
   const result=track(grids[0],grids[1],now);
   if(result.status!=='ok'||result.validFraction<=0)return;
   for(let k=3;k<mask.length;k+=4)if(mask[k]>=32)frames[1].data[k]=0;
   ctx.putImageData(frames[1],(x-left)*SIZE,(y-top)*SIZE);
   checked++;
   tracks.push(...result.tracks);
   features.push(...observedFeatures(result).features);
  }));
 }
 signal.throwIfAborted();
 if(!checked)throw Error('RainViewer sem pares com cobertura na área consultada');
 if(Date.now()-pair[0].time*1000>MAX_AGE)throw Error('Quadros expirados durante a análise');
 // Preserve line/point pairs and avoid filling the screen with unreadable markers.
 const points=features.filter(f=>f.geometry.type==='Point').sort((a,b)=>b.properties.peakDbz-a.properties.peakDbz).slice(0,60);
 const locations=new Set(points.map(p=>p.geometry.coordinates.join(',')));
 const lines=features.filter(f=>f.geometry.type==='LineString'&&locations.has(f.geometry.coordinates.at(-1).join(',')));
 return {url:canvas.toDataURL('image/png'),tileTemplate:radar.tileUrl(pair[1]),coordinates,checked,total:tiles.length,count:points.length,
  previous:pair[0].time*1000,current:pair[1].time*1000,tracks,motion:{type:'FeatureCollection',features:[...lines,...points]}};
}
