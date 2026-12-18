// Uses the same named-region matching and explicit authority radius as shared images.
import {bulletinModel,coastalMap} from './tsunami-bulletin.mjs';
import references from './tv-coastal-references.mjs';
export function tvCoastalMap(bulletin){
 const map=coastalMap(bulletinModel([bulletin]),references);
 if(!map.frame)return null;
 const all=map.lines;
 // Prioritize coasts nearest the epicenter (window center when the
 // origin is unknown) instead of merely the longest polylines, and
 // keep enough points that decimation does not crush the shoreline
 // shape inside the now-bounded window.
 const anchor=map.origin||[(map.frame.minLon+map.frame.maxLon)/2,(map.frame.minLat+map.frame.maxLat)/2];
 const near=l=>Math.min(...l.points.map(p=>{const lon=p[0]+360*Math.round((anchor[0]-p[0])/360);return (lon-anchor[0])**2+(p[1]-anchor[1])**2;}));
 const selected=all.slice().sort((a,b)=>near(a)-near(b)).slice(0,80);
 const total=selected.reduce((n,l)=>n+l.points.length,0),budget=720;
 const lines=selected.map(l=>{
  const count=total<=budget?l.points.length:Math.min(l.points.length,Math.max(Math.min(4,l.points.length),Math.floor(budget*l.points.length/Math.max(1,total))));
  return {color:l.color,points:Array.from({length:count},(_,i)=>l.points[Math.round(i*(l.points.length-1)/(count-1))].map(n=>Math.round(n*1000)/1000))};
 });
 return {frame:map.frame,origin:map.origin,lines,cropped:!!map.cropped,partial:map.unmapped.length>0||all.length>selected.length||!!map.cropped,reference:true};
}
