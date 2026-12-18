/* Cidades pintadas pela intensidade: amostragem da grade MMI publicada
   (USGS ShakeMap) nas localidades do catálogo GeoNames. Sem grade
   publicada, nenhuma cidade é pintada — intensidade nunca é inventada. */
(function(root){
 'use strict';
 const MIN_MMI=2, MAX_CITIES=400, MAX_LABELS=60;
 // Gradiente pedido: azul (fraco) -> verde -> amarelo -> laranja -> vermelho.
 const stops=[[2,[37,99,235]],[3,[34,197,94]],[4,[234,179,8]],[5,[249,115,22]],[6,[220,38,38]],[7,[153,27,27]]];
 function color(mmi){
  const m=Math.max(2,Math.min(7,Number(mmi)||2));
  let i=0;while(i<stops.length-2&&m>=stops[i+1][0])i++;
  const a=stops[i],b=stops[i+1],t=Math.max(0,Math.min(1,(m-a[0])/(b[0]-a[0])));
  return 'rgb('+a[1].map((v,j)=>Math.round(v+(b[1][j]-v)*t)).join(',')+')';
 }
 function score(city){return city.mmi*10+Math.log10(Math.max(1,city.pop||1));}
 // places: [{nome,lat,lng,pop}]; sample(lng,lat) -> MMI ou null.
 // Só entram cidades dentro da grade com MMI >= MIN_MMI.
 function selectCities(places,sample,options={}){
  const minMmi=options.minMmi??MIN_MMI,maxCities=options.maxCities??MAX_CITIES,maxLabels=options.maxLabels??MAX_LABELS;
  if(!Array.isArray(places)||typeof sample!=='function')return{cities:[],labels:[]};
  const cities=[];
  for(const p of places){
   if(!p||!p.nome||!Number.isFinite(p.lat)||!Number.isFinite(p.lng))continue;
   const mmi=sample(p.lng,p.lat);
   if(mmi===null||!Number.isFinite(mmi)||mmi<minMmi)continue;
   cities.push({nome:String(p.nome),lat:p.lat,lng:p.lng,pop:p.pop||null,mmi:Math.round(mmi*10)/10});
  }
  cities.sort((a,b)=>score(b)-score(a));
  const kept=cities.slice(0,maxCities);
  return{cities:kept,labels:kept.slice(0,maxLabels)};
 }
 function featureCollection(cities,labelNames){
  const labeled=new Set((labelNames||[]).map(c=>c.nome+'|'+c.lat+'|'+c.lng));
  return{type:'FeatureCollection',features:(cities||[]).map(c=>({
   type:'Feature',
   properties:{nome:c.nome,mmi:c.mmi,pop:c.pop,color:color(c.mmi),
    label:labeled.has(c.nome+'|'+c.lat+'|'+c.lng)?c.nome+'  '+c.mmi.toFixed(1).replace('.',','):'',
    sortKey:-score(c)},
   geometry:{type:'Point',coordinates:[c.lng,c.lat]}}))};
 }
 root.CityIntensityModel={color,selectCities,featureCollection,score,MIN_MMI};
 if(typeof module!=='undefined'&&module.exports)module.exports=root.CityIntensityModel;
})(globalThis);
