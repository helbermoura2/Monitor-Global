export function regionBounds(center,radius=3){
 if(!center||!Number.isFinite(center.lon)||!Number.isFinite(center.lat)||center.lon< -75||center.lon> -33||center.lat< -34||center.lat>6)return null;
 if(![3,5].includes(radius))return null;
 const lon=Math.round(center.lon),lat=Math.round(center.lat);
 return [Math.max(-80,lon-radius),Math.max(-36,lat-radius),Math.min(-30,lon+radius),Math.min(7,lat+radius)];
}
export function describeRadar(radar){
 const f=radar?.frames?.at(-1);if(!f||!Number.isFinite(f.time))return null;
 const products=[];
 if(f.products.thumbnail)products.push('Imagem PNG');
 if(f.products.cappi3km)products.push('CAPPI 3 km');
 if(f.products.cappi15l)products.push('CAPPI 15 níveis');
 return {name:radar.radar,owner:radar.owner,time:f.time,products,count:radar.frames.length};
}
