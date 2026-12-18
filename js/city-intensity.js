/* Camada "cidades pintadas pela intensidade" sobre o mapa existente.
   Só desenha quando há grade MMI publicada (USGS ShakeMap via
   RuptureShaking); sem grade, nada aparece. É estimativa do modelo,
   não medição em cada cidade — a legenda diz isso na tela. */
(function(){
 'use strict';
 const SOURCE='city-intensity',POINTS='city-intensity-points',LABELS='city-intensity-labels';
 let generation=0,visible=true,legend=null,currentId=null;
 function ensureLayers(){
  if(typeof map==='undefined'||!map)return false;
  if(!map.getSource(SOURCE))map.addSource(SOURCE,{type:'geojson',data:{type:'FeatureCollection',features:[]}});
  if(!map.getLayer(POINTS))map.addLayer({id:POINTS,type:'circle',source:SOURCE,
   layout:{visibility:visible?'visible':'none'},
   paint:{'circle-color':['get','color'],
    'circle-radius':['interpolate',['linear'],['zoom'],2,3,6,5,10,8],
    'circle-stroke-color':'#ffffff','circle-stroke-width':1.2,'circle-opacity':.95}});
  if(!map.getLayer(LABELS))map.addLayer({id:LABELS,type:'symbol',source:SOURCE,
   layout:{visibility:visible?'visible':'none','text-field':['get','label'],
    'text-size':12,'text-anchor':'left','text-offset':[0.7,0],
    'text-allow-overlap':false,'symbol-sort-key':['get','sortKey']},
   paint:{'text-color':'#ffffff','text-halo-color':'rgba(0,0,0,.85)','text-halo-width':1.6}});
  return true;
 }
 function showLegend(count){
  hideLegend();
  const host=document.getElementById('mapWrap')||document.body;
  legend=document.createElement('div');
  legend.className='city-intensity-legend';
  legend.setAttribute('role','note');
  const gradient=[2,3,4,5,6,7].map(m=>window.CityIntensityModel.color(m)).join(',');
  legend.innerHTML='<strong>Cidades por intensidade estimada</strong>'+
   '<span class="city-intensity-bar" style="background:linear-gradient(90deg,'+gradient+')"></span>'+
   '<span class="city-intensity-scale"><span>MMI 2</span><span>7+</span></span>'+
   '<small>'+count+' cidades · estimativa do modelo USGS ShakeMap, não medição em cada cidade</small>';
  host.append(legend);
 }
 function hideLegend(){legend?.remove();legend=null;}
 function clear(){
  generation++;currentId=null;hideLegend();
  try{if(typeof map!=='undefined'&&map?.getSource(SOURCE))map.getSource(SOURCE).setData({type:'FeatureCollection',features:[]});}catch(e){}
 }
 // context: mesmo objeto do SeismicImpact.start ({id,lng,lat,mag,shaking}).
 async function show(context){
  const grid=context?.shaking?.grid;
  if(!grid||!window.RuptureShakingModel?.valid(grid)||context.demo){clear();return 0;}
  const token=++generation;currentId=context.id;
  if(typeof fetchLugaresPopulosos!=='function'){clear();return 0;}
  let places=null;
  try{places=await fetchLugaresPopulosos();}catch(e){places=null;}
  if(token!==generation||currentId!==context.id)return 0;
  if(!places?.length){clear();return 0;}
  // Pré-filtro pela caixa da grade evita amostrar o catálogo inteiro.
  const near=places.filter(p=>p.lat>=grid.y0&&p.lat<=grid.y1&&
   Math.abs(((p.lng-grid.x0)%360+540)%360-180)<=Math.max(1,grid.x1-grid.x0));
  const {cities,labels}=window.CityIntensityModel.selectCities(near,
   (lng,lat)=>window.RuptureShakingModel.sample(grid,lng,lat));
  if(token!==generation||currentId!==context.id)return 0;
  if(!cities.length){clear();return 0;}
  if(!ensureLayers())return 0;
  map.getSource(SOURCE).setData(window.CityIntensityModel.featureCollection(cities,labels));
  showLegend(cities.length);
  window.__mgCityIntensityState={id:context.id,cities:cities.length,labels:labels.length,
   maxMmi:Math.max(...cities.map(c=>c.mmi)),estimated:true,source:'USGS ShakeMap'};
  return cities.length;
 }
 function setVisible(value){
  visible=!!value;
  try{for(const id of [POINTS,LABELS])if(typeof map!=='undefined'&&map?.getLayer(id))map.setLayoutProperty(id,'visibility',visible?'visible':'none');}catch(e){}
  if(legend)legend.style.display=visible?'':'none';
 }
 window.CityIntensity={show,clear,setVisible,
  state:()=>window.__mgCityIntensityState||null};
})();
