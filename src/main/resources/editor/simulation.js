(function(root){
  "use strict";
  function predicate(r,facts,variables,seconds,duration,random){
    if(r.operator==="ALL")return r.rules.every(c=>predicate(c,facts,variables,seconds,duration,random));
    if(r.operator==="ANY")return r.rules.some(c=>predicate(c,facts,variables,seconds,duration,random));
    if(r.operator==="NOT")return !predicate(r.rules[0],facts,variables,seconds,duration,random);
    if(r.fact==="chance")return r.value>=100||r.value>0&&random()*100<r.value;
    const a=r.fact==="variable"?variables[r.key]:r.fact==="permission"?facts["permission:"+r.key]:r.fact==="elapsed"?seconds:r.fact==="remaining"?Math.max(0,duration-seconds):facts[r.fact],b=r.value;
    if(r.compare==="EXISTS")return a!=null;if(a==null)return false;
    switch(r.compare||"EQ"){case "EQ":return a===b;case "NE":return a!==b;case "GT":return typeof a==="number"&&a>b;case "GTE":return typeof a==="number"&&a>=b;case "LT":return typeof a==="number"&&a<b;case "LTE":return typeof a==="number"&&a<=b;case "IN":return b.includes(a);case "CONTAINS":return (typeof a==="string"||Array.isArray(a))&&a.includes(b);default:return false;}
  }
  class Simulation {
    constructor(d,C){const errors=C.validateGraph(d);if(errors.length)throw Error(errors.join("\n"));this.graph=C.clone(d.event.graph);this.duration=d.event["duration-seconds"]||600;this.active=new Map();this.done=new Set();this.arrivals=new Set();this.goals=new Set();this.variables=Object.assign(Object.create(null),this.graph.variables||{});this.facts={score:0,participants:1,health:20,level:0,world:"world"};this.seconds=0;this.result=null;this.trace=[];this.seed=1;this.C=C;this.enter(this.graph.nodes.find(n=>n.type==="START").id);this.advance();}
    random(){this.seed=(Math.imul(this.seed,1664525)+1013904223)>>>0;return this.seed/4294967296;}
    record(text){if(this.trace.length<512)this.trace.push(this.seconds+" с · "+text);}
    enter(id){if(this.result!=null||this.done.has(id)||this.active.has(id))return;const n=this.graph.nodes.find(n=>n.id===id);if(this.C.graphJoin(n)==="ALL"&&this.graph.edges.some(e=>e.to===id&&!this.arrivals.has(JSON.stringify(e))))return;this.active.set(id,this.seconds);this.record("Вход "+id+" · "+n.type);}
    advance(){if(this.result!=null)return;const checked=new Map();for(let budget=0;budget<=this.graph.nodes.length&&this.result==null;budget++){let changed=false;for(const [id,since] of [...this.active]){if(this.result!=null)break;if(!this.active.has(id))continue;const n=this.graph.nodes.find(n=>n.id===id);let port="next";
      if(n.type==="GOAL"){if(n["timeout-seconds"]>0&&this.seconds-since>=n["timeout-seconds"])port="timeout";else if(!this.goals.has(id))continue;}
      else if(n.type==="DELAY"&&this.seconds-since<(n.seconds??5))continue;
      else if(["CONDITION","WAIT_CONDITION"].includes(n.type)){if(!checked.has(id))checked.set(id,predicate(n.conditions||this.C.legacyCondition(n),this.facts,this.variables,this.seconds,this.duration,()=>this.random()));const yes=checked.get(id);if(n.type==="CONDITION")port=yes?"yes":"no";else if(!yes){if(n["timeout-seconds"]>0&&this.seconds-since>=n["timeout-seconds"])port="timeout";else continue;}}
      else if(n.type==="MERGE"&&(n.join||"ALL")==="ALL"&&this.graph.edges.some(e=>e.to===id&&!this.arrivals.has(JSON.stringify(e))))continue;
      else if(n.type==="SET_VARIABLE"){const key=n["variable-key"],op=n["variable-operation"]||"SET";if(op==="REMOVE")delete this.variables[key];else{if(!Object.hasOwn(this.variables,key)&&Object.keys(this.variables).length>=64){this.fail("Достигнут лимит переменных");break;}const value=op==="ADD"?(this.variables[key]??0)+(n["variable-value"]??0):n["variable-value"]??0;if(op==="ADD"&&(!Number.isFinite(value)||Math.abs(value)>1e12)){this.fail("Переполнение или нечисловая переменная");break;}this.variables[key]=value;}}
      else if(n.type==="SPAWN_MOBS")this.record("Пробное появление: "+n["mob-group"]+" × "+n.count+" · "+(n["spawn-mode"]||"ONCE")+". Настоящие мобы не создаются.");
      else if(n.type==="REWARD")this.record("Пробная награда "+id+" · "+(n.reward.delivery||"INVENTORY")+". Реальной выдачи нет.");
      else if(["SUCCESS","FAILURE"].includes(n.type)){this.result=n.type==="SUCCESS";this.active.clear();this.record(this.result?"Успех. Итоговая награда только показана.":"Провал.");break;}
      this.active.delete(id);this.done.add(id);changed=true;for(const e of this.graph.edges)if(e.from===id&&(e.port||"next")===port){this.arrivals.add(JSON.stringify(e));this.enter(e.to);}
    }if(!changed)break;}}
    fail(message){this.record("Ошибка: "+message);this.result=false;this.active.clear();}
    tick(seconds){if(!Number.isInteger(seconds)||seconds<0||seconds>604800)throw Error("Перемотка: 0–604800 секунд");for(let i=0;i<seconds&&this.result==null;i++){this.seconds++;if(this.seconds>=this.duration){this.fail("Общее время события истекло. Наград в пробе нет.");break;}this.advance();}}
    complete(){for(const id of this.active.keys())if(this.graph.nodes.find(n=>n.id===id).type==="GOAL")this.goals.add(id);this.advance();}
  }
  const states=new WeakMap();
  function render(ctx){const {d,C,node,button,field,section,notify}=ctx,signature=JSON.stringify({graph:d.event.graph,duration:d.event["duration-seconds"]});let state=states.get(d);if(state?.signature!==signature){state=null;states.delete(d);}const box=section("Пробное прохождение",[]),body=node("div",{});box.append(node("p",{class:"help",text:"Проверка логики без запуска события, спавна мобов и настоящих наград. Задания отмечаются выполненными кнопкой; реальную добычу и интеграции проверяют на тестовом сервере."}));
    const redraw=()=>{body.replaceChildren();if(!state)return;const sim=state.sim;body.append(node("p",{role:"status",text:sim.result==null?"Ждём: "+[...sim.active.keys()].join(", "):sim.result?"Сценарий завершён успешно":"Сценарий завершён неудачно"}));for(const [key,label] of [["score","Пробные очки"],["participants","Пробное число участников"],["health","Пробное здоровье"],["level","Пробный уровень"]])body.append(field(label,sim.facts[key],v=>{sim.facts[key]=v;sim.advance();redraw();},{type:"number",min:0,max:1e9}));body.append(field("Пробный мир",sim.facts.world,v=>{sim.facts.world=v;sim.advance();redraw();}));body.append(button("Выполнить активные задания",()=>{sim.complete();redraw();}),button("+ 10 секунд",()=>{sim.tick(10);redraw();}),button("+ 60 секунд",()=>{sim.tick(60);redraw();}),node("pre",{class:"simulation-trace",text:sim.trace.join("\n")}),node("pre",{text:JSON.stringify(sim.variables,null,2)}));};
    box.append(button(state?"Начать пробу заново":"Начать пробное прохождение",()=>{try{state={signature,sim:new Simulation(d,C)};states.set(d,state);redraw();}catch(e){notify(e.message);}}),body);redraw();return box;}
  root.RiftSimulation={Simulation,predicate,render};if(typeof module!=="undefined")module.exports=root.RiftSimulation;
})(typeof window!=="undefined"?window:globalThis);
