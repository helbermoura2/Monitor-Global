// Bounded optional geographic context. No Worker/DO requests and no invented places.
const cache=new Map();
import '../js/quake-card-layout.js';
export const contextFrame=ev=>globalThis.QuakeCardLayout.contextFrame(ev);
async function geoservePlaces(ev,maxradiuskm,minpopulation){
 const controller=new AbortController(),timer=setTimeout(()=>controller.abort(),3500);
 try{const u=new URL('https://earthquake.usgs.gov/ws/geoserve/places.json');for(const [k,v]of Object.entries({latitude:ev.lat,longitude:ev.lon,maxradiuskm,minpopulation,type:'geonames',limit:8}))u.searchParams.set(k,v);
 const r=await fetch(u,{signal:controller.signal});if(!r.ok)return null;const data=await r.json();
 const features=data.geonames?.features||[];
 return features.slice(0,8).map(p=>({name:String(p.properties?.name||'').slice(0,65),region:String(p.properties?.admin1_name||'').slice(0,65),country:String(p.properties?.country_name||'').slice(0,65),lat:Number(p.geometry?.coordinates?.[1]),lon:Number(p.geometry?.coordinates?.[0])})).filter(p=>p.name&&Number.isFinite(p.lat)&&Number.isFinite(p.lon));
 }catch{return null;}finally{clearTimeout(timer);}
}
export async function referencePlaces(ev){
 const remote=Number.isFinite(ev.mag)&&ev.mag>=6;
 const key=[ev.lat,ev.lon,remote?'m6':''].join('|'),hit=cache.get(key);if(hit&&hit.until>Date.now())return hit.places;
 // Cascade for remote M6+: a sparse epicenter (e.g. Kuril Islands)
 // may have no 10k+ locality within 400 km, yet real reference
 // cities exist farther away. Widen radius / lower the population
 // floor stepwise; distances are computed and labeled downstream,
 // never invented. Non-M6 keeps the original single query.
 const steps=remote?[[400,10000],[900,1000],[1600,0]]:[[400,10000]];
 const places=[],seen=new Set();let answered=false;
 for(const [radius,minPopulation]of steps){
  if(places.length>=5)break;
  const found=await geoservePlaces(ev,radius,minPopulation);
  if(found===null)continue;
  answered=true;
  for(const place of found){const id=[place.name,place.lat,place.lon].join('|');if(!seen.has(id)){seen.add(id);places.push(place);}}
 }
 if(!answered)return[];
 const result=places.slice(0,12);
 cache.set(key,{until:Date.now()+3600000,places:result});while(cache.size>24)cache.delete(cache.keys().next().value);return result;
}
export function drawMapReferences(p,frame,ev,places,layout=globalThis.QuakeCardLayout){
 const L=layout,H=L.MAP_HEIGHT,Y=L.MAP_Y,C=L.CONTEXT,bronze=L.bronze||L.version==='telegram-imperial-bronze-v1';
 const R=L.MAP_RECT;
 const project=R?(lon,lat)=>[R.x+(lon-frame.minLon)/(frame.maxLon-frame.minLon)*R.width,R.y+(frame.maxLat-lat)/(frame.maxLat-frame.minLat)*R.height]
  :(lon,lat)=>[(lon-frame.minLon)/(frame.maxLon-frame.minLon)*800,Y+(frame.maxLat-lat)/(frame.maxLat-frame.minLat)*H];
 const occupied=[[C.x,C.y,C.x+C.width,C.y+C.height],[285,Y+L.ANCHOR_Y-20,590,Y+L.ANCHOR_Y+55],[550,Y+H-60,784,Y+H]];
 if (L.bronze) occupied.push([0, 305, 270, 451], [336, 862, 470, 1004], [R.x, R.y+R.height-110, R.x+430, R.y+R.height], [R.x+R.width-90, R.y, R.x+R.width, R.y+90]);
 let count=0;for(const place of places){let lon=place.lon;lon+=360*Math.round((Number(ev.lon)-lon)/360);const [x,y]=project(lon,place.lat);let name=place.name;while(p.measure(name,15,true)>200&&name.length>3)name=name.slice(0,-4)+'...';const w=p.measure(name,15,true)+16,h=28,left=Math.max(R?R.x+8:16,Math.min((R?R.x+R.width-8:784)-w,x+10)),top=y-14;
 if(x<(R?R.x+8:16)||x>(R?R.x+R.width-8:784)||y<(R?R.y+16:Y+20)||y>(R?R.y+R.height-16:Y+H-24)||occupied.some(([a,b,c,d])=>left<c&&left+w>a&&top<d&&top+h>b))continue;
 p.dot(x,y,4,bronze?'#b78a61':'#ffffff');p.dot(x,y,2,bronze?'#2e1f18':'#162c34');p.roundRect(left,top,w,h,bronze?'#36251c':'#142a33');p.text(name,left+8,top+6,15,bronze?'#ead0a5':'#edf6fa',true);occupied.push([left,top,left+w,top+h]);if(++count===4)break;
 }
 if(layout.showScale===false)return;
 const lat=Number(ev.lat)*Math.PI/180,kmPerDegree=111.32*Math.max(.05,Math.cos(lat)),widthKm=(frame.maxLon-frame.minLon)*kmPerDegree;
 const target=widthKm*.2,unit=10**Math.floor(Math.log10(target)),km=[1,2,5,10].map(n=>n*unit).filter(n=>n<=target).at(-1)||unit,px=km/widthKm*800;
 const y=Y+H-52;p.roundRect(552,y,224,42,'#142a33');p.rect(566,y+28,px,2,'#edf6fa');p.rect(566,y+24,2,8,'#edf6fa');p.rect(566+px,y+24,2,8,'#edf6fa');p.text('0',566,y+5,13,'#edf6fa');p.text(km+' km',566+px-35,y+5,13,'#edf6fa');
}

