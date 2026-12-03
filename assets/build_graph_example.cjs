const fs=require('node:fs');
const C=require('../src/main/resources/editor/core.js');
const d=C.create('boss',[]);d.id='crystal_guard_graph';d.event['display-name']='Страж кристального сундука';C.ensureStageIds(d);
const profile=(name,visual,material,amount,chance)=>({name,visual,...(visual==='MODEL'?{model:'fantasy_chest'}:{}),'roll-mode':'CHANCE',rolls:2,table:[{material,amount,chance,weight:1},{material:'BREAD',amount:2,chance:100,weight:1}],rewards:{money:0,commands:[]}});
d['chest-types']={common:profile('Обычный','VANILLA','IRON_INGOT',2,50),rare:profile('Редкий','MODEL','DIAMOND',1,25),legendary:profile('Легендарный','MODEL','DIAMOND',3,50)};
d.boss.types={rare:9,legendary:1};d.boss.table=[];d.boss['location-mode']='DEATH';
d.event.graph={enabled:true,nodes:[
 {id:'start',type:'START',x:40,y:140},
 {id:'parallel',type:'PARALLEL',x:330,y:140},
 {id:'boss',type:'GOAL',stage:d.event['quest-chain'][0]['graph-id'],x:620,y:40,'timeout-seconds':240},
 {id:'wait',type:'DELAY',seconds:10,x:620,y:260},
 {id:'merge',type:'MERGE',join:'ALL',x:910,y:140},
 {id:'success',type:'SUCCESS',message:'&aСтраж повержен. Открой его сундук!',x:1200,y:140},
 {id:'failure',type:'FAILURE',message:'&cСтраж оказался слишком силён.',x:910,y:420}
],edges:[{from:'start',to:'parallel',port:'next'},{from:'parallel',to:'boss',port:'next'},{from:'parallel',to:'wait',port:'next'},{from:'boss',to:'merge',port:'next'},{from:'boss',to:'failure',port:'timeout'},{from:'wait',to:'merge',port:'next'},{from:'merge',to:'success',port:'next'}]};
fs.writeFileSync('src/main/resources/examples/chest-types-graph.json',JSON.stringify(C.bundle([d]),null,2)+'\n');
