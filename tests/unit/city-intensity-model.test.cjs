const {test}=require('node:test'),assert=require('node:assert/strict');
const M=require('../../js/city-intensity-model.js');
const R=require('../../js/rupture-shaking-model.js');
// Grade sintética: MMI cai do centro (6) para as bordas (1).
const grid={x0:0,x1:4,nx:5,y0:0,y1:4,ny:5,values:[
 1,1.5,2,1.5,1,
 1.5,3,4,3,1.5,
 2,4,6,4,2,
 1.5,3,4,3,1.5,
 1,1.5,2,1.5,1]};
const places=[
 {nome:'Epicentro',lat:2,lng:2,pop:5000},
 {nome:'Perto',lat:2,lng:3,pop:900000},
 {nome:'Longe',lat:0,lng:2,pop:2000000},
 {nome:'Fora da grade',lat:10,lng:10,pop:9000000},
 {nome:'Fraca demais',lat:0,lng:0,pop:9000000},
 {nome:'',lat:2,lng:2,pop:1},
 {nome:'Sem coordenada',lat:NaN,lng:2,pop:1}];
test('amostra a grade publicada e só pinta cidade dentro dela com MMI >= 2',()=>{
 assert.equal(R.valid(grid),true);
 const {cities}=M.selectCities(places,(lng,lat)=>R.sample(grid,lng,lat));
 assert.deepEqual(cities.map(c=>c.nome).sort(),['Epicentro','Longe','Perto']);
 assert.equal(cities.find(c=>c.nome==='Epicentro').mmi,6);
 assert.equal(cities.find(c=>c.nome==='Perto').mmi,4);
 assert.equal(cities.find(c=>c.nome==='Longe').mmi,2);
});
test('sem grade (sample null) nenhuma cidade é pintada',()=>{
 const {cities,labels}=M.selectCities(places,()=>null);
 assert.equal(cities.length,0);assert.equal(labels.length,0);
 assert.equal(M.selectCities(null,()=>5).cities.length,0);
});
test('cor segue o gradiente azul -> verde -> amarelo -> laranja -> vermelho',()=>{
 assert.equal(M.color(2),'rgb(37,99,235)');
 assert.equal(M.color(3),'rgb(34,197,94)');
 assert.equal(M.color(4),'rgb(234,179,8)');
 assert.equal(M.color(5),'rgb(249,115,22)');
 assert.equal(M.color(6),'rgb(220,38,38)');
 assert.equal(M.color(9),M.color(7)); // satura no topo
 assert.equal(M.color(0),M.color(2)); // satura na base
});
test('seleção prioriza intensidade e população; rótulo só nas relevantes',()=>{
 const many=Array.from({length:100},(_,i)=>({nome:'Cidade '+i,lat:2,lng:2,pop:1000+i}));
 const {cities,labels}=M.selectCities(many,()=>5,{maxLabels:10});
 assert.equal(cities.length,100);assert.equal(labels.length,10);
 assert.equal(labels[0].nome,'Cidade 99'); // maior população no empate de MMI
 const fc=M.featureCollection(cities,labels);
 assert.equal(fc.features.filter(f=>f.properties.label).length,10);
 assert.match(fc.features.find(f=>f.properties.label).properties.label,/Cidade 99 {2}5,0/);
 assert.ok(fc.features.every(f=>f.properties.color.startsWith('rgb(')));
});
