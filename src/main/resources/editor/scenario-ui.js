(function(root){
  "use strict";
  const focus=new WeakMap();
  function render(ctx) {
    const {d,C,node,button,section,changed,refresh,notify,editNode}=ctx,graph=C.ensureScenario(d);
    const box=section("Сценарий события",[]);if(!graph)return box;
    const order=C.orderedScenario(d),mode=d._editorMode||(order?"simple":"graph");
    const nav=node("div",{class:"scenario-mode","aria-label":"Вид одного сценария"});
    for(const [key,label] of [["simple","Простая настройка"],["graph","Схема связей"]]){const b=button(label,()=>{d._editorMode=key;changed();refresh();});b.setAttribute("aria-pressed",String(key===mode));nav.append(b);}
    if(ctx.openSettings)nav.append(button("Основное и участие",ctx.openSettings));
    const transfer=node("div",{class:"scenario-transfer","aria-label":"Импорт и экспорт сценария"});
    if(ctx.importScenario)transfer.append(button("Импорт JSON",ctx.importScenario));
    if(ctx.saveScenario)transfer.append(button("Сохранить проект JSON",ctx.saveScenario));
    if(ctx.exportScenario)transfer.append(button("Экспорт для сервера",ctx.exportScenario));
    box.append(transfer,node("p",{class:"help",text:"Импорт загружает событие целиком: основные настройки, схему, мобов и награды. При совпадении ID можно выбрать копию или замену. Проект сохраняется даже незавершённым; экспорт для сервера проверяет настройки. Файлы не запускают событие."}));

    box.append(nav,node("p",{class:"help",text:"Оба вида редактируют один сценарий. Добавь задание, паузу или награду; условия и предметы настраиваются внутри шага. Изменения пока хранятся в заготовке."}));
    box.append(node("details",{},[node("summary",{text:"Пробное прохождение без настоящих наград"}),root.RiftSimulation.render(ctx)]));
    if(mode==="graph") {box.append(root.RiftGraphEditor.render({...ctx,editNode}));return box;}
    if(!order) {
      box.append(node("p",{class:"stage-rule",text:"У этого сценария есть развилки или параллельные ветки. Они сохранены. Для их редактирования открой схему связей."}),button("Открыть сложную схему",()=>{d._editorMode="graph";changed();refresh();},"primary"));return box;
    }
    const steps=order.filter(n=>!["START","SUCCESS"].includes(n.type));
    if(!steps.length)box.append(node("p",{class:"empty-step",text:"Пока нет шагов. Например: добыть 10 алмазной руды → получить личный редкий сундук."}));
    steps.forEach((n,index)=>{
      const card=node("section",{class:"scenario-step stage","data-step":n.id,"aria-label":"Шаг "+(index+1)}),bar=node("div",{class:"stage-head"});
      bar.append(node("span",{class:"step-index",text:index+1}),node("strong",{text:C.GRAPH_TYPES[n.type]}));
      bar.append(button("↑ Выше",()=>{C.moveScenarioStep(d,n.id,-1);changed();refresh();}),button("↓ Ниже",()=>{C.moveScenarioStep(d,n.id,1);changed();refresh();}),button("Копировать шаг",()=>{try{C.duplicateScenarioStep(d,n.id);changed();refresh();}catch(e){notify(e.message);}}),button("Удалить шаг",()=>{C.removeScenarioStep(d,n.id);changed();refresh();},"danger"));
      const selected=focus.get(d)||steps[0]?.id;
      const open=button(selected===n.id?"Свернуть настройки":"Настроить",()=>{focus.set(d,selected===n.id?"none":n.id);refresh();});open.setAttribute("aria-expanded",String(selected===n.id));bar.append(open);
      card.append(bar);
      if(selected===n.id){const body=node("div",{class:"stage-body"});body.append(editNode(n));
        if(n.type==="GOAL") {const actions=node("div",{class:"stage-actions"});
          for(const [type,label,after] of [["SPAWN_MOBS","Мобы в начале этапа",false],["SPAWN_MOBS","Мобы после выполнения",true],["DELAY","Пауза после выполнения",true],["REWARD","Награда за этап",true]])actions.append(button("+ "+label,()=>{try{const action=C.insertScenarioAction(d,n.id,type,after);focus.set(d,action.id);changed();refresh();}catch(e){notify(e.message);}}));
          body.append(node("h4",{text:"Что произойдёт на этом этапе"}),node("p",{class:"help",text:"Вставь появление перед заданием или действие после выполнения. Для натиска выбери пополнение до завершения этого задания. Пауза между действиями задаёт задержку."}),actions);
        }card.append(body);
      }box.append(card);
    });
    let selectedGoal="MINE_BLOCK";const goalPicker=node("div",{class:"scenario-goal-picker"});goalPicker.append(ctx.selectField("Какую задачу добавить",selectedGoal,Object.fromEntries(Object.entries(C.GOALS).filter(([id])=>!["NO_DEATH","COMPLETE_BEFORE"].includes(id))),v=>{selectedGoal=v;}),button("Добавить выбранную задачу",()=>{try{const n=C.appendScenarioStep(d,"GOAL");C.configureTask(d,n,selectedGoal);focus.set(d,n.id);changed();refresh();}catch(e){notify(e.message);}}));box.append(goalPicker);
    const add=node("div",{class:"scenario-add"});for(const [type,label] of [["GOAL","+ Задание"],["SPAWN_MOBS","+ Появление мобов"],["DELAY","+ Пауза"],["REWARD","+ Награда"],["MESSAGE","+ Сообщение"],["WAIT_CONDITION","+ Ожидание условия"],["SET_VARIABLE","+ Переменная"]])add.append(button(label,()=>{try{const n=C.appendScenarioStep(d,type);focus.set(d,n.id);changed();refresh();[...document.querySelectorAll('[data-step]')].find(el=>el.getAttribute('data-step')===n.id)?.scrollIntoView?.({block:'nearest'});}catch(e){notify(e.message);}}));box.append(add);
    box.append(node("section",{class:"scenario-result"},[node("h4",{text:"Успешное завершение"}),editNode(order.at(-1))]));
    box.append(node("p",{class:"help",text:"После последнего шага — успех и итоговая награда события. Награды внутри шагов выдаются в момент прохождения этих шагов."}));
    return box;
  }
  root.RiftScenarioEditor={render};
})(window);
