(function () {
  "use strict";
  const C = window.RiftEditor, KEY = "voidrift:editor:v1";
  const $ = id => document.getElementById(id);
  if (window.RiftConnection?.available) $("mode-state").textContent = "Сеанс подключения к серверу. Прямая отправка черновиков доступна до истечения ссылки.";
  let drafts = [], selected = "", serial = 0, pendingImport = null, activeStep = 0;
  try { const saved = localStorage.getItem(KEY); if (saved) drafts = C.parse(saved); } catch (error) { notify("Не удалось прочитать сохранение браузера. Можно открыть ранее скачанный файл."); }
  if (!drafts.length) drafts.push(C.create("blank", []));
  try { selected = decodeURIComponent(location.hash.slice(1)); } catch (error) { selected = ""; }
  if (!drafts.some(d => d.id === selected)) selected = drafts[0].id;
  function node(tag, attrs, children) {
    const n = document.createElement(tag);
    Object.entries(attrs || {}).forEach(([key, value]) => { if (key === "class") n.className = value; else if (key === "text") n.textContent = value; else if (key.startsWith("on")) n.addEventListener(key.slice(2), value); else if (value !== false && value != null) n.setAttribute(key, value === true ? "" : value); });
    (Array.isArray(children) ? children : [children]).forEach(child => { if (child != null) n.append(child instanceof Node ? child : document.createTextNode(String(child))); });
    return n;
  }
  function button(text, fn, cls) { return node("button", { type: "button", text, onclick: fn, class: cls || "" }); }
  function current() { return drafts.find(d => d.id === selected); }
  function notify(text, undo) {
    const box = $("notice"); if (!box) return;
    box.replaceChildren(node("span", { text }));
    if (undo) box.append(button("Отменить", () => { undo(); box.hidden = true; }));
    box.append(button("Закрыть", () => { box.hidden = true; }));
    box.hidden = false;
  }
  function persist() {
    try { localStorage.setItem(KEY, JSON.stringify(C.archive(drafts))); $("save-state").textContent = "Сохранено в этом браузере"; }
    catch (error) { $("save-state").textContent = "Сохранение недоступно — скачай файл"; }
  }
  const edits=new WeakMap();
  function historySnapshot(d){const copy=C.clone(d);delete copy._editorMode;delete copy._versions;return JSON.stringify(copy);}
  function editState(d){let state=edits.get(d);if(!state){state={shadow:historySnapshot(d),undo:[],redo:[]};edits.set(d,state);}return state;}
  function changed() {const d=current();if(d){const state=editState(d),value=historySnapshot(d);if(state.shadow!==value){state.undo.push(state.shadow);if(state.undo.length>40)state.undo.shift();state.redo=[];state.shadow=value;}}persist(); renderList(); renderPlan(); renderValidation();if(d)for(const b of document.querySelectorAll("[data-history]"))b.disabled=!editState(d)[b.getAttribute("data-history")].length;}
  function restoreEdit(d,direction){const state=editState(d),source=direction==="undo"?state.undo:state.redo,target=direction==="undo"?state.redo:state.undo;if(!source.length)return;target.push(historySnapshot(d));const mode=d._editorMode,versions=d._versions;const restored=JSON.parse(source.pop());for(const key of Object.keys(d))delete d[key];Object.assign(d,restored);d._editorMode=mode;if(versions)d._versions=versions;selected=d.id;state.shadow=historySnapshot(d);persist();render();}
  function versionControls(d){const box=node("details",{class:"version-history"}),body=node("div",{});box.append(node("summary",{text:"Версии настройки и отмена изменений"}));box.append(button("Отменить правку",()=>restoreEdit(d,"undo")),button("Вернуть правку",()=>restoreEdit(d,"redo")),button("Сохранить версию",()=>{const snapshot=C.clone(d);delete snapshot._versions;d._versions||=[];d._versions.push({time:Date.now(),draft:snapshot});if(d._versions.length>20)d._versions.shift();changed();renderEditor();}));
    for(const [index,version] of (d._versions||[]).entries())body.append(button("Восстановить версию "+(index+1)+" · "+new Date(version.time).toLocaleString("ru-RU"),()=>{const versions=d._versions,restored=C.clone(version.draft);for(const key of Object.keys(d))delete d[key];Object.assign(d,restored,{_versions:versions});selected=d.id;changed();render();}));box.append(body,node("p",{class:"help",text:"До 20 сохранённых версий внутри файла библиотеки. Восстановление меняет заготовку; сервер обновляется только после импорта и установки."}));return box;}

  function select(id) { selected = id; history.replaceState(null, "", "#" + encodeURIComponent(id)); render(); }
  function field(label, value, fn, options) {
    options = options || {}; const id = "f" + ++serial, helpId = id + "-help";
    const wrap = node("div", { class: "field" + (options.wide ? " span" : "") });
    const input = node(options.textarea ? "textarea" : "input", { id, type: options.type || "text", autocomplete: "off", "aria-describedby": helpId });
    input.value = value == null ? "" : String(value);
    if(options.placeholder)input.placeholder=options.placeholder;
    if (options.type === "number") { input.min = options.min == null ? 0 : options.min; input.step = options.step || 1; if (options.max) input.max = options.max; }
    input.addEventListener("change", () => { const result = options.type === "number" ? (input.value.trim() ? Number(input.value) : NaN) : input.value; fn(result, input); changed(); });
    wrap.append(node("label", { for: id, text: label }), input, node("span", { id: helpId, class: "help", text: options.help || "" })); return wrap;
  }
  function selectField(label, value, options, fn) {
    const id = "f" + ++serial, wrap = node("div", { class: "field" }), input = node("select", { id });
    Object.entries(options).forEach(([key, text]) => input.append(node("option", { value: key, text })));
    if (!(value in options)) input.append(node("option", { value, text: value }));
    input.value = value;
    input.addEventListener("change", () => { fn(input.value); changed(); });
    wrap.append(node("label", { for: id, text: label }), input); return wrap;
  }
  function choices(label, value, options, fn) {
    const name = "choice" + ++serial, group = node("fieldset", { class: "choice-group" }, node("legend", { text: label }));
    Object.entries(options).forEach(([key, text]) => { const input = node("input", { type: "radio", name, value: key }); input.checked = value === key; input.addEventListener("change", () => { if (input.checked) { fn(key); changed(); } }); group.append(node("label", {}, [input, text])); }); return group;
  }
  function section(title, content) { return node("section", { class: "section" }, [node("h3", { text: title }), ...content]); }
  function applySteps(container) {
    const labels = ["Идея события", "Этапы события", "Место проведения", "Мобы и боссы", "Награды и сундуки", "Условия запуска", "Проверка и сохранение"];
    const order=[0,2,1,3,4,5,6], position=order.indexOf(activeStep);
    const descriptions=["Дай событию имя, выбери правила участия и общий замысел.","Построй последовательность: что появляется, что нужно сделать и что произойдёт дальше.","Выбери обычный мир или отдельную локацию. Координаты отметишь позже в Minecraft.","Создай группы существ и их точки. Когда они появляются — укажи в этапах события.","Настрой способы выдачи, типы сундуков, блоки SopCustomBlocks и содержимое каждого типа.","Реши, кто и когда запускает событие: вручную, по расписанию или случайно.","Проверь результат и скачай файл. Мастер в Minecraft поможет расставить оставшиеся точки."];
    const sections = [...container.children].filter(el => !el.classList.contains("editor-head") && el.id !== "validation");
    const nav = node("nav", { class: "step-nav", "aria-label": "Шаги настройки" });
    const mapping = {"Сценарий события":1,"Головоломки с ответами":1,"Основное":0,"Оформление и объявления":0,"Очки и дополнительные действия":1,"Награды за участие и рейтинг":4,"Условия участия":0,"Дополнительные действия":1,"Правила войны островов":0,"Арена и порталы":2,"Мобы и боссы":3,"Лимиты и пополнение мобов":3,"Каталог типов сундуков":4,"Сундуки с подсказками":4,"Добыча из сундука":4,"Сундуки на арене":4,"Награда за босса":4,"Завершение и награды":4,"Запуск":5};
    order.forEach((index, number) => { const text=labels[index]; const b = button((number + 1) + ". " + text, () => { activeStep = index; renderEditor(); $("step-heading")?.focus(); }); b.setAttribute("aria-current", index === activeStep ? "step" : "false"); nav.append(b); });
    const heading = node("h3", { text: labels[activeStep], id: "step-heading", tabindex: "-1", class: "step-title" });
    container.insertBefore(nav, sections[0]);
    const intro=node("header",{class:"wizard-intro"},[node("span",{class:"section-caption",text:"ШАГ "+(position+1)+" ИЗ 7"}),heading,node("p",{text:descriptions[activeStep]})]);
    container.insertBefore(intro, sections[0]);
    const progress=node("progress",{max:7,value:position+1,"aria-label":"Шаг настройки"});intro.append(progress);
    for (const el of sections) {
      const title = el.querySelector("h3")?.textContent;
      const step = el.tagName === "DETAILS" || el.classList.contains("editor-foot") ? 6 : mapping[title] ?? 1;
      el.hidden = step !== activeStep;
    }
    if (activeStep === 3 && current().event.scope === "GLOBAL") container.append(node("p", { text: "В общем событии учитываются обычные мобы мира. Их тип задаётся в цели «Победить мобов». Спавны и боссы на арене здесь не используются." }));
    if(activeStep===3&&current().event.type==="ISLAND_WAR")container.append(node("p",{text:"В войне островов участвуют игроки и их острова. Спавн мобов здесь не настраивается."}));
    if(activeStep===3&&current().event.scope==="UNSET")container.append(node("p",{text:"Сначала выбери место проведения на вкладке «Основное». Затем появятся подходящие настройки мобов."}));
    if (activeStep === 6) {
      container.append(node("p", { class: "review-note", text: "Скачай файл и загрузи его через панель хостинга в plugins/VoidRift/imports. В игре выполни /riftadmin import имя-файла.json, затем открой /riftadmin → Черновики с сайта. Мастер поможет отметить точки и установить событие. Порты и отдельный хостинг редактора не нужны." }));
      if (window.RiftConnection?.available) container.append(button("Отправить выбранный черновик на сервер", () => $("server-choice").showModal(), "primary"));
    }
    document.body.classList.toggle("guided-layout", !(activeStep===1 && container.querySelector(".graph-editor")));
    const controls = node("div", { class: "step-controls" });
    if (position > 0) controls.append(button("← Назад", () => { activeStep=order[position-1]; renderEditor(); $("step-heading")?.focus(); }));
    if (position < 6) controls.append(button("Далее: " + labels[order[position+1]] + " →", () => { activeStep=order[position+1]; renderEditor(); $("step-heading")?.focus(); }, "primary"));
    container.append(controls);
  }
  function renderList() {
    $("draft-list").replaceChildren(...drafts.map(d => {
      const errors = C.validate(d), b = button("", () => select(d.id), "draft-entry"); b.setAttribute("aria-current", String(d.id === selected));
      b.append(node("strong", { text: d.event["display-name"] || "Без названия" }), node("small", { text: d.id }), node("span", { class: "badge", text: d.event.scope==="UNSET"?"ВЫБЕРИ МЕСТО":errors.length ? "ЕСТЬ ОШИБКИ" : d.event.scope === "GLOBAL" ? "ОБЩЕЕ СОБЫТИЕ" : "НА АРЕНЕ" })); return b;
    }));
  }
  function renderValidation() {
    const d = current(); if (!d || !$("validation")) return;
    const errors = C.validate(d), box = $("validation"); const wasOpen=box.querySelector("details")?.open;box.replaceChildren(); box.hidden = !errors.length;
    if (errors.length) box.append(node("details",{open:!!wasOpen},[node("summary",{text:"До установки: "+errors.length+" пунктов для проверки"}),node("ul",{},errors.map(text=>node("li",{text})))]));
    $("summary").textContent = d.event.type==="ISLAND_WAR"?"Победа по правилам войны островов · отдельная арена не нужна":d.event["quest-chain"].length + " этапов · " + C.requirements(d).length + " точек для привязки · " + (errors.length ? "есть ошибки" : "правила заполнены");
    if ($("json-preview")) $("json-preview").textContent = JSON.stringify({ format: "voidrift-drafts", version: C.bundleVersion([d]), drafts: [d] }, null, 2);
    document.querySelectorAll(".stage-rule[data-stage]").forEach(box=>{const stage=d.event["quest-chain"][Number(box.getAttribute("data-stage"))];if(stage)box.textContent=C.stageRule(stage);});
  }
  function renderPlan() {
    const d = current(), box = $("plan-content"); box.replaceChildren(); if (!d) return;
    const preview=$("event-preview");
    if(preview){const sequence=C.orderedScenario(d);preview.replaceChildren(node("h3",{text:"Получится событие"}),node("strong",{text:d.event["display-name"]||"Без названия"}),node("p",{text:d.event.scope==="GLOBAL"?"В обычных мирах сервера":d.event.scope==="UNSET"?"Место ещё не выбрано":"В отдельной локации"}),node("ol",{},(sequence||[]).filter(n=>!["START","SUCCESS"].includes(n.type)).map(n=>node("li",{text:n.type==="SPAWN_MOBS"?"Создать "+n.count+" · "+(d.mobs.find(m=>C.mobKey(m)===n["mob-group"])?.["group-name"]||n["mob-group"]||"выбери мобов"):n.type==="GOAL"?(d.event["quest-chain"].find(s=>s["graph-id"]===n.stage)?.message||"Выполнить задание"):n.type==="DELAY"?"Подождать "+(n.seconds??5)+" сек.":C.GRAPH_TYPES[n.type]}))));if(!sequence)preview.append(node("p",{text:"Сценарий с развилками — открой схему связей."}));}
    const points = C.requirements(d);
    box.append(node("p", { class: "muted small", text: d.event.scope==="UNSET"?"Сначала выбери место проведения на первом шаге. После этого появится план настройки.":points.length ? "Сначала сохрани файл. В игре плагин проведёт по этим точкам и сохранит продолжение." : d.event.type==="ISLAND_WAR"?"Нужен подключённый SkyBound. Участники регистрируют свои острова; координаты арены и порталы не нужны.":"Арена и порталы не нужны. Действия будут считаться в выбранных мирах." }));
    if (points.length) box.append(node("ol", { class: "point-list" }, points.map(p => node("li", { text: p.label }))));
    box.append(node("h3", { text: "Как перенести на сервер" }), node("p", { class: "small muted", text: "Редактор работает на твоём компьютере без подключения к серверу. Загрузи скачанный .json через файловую панель хостинга в plugins/VoidRift/imports." }), node("code", { class: "command", text: "/riftadmin import " + d.id + ".json" }), node("p", { class: "small muted", text: "Затем /riftadmin → Черновики с сайта → нужный сценарий. Скачивание и импорт не запускают событие." }));
    if (points.length) box.append(node("code", { class: "command", text: "/riftadmin draft setup " + d.id }), node("code", { class: "command", text: "/riftadmin draft here " + d.id }));
    box.append(node("code", { class: "command", text: "/riftadmin draft publish " + d.id }), node("p", { class: "plan-note", text: "Импорт сохраняет черновик. Публикация устанавливает сценарий выключенным. После проверки его можно включить: /riftadmin event " + d.id + " enable. Повторный импорт с replace сохраняет совместимые привязки по именам точек." }));
  }
  function goalRow(d, s, g, index) {
    const options = Object.fromEntries(Object.entries(C.GOALS).map(([key,label])=>[key,label+(d.event.scope==="GLOBAL"&&!C.GLOBAL_GOALS.includes(key)?" — на арене":"")]));
    if(!(g.type in options)&&C.GOALS[g.type])options[g.type]=C.GOALS[g.type]+" — требует арены";
    const row = node("div", { class: "goal-row" });
    const amountLabel={MINE_BLOCK:"Сколько блоков",KILL_MOBS:"Сколько мобов",KILL_BOSS:"Сколько боссов",KILL_ELITE:"Сколько элитных мобов",SPEED_KILL:"Убить за, секунд",COMPLETE_BEFORE:"Лимит, секунд",SURVIVE_TIME:"Продержаться, секунд",SCORE_TOP:"Место не ниже",PLAYERS_IN_EVENT:"Сколько участников"};
    row.append(selectField("Что сделать", g.type, options, value => { if(d.event.scope==="GLOBAL"&&!C.GLOBAL_GOALS.includes(value)){C.changeScope(d,"ARENA");notify("Эта цель требует арены. Место проведения изменено в текущем сценарии.");}g.type = value;delete g.target;if(!C.ITEM_GOALS.includes(value))delete g["item-condition"];if (["NO_DEATH", "ALL_MOBS_DEAD", "REACH_LOCATION"].includes(value)) g.amount = 1; if(value==="COMPLETE_BEFORE")g.amount=60;if (value === "REACH_LOCATION") g.target = "@point_" + (index + 1); if (value === "CUSTOM") g.target = "signal"; renderEditor(); }), field(amountLabel[g.type]||"Сколько", g.amount, n => { g.amount = n; }, { type: "number", min: 1, max: 2147483647 }));
    let help = "Пусто — любой объект";
    if (g.type === "CUSTOM") help = "Имя сигнала, например key";
    else if (g.type === "REACH_LOCATION") help = "@имя — отметишь точку в игре";
    else if (g.type === "USE_PORTAL") help = "ID портала или exit";
    else if (g.type === "SPEED_KILL") help = "ID босса. Время считается от его появления.";
    else if (g.type === "ENTER_ZONE") help = "Пусто — любая арена этого события; учитывается вход через портал.";
    else if (g.type === "SCORE_TOP") help = "Цель проверяется в конце таймера и должна быть в последнем этапе.";
    else if (g.type === "REVIVE_PLAYER") help = "Нужна внешняя система, вызывающая onRevive. Плагин сам не создаёт нокаут.";
    else if (g.type === "PLAYERS_IN_EVENT") help = "Количество участников, которые должны быть в событии одновременно.";
    else if (["MINE_BLOCK", "PLACE_BLOCK", "COLLECT_ITEM", "COLLECT_FROM_CHEST", "CRAFT_ITEM", "USE_ITEM", "EAT_FOOD"].includes(g.type)) help = "Например IRON_ORE или DIAMOND";
    const kill=["KILL_MOBS","KILL_BOSS","KILL_ELITE","LAST_HIT_BOSS","KILL_STREAK","SPEED_KILL"].includes(g.type);
    const block=["MINE_BLOCK","PLACE_BLOCK"].includes(g.type);
    if(kill||block) {
      const label=block?(g.type==="MINE_BLOCK"?"Какой блок добыть":"Какой блок поставить"):["KILL_BOSS","LAST_HIT_BOSS","SPEED_KILL"].includes(g.type)?"Какого босса победить":"Каких мобов победить";
      const targets={"":block?"Любые блоки":"Любой из подходящих мобов",...(block?C.BLOCK_NAMES:d.event.scope==="GLOBAL"?C.MOB_NAMES:{})};
      if(kill&&C.hasArena(d))d.mobs.filter(m=>(!["KILL_BOSS","LAST_HIT_BOSS","SPEED_KILL"].includes(g.type)||m.boss)&&(g.type!=="KILL_ELITE"||m.provider==="ELITEMOBS")).forEach(m=>{targets[m.id]=(C.MOB_NAMES[m.id]||m.id)+(m.provider&&m.provider!=="VANILLA"?" · "+m.provider:"");});
      if(g.type==="KILL_STREAK")targets.PLAYER="Игроки — для PvP-серии";
      targets._OTHER="Другой ID — указать вручную";
      const target=node("div",{class:"field"});target.append(selectField(label,!g.target?"":g.target in targets?g.target:"_OTHER",targets,value=>{if(value)g.target=value;else delete g.target;renderEditor();}));
      if(g.target&&(!(g.target in targets)||g.target==="_OTHER"))target.append(field(block?"ID блока Minecraft":"ID моба / файл босса",g.target==="_OTHER"?"":g.target,value=>{g.target=value.trim()||"_OTHER";},{placeholder:block?"Например DIAMOND_ORE":"Например ZOMBIE"}));
      if(g.type==="MINE_BLOCK")target.append(node("span",{class:"help",text:"Считаются разрушенные блоки. Количество выпавших предметов — отдельная цель «Подобрать предметы»."}));
      if(kill&&C.hasArena(d)&&!d.mobs.length)target.append(button("Добавить мобов на шаге 4",()=>{activeStep=3;renderEditor();}));
      row.append(target);
    }else if(["COMPLETE_BEFORE","NO_DEATH","SURVIVE_TIME","SCORE_POINTS","SCORE_TOP","TRAVEL_DISTANCE","PLAYERS_IN_EVENT","DEAL_DAMAGE","TAKE_DAMAGE","REACH_WAVE","CLEAR_WAVES","ALL_MOBS_DEAD","REVIVE_PLAYER"].includes(g.type)) {
      const text=g.type==="COMPLETE_BEFORE"?"За это время нужно выполнить основные цели этого этапа. Например: победить 10 зомби за 60 секунд. Добавь цель ниже.":g.type==="NO_DEATH"?"Игрок не должен умереть до выполнения основных целей этапа.":help==="Пусто — любой объект"?"Дополнительный объект для этой цели не нужен.":help;
      row.append(node("p",{class:"goal-explanation",text}));
    }else {
      const labels={COLLECT_ITEM:"Какой предмет подобрать",COLLECT_FROM_CHEST:"Какой предмет забрать из сундука",COLLECT_FROM_MOB:"Какую добычу подобрать",USE_ITEM:"Какой предмет использовать",EAT_FOOD:"Какую еду съесть",CRAFT_ITEM:"Какой предмет скрафтить",ENCHANT_ITEM:"Какой предмет зачаровать",REACH_LOCATION:"Точка назначения",USE_PORTAL:"Какой портал",ENTER_ZONE:"ID арены",CUSTOM:"Имя сигнала"};
      row.append(field(labels[g.type]||"Какой объект",g.target||"",value=>{if(value.trim())g.target=value.trim();else delete g.target;},{help}));
    }
    row.append(button("×", () => { s.objectives.splice(index, 1); changed(); renderEditor(); }, "danger")); row.lastChild.setAttribute("aria-label", "Удалить цель " + (index + 1));
    if(C.ITEM_GOALS.includes(g.type))row.append(itemRequirements(g));
    return row;
  }
  function itemRequirements(goal) {
    const get=()=>goal["item-condition"]||={}, condition=goal["item-condition"]||{};
    const group=node("fieldset",{class:"item-requirements"},node("legend",{text:"Чем выполнить эту цель"}));
    const fields=node("div",{class:"fields"});
    const material=condition.material||"";
    fields.append(selectField("Предмет или инструмент",!material?"":material in C.TOOLS?material:"_OTHER",C.TOOLS,value=>{if(value)get().material=value;else delete get().material;renderEditor();}));
    if(material&&(!(material in C.TOOLS)||material==="_OTHER"))fields.append(field("ID материала предмета",material==="_OTHER"?"":material,value=>{get().material=value.trim().toUpperCase()||"_OTHER";},{placeholder:"Например GOLDEN_AXE",help:"Материал предмета Minecraft. Кастомные предметы того же материала тоже подходят."}));
    const mode=condition.enchantments?.length?"SPECIFIC":condition.enchanted===false?"NONE":condition.enchanted===true?"SOME":"ANY";
    fields.append(selectField("Требования к зачарованиям",mode,{ANY:"Неважно, есть ли зачарования",NONE:"Только без зачарований",SOME:"Должно быть любое зачарование",SPECIFIC:"Нужны определённые зачарования"},value=>{const item=get();if(value==="ANY")delete item.enchanted;else item.enchanted=value!=="NONE";if(value==="SPECIFIC")item.enchantments=[{id:"minecraft:unbreaking",level:1,comparison:"AT_LEAST"}];else {delete item.enchantments;delete item["enchantments-match"];}renderEditor();}));
    group.append(fields);
    if(mode==="SPECIFIC") {
      group.append(choices("Если выбрано несколько зачарований",condition["enchantments-match"]||"ALL",{ALL:"Должны быть все",ANY:"Достаточно хотя бы одного"},value=>{get()["enchantments-match"]=value;}));
      condition.enchantments.forEach((rule,index)=>{
        const row=node("div",{class:"enchantment-row"});
        row.append(selectField("Зачарование",rule.id in C.ENCHANTMENTS?rule.id:"_OTHER",C.ENCHANTMENTS,value=>{rule.id=value;renderEditor();}),field("Уровень",rule.level,value=>{rule.level=value;},{type:"number",min:1,max:32767}),selectField("Какой уровень подходит",rule.comparison||"AT_LEAST",{AT_LEAST:"Указанный и выше",EXACT:"Только указанный"},value=>{rule.comparison=value;}),button("Удалить зачарование",()=>{get().enchantments.splice(index,1);changed();renderEditor();},"danger"));
        if(!(rule.id in C.ENCHANTMENTS)||rule.id==="_OTHER")row.append(field("ID зачарования",rule.id==="_OTHER"?"":rule.id,value=>{rule.id=value.trim().toLowerCase()||"_OTHER";},{wide:true,placeholder:"minecraft:fortune",help:"Зачарование должно быть зарегистрировано на сервере. Зачарования из сторонних плагинов могут требовать отдельной интеграции."}));
        group.append(row);
      });
      group.append(button("+ Добавить зачарование",()=>{get().enchantments.push({id:"minecraft:unbreaking",level:1,comparison:"AT_LEAST"});changed();renderEditor();}));
    }
    return group;
  }
  function lootFields(settings,table) {
    const box=node("div",{class:"loot-settings"}),chance=settings["roll-mode"]==="CHANCE";
    box.append(choices("Как выбирать предметы",settings["roll-mode"]||"WEIGHTED",{WEIGHTED:"Несколько выборов по весу",CHANCE:"Независимый шанс каждого"},value=>{settings["roll-mode"]=value;renderEditor();}));
    if(!chance){box.append(selectField("Число выборов предметов",settings.rolls==null&&settings["min-rolls"]!=null?"RANGE":"FIXED",{FIXED:"Точное число",RANGE:"Случайно между минимумом и максимумом"},value=>{if(value==="RANGE"){settings["min-rolls"]=settings.rolls||1;settings["max-rolls"]=settings.rolls||3;delete settings.rolls;}else settings.rolls=settings["min-rolls"]||1;renderEditor();}));if(settings.rolls==null&&settings["min-rolls"]!=null){for(const [key,label] of [["min-rolls","Минимум выборов"],["max-rolls","Максимум выборов"]])box.append(field(label,settings[key],v=>{settings[key]=v;},{type:"number",min:0,max:54}));}else box.append(field("Сколько выборов из списка",settings.rolls??1,value=>{settings.rolls=value;},{type:"number",min:1,max:54,help:"Каждый выбор берёт строку по весу. Повторы возможны; вес 0 исключает предмет."}));}
    else box.append(node("p",{class:"help",text:"Каждая строка проверяется один раз: 0% — никогда, 100% — всегда. Может выпасть несколько предметов или ни одного."}));
    table.forEach((item,index)=>{
      const row=node("div",{class:"loot-row"});
      row.append(field("Предмет Minecraft",item.material,value=>{item.material=value.trim().toUpperCase();},{placeholder:"DIAMOND"}),field("Количество",item.amount??1,value=>{item.amount=value;},{type:"number",min:1,max:64}),field(chance?"Шанс, %":"Вес",chance?(item.chance??100):(item.weight??1),value=>{item[chance?"chance":"weight"]=value;},{type:"number",min:0,max:chance?100:10000,step:chance?".1":"1"}),field("Название предмета (необязательно)",item["display-name"]??item.name??"",value=>{item["display-name"]=value;}),button("Удалить предмет",()=>{table.splice(index,1);changed();renderEditor();},"danger"));box.append(row);
      if(item.book){const b=item.book,fields=node("div",{class:"fields"});
        fields.append(field("ID книги",b.id,value=>{b.id=value.trim();},{help:"Постоянный ID подсказки. Одинаковый ID в одном событии означает одну и ту же книгу."}),field("Название книги",b.title,value=>{b.title=value;},{maxLength:32}),field("Автор",b.author,value=>{b.author=value;},{maxLength:64}),selectField("Повторная выдача",b.repeat||"RUN",{PLAYTHROUGH:"Каждая новая попытка игрока",RUN:"Раз каждому игроку за запуск события",FOREVER:"Раз каждому игроку навсегда"},value=>{b.repeat=value;}));
        b.pages.forEach((page,i)=>fields.append(field("Страница "+(i+1),page,value=>{b.pages[i]=value;},{textarea:true,wide:true,help:"До 2048 символов. Подстановки: {player}, {event}. Переносы строк сохраняются."}),button("Удалить страницу "+(i+1),()=>{if(b.pages.length<2){notify("Нужна хотя бы одна страница.");return;}b.pages.splice(i,1);changed();renderEditor();},"danger")));
        fields.append(button("Добавить этап открытия этой книги",()=>{try{const d=current();const step=C.appendScenarioStep(d,"GOAL");const stage=d.event["quest-chain"].find(s=>s["graph-id"]===step.stage);stage.message="Откройте книгу «"+b.title+"».";stage.objectives=[{type:"CUSTOM",amount:1,target:"book:"+b.id}];changed();renderEditor();notify("Этап добавлен в конец сценария. Перемести его в нужное место.");}catch(error){notify(error.message);}}));
        fields.append(button("+ Страница",()=>{if(b.pages.length>=50){notify("Максимум 50 страниц.");return;}b.pages.push("");changed();renderEditor();}),node("p",{class:"help",text:"Книги-подсказки автоматически делают сундук личным. Получение учитывается при взятии. Для цели открытия: «Свой счётчик», ID book:"+b.id+", количество 1. Открытие до нужного этапа не засчитывается."}));row.append(fields);
      }
    });
    box.append(button("+ Книга-подсказка",()=>{if(table.length>=128){notify("Максимум 128 строк.");return;}table.push({material:"WRITTEN_BOOK",amount:1,weight:1,chance:100,book:C.hintBook(C.nextHintBookId(current()))});changed();renderEditor();}));
    box.append(button("+ Предмет",()=>{if(table.length>=128){notify("Максимум 128 строк добычи.");return;}table.push({material:"IRON_INGOT",amount:1,weight:1,chance:100});changed();renderEditor();}));return box;
  }
  function puzzleFields(d){const definitions=d.event.puzzles||={},box=section("Головоломки с ответами",[node("p",{class:"help",text:"Игрок решает задачу и вводит /event answer ID ответ. Принимаются только ответы на активные задания. Вопрос, подсказку и допустимые варианты задаёт администратор."})]);
    for(const [id,p] of Object.entries(definitions)){const details=node("details",{},node("summary",{text:(p.question||"Вопрос")+" · "+id})),fields=node("div",{class:"fields"});
      fields.append(field("Вопрос",p.question||"",value=>{p.question=value;},{textarea:true,wide:true}),field("Допустимые ответы",(p.answers||[]).join("\n"),value=>{p.answers=value.split("\n").map(s=>s.trim()).filter(Boolean);},{textarea:true,wide:true,help:"Один вариант в строке. Регистр и лишние пробелы не учитываются. Ответы игрокам не показываются."}),field("Подсказка по /event hint",p.hint||"",value=>{p.hint=value;},{textarea:true,wide:true,help:"Пусто — без подсказки."}),field("Пауза между попытками, сек.",p["cooldown-seconds"]??5,value=>{p["cooldown-seconds"]=value;},{type:"number",min:1,max:60}),field("При верном ответе",p["success-message"]||"",value=>{p["success-message"]=value;}),field("При ошибке",p["wrong-message"]||"",value=>{p["wrong-message"]=value;}));
      fields.append(button("Добавить задание ответа",()=>{try{const n=C.appendScenarioStep(d,"GOAL"),s=d.event["quest-chain"].find(s=>s["graph-id"]===n.stage);s.message=p.question+" · /event answer "+id+" <ответ>";s.objectives=[{type:"CUSTOM",amount:1,target:"answer:"+id}];changed();renderEditor();}catch(error){notify(error.message);}}),button("Удалить головоломку",()=>{delete definitions[id];changed();renderEditor();},"danger"));details.append(fields);box.append(details);
    }let id="";box.append(field("ID новой головоломки","",value=>{id=value.trim();},{placeholder:"circuit_code"}),button("+ Головоломка с ответом",()=>{if(!/^[a-z0-9][a-z0-9_-]{0,47}$/.test(id)||Object.hasOwn(definitions,id)||Object.keys(definitions).length>=32){notify("Нужен уникальный ID. Максимум 32 задачи.");return;}definitions[id]={question:"Введи вопрос задачи",answers:["ответ"],hint:"","cooldown-seconds":5,"success-message":"Верно. Механизм откликнулся.","wrong-message":"Неверно. Проверьте подсказки."};changed();renderEditor();}));return box;
  }

  function chestTypePool(d,settings) {
    const box=node("fieldset",{class:"type-pool"},node("legend",{text:"Частота типов сундуков"}));settings.types ||= {};
    box.append(node("p",{class:"help",text:"Один физический сундук получает один тип. Вес 10 выбирается в 10 раз чаще веса 1. Вес 0 исключает тип. Пустой выбор использует общий список предметов ниже."}));
    for(const [id,p] of Object.entries(d["chest-types"]))box.append(field((p.name||id)+" · "+id,settings.types[id]||0,value=>{if(value===0)delete settings.types[id];else settings.types[id]=value;renderEditor();},{type:"number",min:0,max:10000}));
    if(!Object.keys(d["chest-types"]).length)box.append(node("p",{text:"Сначала добавь тип в каталоге сундуков выше."}));return box;
  }
  function chestCatalog(d) {
    const catalog=d["chest-types"],box=section("Каталог типов сундуков",[node("p",{class:"help",text:"Общий каталог этого сценария для отмеченных, случайных и боссовых сундуков. Каждый тип имеет свои модель и награды. Изменения не затрагивают другие сценарии."})]);
    for(const [id,p] of Object.entries(catalog)) {
      p.table ||= [];p.rewards ||= {};p.rewards.commands ||= [];
      const details=node("details",{class:"chest-type"},node("summary",{text:(p.name||id)+" · "+id}));
      const fields=node("div",{class:"fields"});fields.append(field("Название типа",p.name||id,value=>{p.name=value;}),selectField("Внешний вид",p.visual||"VANILLA",{VANILLA:"Обычный сундук Minecraft",SOP_CUSTOM_BLOCKS:"Блок SopCustomBlocks",...(p.visual==="FANTASY"?{FANTASY:"Старый фэнтези-сундук (совместимость)"}:{}),...(p.visual==="MODEL"?{MODEL:"Старая модель VoidRift (совместимость)"}:{})},value=>{p.visual=value;renderEditor();}));
      if(p.visual==="SOP_CUSTOM_BLOCKS")fields.append(field("ID блока SopCustomBlocks",p.model||"",value=>{p.model=value.trim();},{help:"Создай блок в SopCustomBlocks и укажи его ID. Каждый тип сундука может использовать свой блок. Награды и доступ задаются здесь.",placeholder:"legendary_chest"}));
      if(p.visual==="MODEL")fields.append(field("ID модели VoidRift",p.model||"",value=>{p.model=value.trim();},{help:"Создай модель через /riftadmin → Модели и декорации и перенеси её ID. Части и анимация хранятся в VoidRift, награды — здесь.",placeholder:"fantasy_chest"}));
      fields.append(field("Деньги за открытие",p.rewards.money??0,value=>{p.rewards.money=value;},{type:"number",min:0,max:1e9,step:".01",help:"Личный запас — один раз каждому владельцу; общий — первому открывшему."}),field("Команды за открытие",p.rewards.commands.join("\n"),value=>{p.rewards.commands=value.split("\n").map(s=>s.trim()).filter(Boolean);},{textarea:true,wide:true,help:"Одна команда в строке, без /. Доступны {player}, {chest_type}, {chest_name}. Максимум 32."}));
      details.append(fields,lootFields(p,p.table));
      const copyBox=node("div",{class:"fields"});let copyId="";copyBox.append(field("ID независимой копии","",value=>{copyId=value.trim();},{placeholder:id+"_copy"}),button("Копировать тип",()=>{
        if(!/^[a-z0-9][a-z0-9_-]{0,47}$/.test(copyId)||Object.hasOwn(catalog,copyId)||Object.keys(catalog).length>=32){notify("Укажи новый ID: строчная латиница, цифры, _ и -. Максимум 32 типа.");return;}catalog[copyId]=JSON.parse(JSON.stringify(p));changed();renderEditor();
      }));details.append(copyBox);
      const remove=node("div");remove.append(button("Удалить тип",()=>{remove.replaceChildren(node("p",{text:"Удалить тип «"+id+"» и убрать его из выбора и точек этого сценария?"}),button("Да, удалить тип",()=>{
        const saved=JSON.parse(JSON.stringify(d));delete catalog[id];delete d.boss.types?.[id];delete d.chests.types?.[id];for(const point of d.chests.placements||[])if(point.type===id)delete point.type;changed();renderEditor();notify("Тип удалён.",()=>{Object.keys(d).forEach(k=>delete d[k]);Object.assign(d,saved);changed();renderEditor();});
      },"danger"),button("Оставить тип",()=>renderEditor()));},"danger"));details.append(remove);box.append(details);
    }
    let newId="";const add=node("div",{class:"fields"});add.append(field("ID нового типа","",value=>{newId=value.trim();},{placeholder:"common, rare, legendary, mythic или свой ID",help:"Строчная латиница, цифры, _ и -. До 48 символов."}),button("Добавить тип",()=>{
      if(!/^[a-z0-9][a-z0-9_-]{0,47}$/.test(newId)||Object.hasOwn(catalog,newId)||Object.keys(catalog).length>=32){notify("Нужен уникальный ID типа. Максимум 32 типа.");return;}
      catalog[newId]={name:({common:"Обычный",rare:"Редкий",legendary:"Легендарный"})[newId]||newId,visual:"VANILLA","roll-mode":"WEIGHTED",rolls:2,table:[{material:"IRON_INGOT",amount:1,weight:1,chance:100}],rewards:{money:0,commands:[]}};changed();renderEditor();
    }));box.append(add);return box;
  }
  function chestSettings(container,d) {
    const hints=section("Сундуки с подсказками",[node("p",{class:"help",text:"Добавь личный сундук с книгой, доступный с начала события. Место отметишь мастером в игре. Для появления после этапа используй действие «Выдать награду» → сундук → отмеченная точка и выбери созданный тип."}),button("+ Сундук с личной книгой",()=>{try{C.addHintChest(d);changed();renderEditor();}catch(error){notify(error.message);}})]);container.append(hints);
    container.append(chestCatalog(d));const ch=d.chests;
    const random=section("Сундуки на арене",[choices("Сундуки с добычей",ch.enabled?"YES":"NO",{YES:"Включены",NO:"Выключены"},value=>{ch.enabled=value==="YES";renderEditor();})]);
    if(ch.enabled) {
      random.append(selectField("Где появляются сундуки",ch.mode,{STATIC:"В отмеченных готовых сундуках",POINTS:"Создавать в отмеченных точках",DYNAMIC:"Случайные места на арене"},value=>{ch.mode=value;renderEditor();}),choices("Кому достаётся содержимое",ch.access,{SHARED:"Один запас на всех",PERSONAL:"Каждому свой запас"},value=>{ch.access=value;}));
      if(ch.mode==="DYNAMIC")random.append(field("Количество сундуков",ch.count??3,value=>{ch.count=value;},{type:"number",min:1,max:64}));
      else {
        ch.placements ||= [];const points=node("div",{class:"chest-points"});
        points.append(node("p",{class:"help",text:"Назови точки здесь, затем отметь их места в Minecraft. STATIC использует существующие сундуки, POINTS создаёт сундуки в свободных местах. Пустой STATIC — один сундук loot."}));
        ch.placements.forEach((p,index)=>{const row=node("div",{class:"fields"});const types={"":"Из общего выбора или списка предметов"};for(const [id,type] of Object.entries(d["chest-types"]))types[id]=(type.name||id)+" · "+id;
          row.append(field("ID точки",p.id,value=>{p.id=value.trim();},{help:"Уникальный ID: латиница, цифры, _ и -, до 32 символов."}),selectField("Тип в этой точке",p.type||"",types,value=>{if(value)p.type=value;else delete p.type;}),button("Удалить точку",()=>{ch.placements.splice(index,1);changed();renderEditor();},"danger"));points.append(row);
        });points.append(button("+ Точка сундука",()=>{if(ch.placements.length>=64){notify("Максимум 64 точки.");return;}let n=1;while(ch.placements.some(p=>p.id==="chest_"+n))n++;ch.placements.push({id:"chest_"+n});changed();renderEditor();}));random.append(points);
      }
      random.append(field("Попыток найти место случайного сундука",ch.attempts??80,v=>{ch.attempts=v;},{type:"number",min:1,max:10000}),field("Частицы обычных сундуков",ch.particle||"VILLAGER_HAPPY",v=>{ch.particle=v.trim().toUpperCase();}));
      random.append(chestTypePool(d,ch));if(!Object.keys(ch.types).length)random.append(lootFields(ch,d.loot));
    }
    container.append(random);bossSettings(container,d);
  }
  function bossSettings(container,d){const b=d.boss;
    const boss=section("Награда за босса",[choices("Награждать отдельно за босса",b.enabled?"YES":"NO",{YES:"Да",NO:"Нет"},value=>{b.enabled=value==="YES";renderEditor();})]);
    if(b.enabled) {
      boss.append(field("Частицы сундука босса",b.particle||"FLAME",v=>{b.particle=v.trim().toUpperCase();}),choices("Искать безопасное место для сундука",b["safe-location"]===false?"NO":"YES",{YES:"Да",NO:"Нет"},v=>{b["safe-location"]=v==="YES";}));
      const fields=node("div",{class:"fields"});fields.append(selectField("Способ выдачи",b.mode,{CHEST:"Сундук",DROP:"Предметы на земле",INVENTORY:"В инвентарь",NONE:"Только деньги и команды"},value=>{b.mode=value;renderEditor();}),selectField("Кто заслужил награду",b.recipients,{KILLER:"Последний удар",TOP_DAMAGE:"Лучшие по урону",CONTRIBUTORS:"Достаточно урона",PARTICIPANTS:"Все участники"},value=>{b.recipients=value;renderEditor();}));
      if(b.recipients==="TOP_DAMAGE")fields.append(field("Мест в топе",b["top-count"],value=>{b["top-count"]=value;},{type:"number",min:1,max:1000}));
      if(["TOP_DAMAGE","CONTRIBUTORS"].includes(b.recipients))fields.append(field("Минимум урона, %",b["min-damage-percent"],value=>{b["min-damage-percent"]=value;},{type:"number",min:0,max:100,step:".1",help:"Доля от суммарного урона участников по этому боссу."}));
      if(b.mode==="CHEST")fields.append(selectField("Где появляется сундук",b["location-mode"],{DEATH:"У места смерти",RANDOM:"Случайно на арене",POINT:"В отмеченной точке"},value=>{b["location-mode"]=value;renderEditor();}),selectField("Содержимое сундука",b.access,{SHARED:"Один запас получателям",PERSONAL:"Каждому свой запас"},value=>{b.access=value;}));
      if(b.mode==="DROP") {
        fields.append(selectField("Кто может подобрать",b["drop-access"],{PUBLIC:"Любой игрок: общий дроп",RECIPIENTS:"Получатели: общий запас",PERSONAL:"Получатели: каждому свой дроп"},value=>{b["drop-access"]=value;renderEditor();}));
        const places={DEATH:"У места смерти",RANDOM:"Случайно на арене",POINT:"В отмеченной точке"};if(b["drop-access"]==="PERSONAL")places.PLAYER="Возле каждого получателя";
        fields.append(selectField("Где появляются предметы",b["drop-location"],places,value=>{b["drop-location"]=value;}),node("p",{class:"help span",text:"PUBLIC доступен всем. RECIPIENTS — один запас только выбранным получателям. PERSONAL — отдельный розыгрыш каждому, чужие игроки и воронки не смогут забрать его."}));
      }
      if(b.mode==="INVENTORY")fields.append(selectField("Если инвентарь заполнен",b["overflow-location"],{PLAYER:"Личный дроп возле игрока",DEATH:"Личный дроп у места смерти"},value=>{b["overflow-location"]=value;}));
      fields.append(field("Деньги за босса",b.rewards.money,value=>{b.rewards.money=value;},{type:"number",min:0,max:1e9,step:".01"}),field("Команды за босса",b.rewards.commands.join("\n"),value=>{b.rewards.commands=value.split("\n").map(s=>s.trim()).filter(Boolean);},{textarea:true,wide:true,help:"Без /. Ник: {player}. Деньги и команды — каждому получателю при смерти босса. Для публичного дропа получатели ограничивают только эти награды."}));boss.append(fields);
      if(b.mode==="CHEST")boss.append(chestTypePool(d,b));
      if(b.mode!=="NONE"&&(b.mode!=="CHEST"||!Object.keys(b.types).length))boss.append(lootFields(b,b.table));
    }
    container.append(boss);
  }
  function mobFields(d){const e=d.event;
      const mobs = node("div");
      mobs.append(selectField("Способ появления мобов",e.mechanics["mob-spawning"]||"INHERIT",C.SPAWNING,value=>{e.mechanics["mob-spawning"]=value;renderEditor();}));
      d.mobs.forEach((m, index) => {
        const row = node("div", { class: "mob-row" });
        row.append(field("Название группы",m["group-name"]||C.mobLabel(m),v=>{m["group-name"]=v.trim();},{help:"Например: Стража ворот. Не меняет имя над головой моба."}),field("Количество точек спавна",1+(m["extra-spawns"]||0),v=>{m["extra-spawns"]=v-1;renderEditor();},{type:"number",min:1,max:9,help:"Позиции этой группы отметишь отдельно в игре. Количество мобов задаётся в лимитах появления."}),selectField("Как выбирать точки",m["spawn-mode"]||"RANDOM",C.SPAWN_MODES,v=>{m["spawn-mode"]=v;renderEditor();}));
        row.append(node("p",{class:"help",text:m["spawn-mode"]==="ALL"?(m.boss?"По боссу на каждую точку, с учётом лимита боссов. В череде боссы выходят по одному.":"Группа занимает точки по очереди внутри одного цикла, пока хватает общего количества и лимита. Точки не умножают число мобов."):"Одна группа — свой набор точек. Несколько групп могут использовать одинаковый вид моба."}));
        row.append(field("Имя моба в игре",m.name||"",value=>{m.name=value;},{help:"Необязательно, цвет через &."}));
        row.append(selectField("Источник моба",m.provider||"VANILLA",{VANILLA:"Minecraft",ELITEMOBS:"EliteMobs",MYTHICMOBS:"MythicMobs"},value=>{m._sources||={};m._sources[m.provider||"VANILLA"]={id:m.id,model:m["model-id"]||"",level:m["elite-level"]};m.provider=value;delete m["elite-level"];const saved=m._sources[value];m.id=saved?.id||(["VANILLA","ELITEMOBS"].includes(value)?"ZOMBIE":"");if(value==="ELITEMOBS"&&(!saved||saved.level!==undefined))m["elite-level"]=saved?.level??10;if(value==="VANILLA")m["model-id"]=saved?.model||"";else delete m["model-id"];renderEditor();}));
        const changeId=value=>{const old=m.id,oldKey=C.mobKey(m);m.id=(m.provider&&m.provider!=="VANILLA")?value.trim():value.trim().toUpperCase();e["quest-chain"].forEach(stage=>stage.objectives.forEach(goal=>{if(goal.target===old)goal.target=m.id;}));for(const n of e.graph?.nodes||[])if(n.type==="SPAWN_MOBS"&&n["mob-group"]===oldKey)n["mob-group"]=C.mobKey(m);};
        if((m.provider||"VANILLA")==="VANILLA") {
          const mobs={...C.MOB_NAMES,_OTHER:"Другой вид Minecraft"};
          row.append(selectField("Вид моба Minecraft",m.id in mobs?m.id:"_OTHER",mobs,value=>{changeId(value);renderEditor();}));
          if(!(m.id in mobs)||m.id==="_OTHER")row.append(field("ID вида Minecraft",m.id==="_OTHER"?"":m.id,changeId,{placeholder:"WITHER"}));
          row.append(field("Модель FMM",m["model-id"]||"",value=>{m["model-id"]=value.trim();},{help:"Необязательно. ID уже установленной модели FreeMinecraftModels."}));
        }else if(m.provider==="ELITEMOBS") {
          row.append(selectField("Какой моб EliteMobs",m["elite-level"]!==undefined?"NORMAL":"CUSTOM",{NORMAL:"Обычный элитный моб — вид и уровень",CUSTOM:"Моб из файла EliteMobs"},value=>{if(value==="NORMAL"){m["elite-level"]=10;changeId("ZOMBIE");}else{delete m["elite-level"];changeId("");}renderEditor();}));
          if(m["elite-level"]!==undefined)row.append(field("Вид элитного моба Minecraft",m.id,changeId,{help:"Например ZOMBIE или SKELETON. Файл кастомного моба не нужен."}),field("Уровень элитного моба",m["elite-level"],value=>{m["elite-level"]=value;},{type:"number",min:1,max:1000}));
          else row.append(field("Файл моба EliteMobs",m.id,changeId,{help:"Имя файла из custombosses с .yml. Несмотря на название папки, это может быть обычный моб. Роль в событии выбирается отдельно ниже."}));
        }else row.append(field("ID моба MythicMobs",m.id,changeId,{help:"Внутренний ID MythicMobs. Модель и способности задаются в самом мобе."}));
        row.append(selectField("Роль",m.boss?"boss":"mob",{mob:"Обычный моб",boss:"Босс"},value=>{m.boss=value==="boss";renderEditor();}));
        if(C.mobMechanic(d)==="WAVE_SURVIVAL"&&!C.explicitSpawns(d))row.append(field("На какой волне появляется",m.wave||0,value=>{m.wave=value;},{type:"number",min:0,help:"0 — подходит для любой волны."}));
        if(!m.boss&&!C.explicitSpawns(d))row.append(field("Как часто выбирать этого моба",m.weight??1,value=>{m.weight=value;},{type:"number",min:0,max:10000,help:"Вес 0 исключает обычного моба из выбора. 10 выбирается чаще, чем 1."}));
        row.append(button("Копировать группу",()=>{if(d.mobs.length>=32){notify("Максимум 32 группы.");return;}const copy=C.clone(m);copy["group-id"]=C.newGroupId(d);copy["group-name"]=(C.mobLabel(m)+" — копия").slice(0,128);d.mobs.push(copy);changed();renderEditor();}));row.append(button("Удалить моба",()=>{d.mobs.splice(index,1);changed();renderEditor();},"danger"));mobs.append(row);
      });
      mobs.append(button("+ Добавить моба / босса", () => { d.mobs.push({ "group-id":C.newGroupId(d),id: "ZOMBIE", boss: false, wave: 0, weight: 1 }); changed(); renderEditor(); }));
      return section("Мобы и боссы", [node("p", { class: "muted small", text: "Каждая группа имеет свои точки и правила появления. Одинаковый вид моба можно добавить в несколько групп. Позиции отметишь в игре." }), mobs]);

  }
  function conditionFields(holder,key,admission=false) {
    holder[key] ||= {operator:"ALL",rules:[{fact:"participants",compare:"GTE",value:1}]};
    const draw=(rule,parent,index,depth)=>{
      const box=node("fieldset",{class:"condition-group"},node("legend",{text:depth?"Вложенное условие":"Условия перехода"}));
      if(rule.operator) {
        box.append(selectField("Как объединить условия",rule.operator,{ALL:"Должны выполняться все",ANY:"Достаточно любого",NOT:"Условие не должно выполняться"},v=>{rule.operator=v;renderEditor();}));
        (rule.rules||[]).forEach((child,i)=>box.append(draw(child,rule.rules,i,depth+1)));
        const actions=node("div",{class:"actions"});if(rule.operator!=="NOT"||!rule.rules?.length)actions.append(button("+ Условие",()=>{rule.rules||=[];rule.rules.push({fact:"score",compare:"GTE",value:1});changed();renderEditor();}));
        if(depth<4&&(rule.operator!=="NOT"||!rule.rules?.length))actions.append(button("+ Группа условий",()=>{rule.rules||=[];rule.rules.push({operator:"ANY",rules:[{fact:"score",compare:"GTE",value:1}]});changed();renderEditor();}));box.append(actions);
      } else {
        box.append(selectField("Что проверить",rule.fact||"score",Object.fromEntries(Object.entries(C.CONDITION_FACTS).filter(([key])=>!admission||key!=="variable")),v=>{rule.fact=v;rule.compare="EQ";rule.value=v==="permission"?true:v==="world"?"world":1;if(v==="permission")rule.key="voidrift.join";if(v==="variable")rule.key="quest.value";renderEditor();}));
        if(["permission","variable"].includes(rule.fact))box.append(field(rule.fact==="permission"?"Какое право":"Ключ переменной",rule.key||"",v=>{rule.key=v.trim();},{placeholder:rule.fact==="permission"?"event.allowed":"quest.keys"}));
        if(rule.fact!=="chance")box.append(selectField("Как сравнить",rule.compare||"EQ",C.CONDITION_COMPARISONS,v=>{rule.compare=v;if(v==="IN"&&!Array.isArray(rule.value))rule.value=[rule.value];else if(v!=="IN"&&Array.isArray(rule.value))rule.value=rule.value[0]??1;renderEditor();}));
        if(rule.compare!=="EXISTS"||rule.fact==="chance") {
          if(rule.fact==="permission")box.append(choices("Есть это право",rule.value?"YES":"NO",{YES:"Да",NO:"Нет"},v=>{rule.value=v==="YES";}));
          else if(rule.fact==="variable"&&rule.compare!=="IN"){
            box.append(selectField("Тип сравниваемого значения",typeof rule.value,{number:"Число",string:"Текст",boolean:"Да / нет"},v=>{rule.value=v==="number"?0:v==="boolean"?false:"";renderEditor();}));
            if(typeof rule.value==="boolean")box.append(choices("С чем сравнить",rule.value?"YES":"NO",{YES:"Да",NO:"Нет"},v=>{rule.value=v==="YES";}));else box.append(field("С чем сравнить",rule.value,v=>{rule.value=v;},{type:typeof rule.value==="number"?"number":"text",step:"any"}));
          }
          else if(rule.compare==="IN")box.append(field("Допустимые значения",(Array.isArray(rule.value)?rule.value:[rule.value]).join("\n"),v=>{rule.value=v.split("\n").map(s=>s.trim()).filter(Boolean).map(s=>["world","variable"].includes(rule.fact)?s:Number(s));},{textarea:true,help:"Одно значение в строке."}));
          else box.append(field(rule.fact==="chance"?"Шанс, %":"С чем сравнить",rule.value,v=>{rule.value=v;},{type:rule.fact==="world"||typeof rule.value==="string"?"text":"number",min:rule.fact==="chance"?0:-1e9,max:rule.fact==="chance"?100:1e9,step:"any",help:rule.fact==="chance"?"0 — никогда, 100 — всегда. Обычная проверка выполняется один раз при входе в шаг.":"Для личного показателя проверяется игрок, который запускает переход."}));
        }
      }
      if(parent)box.append(button(rule.operator?"Удалить группу":"Удалить условие",()=>{parent.splice(index,1);changed();renderEditor();},"danger"));return box;
    };return draw(holder[key],null,-1,0);
  }
  const disclosures=new WeakMap();
  function disclosure(owner,key,label,build){let opened=disclosures.get(owner);if(!opened){opened=new Set();disclosures.set(owner,opened);}const details=node("details",{open:opened.has(key)},node("summary",{text:label})),content=node("div",{});const draw=()=>{content.replaceChildren();if(details.open)content.append(build());};details.append(content);details.addEventListener("toggle",()=>{if(details.open)opened.add(key);else opened.delete(key);draw();});draw();return details;}
  function goalStageFields(d,s) {
    const box=node("div",{class:"step-goals"});s.objectives||=[];
    box.append(field("Что сделать игроку",s.message||"",v=>{s.message=v;}),choices("Когда задание выполнено",s["complete-on"]||"ALL",{ALL:"Выполнены все основные цели",ANY:"Выполнена любая основная цель"},v=>{s["complete-on"]=v;}));
    box.append(node("p",{class:"stage-rule","data-stage":d.event["quest-chain"].indexOf(s),text:C.stageRule(s)}),node("div",{class:"goals"},s.objectives.map((g,i)=>goalRow(d,s,g,i))),button("+ Добавить цель в задание",()=>{s.objectives.push({type:"TRAVEL_DISTANCE",amount:10});changed();renderEditor();}));
    if(C.hasArena(d)&&s.objectives.some(g=>["KILL_MOBS","KILL_BOSS","KILL_ELITE","LAST_HIT_BOSS","SPEED_KILL","COLLECT_FROM_MOB","ALL_MOBS_DEAD"].includes(g.type))){
      box.append(disclosure(s,"combat","Мобы, боссы и награды за их убийство",()=>{const fields=node("div",{},node("p",{class:"help",text:"Общий набор мобов и правила наград за босса для этого события. Изменения действуют на все его боевые шаги. Для награды именно после задания добавь шаг «Награда»."}));fields.append(mobFields(d));bossSettings(fields,d);return fields;}));
    }
    return box;
  }
  function stepRewardFields(d,r) {
    r.table||=[];r.types||={};r.commands||=[];const box=node("div",{class:"step-reward"}),fields=node("div",{class:"fields"});
    fields.append(selectField("Способ выдачи награды шага",r.delivery||"INVENTORY",{INVENTORY:"В инвентарь",DROP:"Личный дроп на земле",CHEST:"Через сундук",NONE:"Только деньги и команды"},v=>{r.delivery=v;renderEditor();}),selectField("Кто получает эту награду",r.recipients||"CURRENT",{CURRENT:"Личный сценарий — игрок; общий — команда",PARTICIPANTS:"Все онлайн-участники",TOP_SCORE:"Лучшие по очкам"},v=>{r.recipients=v;renderEditor();}));
    if(r.recipients==="TOP_SCORE")fields.append(field("Сколько мест в топе",r["top-count"]||1,v=>{r["top-count"]=v;},{type:"number",min:1,max:1000}));
    if(["CHEST","DROP"].includes(r.delivery)) {
      const places={PLAYER:"Возле игрока, завершившего шаг",POINT:"В отмеченной точке"};if(C.hasArena(d))places.RANDOM="Случайное место на арене";
      fields.append(selectField("Где появляется награда",r["location-mode"]||"PLAYER",places,v=>{r["location-mode"]=v;renderEditor();}));
      if(r.delivery==="CHEST")fields.append(choices("Запас сундука шага",r.access||"PERSONAL",{PERSONAL:"Каждому свой запас",SHARED:"Один запас для получателей"},v=>{r.access=v;}));
    }
    fields.append(field("Деньги при прохождении шага",r.money||0,v=>{r.money=v;},{type:"number",min:0,max:1e9,step:".01"}),field("Команды при прохождении шага",r.commands.join("\n"),v=>{r.commands=v.split("\n").map(s=>s.trim()).filter(Boolean);},{textarea:true,wide:true,help:"Одна команда в строке без /. Ник: {player}. До 32 команд. Предметы напрямую получают игроки онлайн; личный сундук доступен получателям до уборки."}));box.append(fields);
    if(r.delivery==="CHEST") {box.append(chestTypePool(d,r));box.append(node("details",{},[node("summary",{text:"Создать или изменить тип сундука"}),chestCatalog(d)]));}
    if(r.delivery!=="NONE"&&(r.delivery!=="CHEST"||!Object.keys(r.types).length))box.append(lootFields(r,r.table));return box;
  }
  function scoreMapFields(owner,key,title){owner[key]||={};const box=node("fieldset",{class:"condition-group"},node("legend",{text:title}));for(const [id,value] of Object.entries(owner[key])){const row=node("div",{class:"fields"});row.append(field("ID моба или предмета",id,v=>{v=v.trim();if(!/^[A-Za-z0-9_:\-]+$/.test(v)||Object.hasOwn(owner[key],v)&&v!==id){notify("Нужен уникальный ID без точек и пробелов.");renderEditor();return;}delete owner[key][id];owner[key][v]=value;renderEditor();}),field("Очки",value,v=>{owner[key][id]=v;},{type:"number",min:0,max:1e9}),button("Удалить правило очков",()=>{delete owner[key][id];changed();renderEditor();}));box.append(row);}box.append(button("+ Правило очков",()=>{let index=1;while(Object.hasOwn(owner[key],"CUSTOM_"+index))index++;owner[key]["CUSTOM_"+index]=1;changed();renderEditor();}));return box;}
  function rewardSetFields(rewards,label){rewards.commands||=[];const box=node("fieldset",{class:"condition-group"},node("legend",{text:label}));box.append(field(label+": деньги",rewards.money||0,v=>{rewards.money=v;},{type:"number",min:0,max:1e9,step:".01"}),field(label+": команды",rewards.commands.join("\n"),v=>{rewards.commands=v.split("\n").map(x=>x.trim()).filter(Boolean);},{textarea:true,help:"Одна команда в строке, без /. Ник: {player}."}));return box;}
  function fullEventFields(d,group="all"){const e=d.event,box=node("div",{class:"full-event-fields"}),fields=node("div",{class:"fields"});
    for(const [path,label,type,fallback,min,max] of C.EVENT_FIELDS){const category=path.startsWith("rewards.")?"rewards":path.startsWith("scoring.")?"scoring":path.startsWith("extraction.")?"extraction":"announcements";if(group!=="all"&&category!==group)continue;if(path.startsWith("extraction.")&&e.type!=="EXTRACTION")continue;const value=C.getPath(e,path)??fallback,save=v=>C.setPath(e,path,v);if(type==="boolean")fields.append(choices(label,value?"YES":"NO",{YES:"Да",NO:"Нет"},v=>{save(v==="YES");}));else fields.append(field(label,Array.isArray(value)?value.join("\n"):value,v=>save(["lines","numbers"].includes(type)?v.split(/[\n,]/).map(s=>s.trim()).filter(Boolean).map(s=>type==="numbers"?Number(s):s):v),{type:type==="number"?"number":"text",min,max,textarea:["lines","numbers"].includes(type),help:path.includes("flex-achievement")?"Необязательно. Работает только с подключённым FlexAchievements.":path.includes("cooldown")?"0 — без перерыва. Влияет на итоговую награду, не на награды шагов.":undefined}));}
    box.append(fields);if(!["all","scoring","rewards"].includes(group))return box;if(["all","scoring"].includes(group)){e.scoring||={};box.append(scoreMapFields(e.scoring,"mobs","Очки за конкретного моба"));e["resource-race"]||={};box.append(scoreMapFields(e["resource-race"],"blocks","Очки за конкретный блок"),scoreMapFields(e["resource-race"],"items","Очки за конкретный предмет"));
    }if(group==="scoring")return box;e.rewards.participation||={money:0,commands:[]};box.append(rewardSetFields(e.rewards.participation,"Награда за участие"));e.rewards.top||={};for(const [rank,rewards] of Object.entries(e.rewards.top)){const row=node("div",{});row.append(field("Номер места в рейтинге",Number(rank),value=>{const key=String(value);if(!Number.isInteger(value)||value<1||value>1000||Object.hasOwn(e.rewards.top,key)&&key!==rank){notify("Нужно свободное место от 1 до 1000.");renderEditor();return;}delete e.rewards.top[rank];e.rewards.top[key]=rewards;renderEditor();},{type:"number",min:1,max:1000}),rewardSetFields(rewards,"Место "+rank),button("Удалить награду за место "+rank,()=>{delete e.rewards.top[rank];changed();renderEditor();}));box.append(row);}box.append(button("+ Награда за место в рейтинге",()=>{let rank=1;while(e.rewards.top[rank])rank++;if(rank>1000)return;e.rewards.top[rank]={money:0,commands:[]};changed();renderEditor();}));return box;
  }
  function portalFields(p){const box=node("div",{class:"fields"});for(const [key,label,type,fallback,min,max] of C.PORTAL_FIELDS)box.append(field(label,p[key]??fallback,v=>{p[key]=v;},{type:type==="number"?"number":"text",min,max,step:key==="preview-seconds"?"1":"any"}));return box;}
  function spatialFields(d){const options=d["arena-options"]||={},box=node("div",{class:"spatial-options"});options.portals||=[];options["control-points"]||=[];for(const [key,label] of [["entry","Основной входной портал"],["exit","Основной выходной портал"]])box.append(disclosure(options,key,label,()=>portalFields(options[key+"-portal"]||={})));box.append(node("h4",{text:"Дополнительные порталы"}));
    options.portals.forEach((p,index)=>{const card=node("fieldset",{class:"condition-group"},node("legend",{text:"Портал "+(p.id||index+1)}));card.append(field("ID портала",p.id,v=>{p.id=v.trim();}),selectField("Тип портала",p.type||"ENTRY",C.PORTAL_TYPES,v=>{p.type=v;if(v!=="DYNAMIC")p.positions=1;renderEditor();}),selectField("Назначение портала",p.destination||"ARRIVAL",{ARRIVAL:"Основное место прибытия",RETURN:"Основной вход снаружи",POINT:"Своя отмеченная точка"},v=>{p.destination=v;renderEditor();}));if(p.type==="DYNAMIC")card.append(field("Сколько возможных позиций у входа",p.positions||1,v=>{p.positions=v;},{type:"number",min:1,max:16,help:"Все позиции этого портала должны быть в одном мире. Отметишь их в игре."}));card.append(portalFields(p),button("Удалить портал",()=>{options.portals.splice(index,1);changed();renderEditor();}));box.append(card);});box.append(button("+ Дополнительный портал",()=>{if(options.portals.length>=16)return;let id=1;while(options.portals.some(p=>p.id==="portal_"+id))id++;options.portals.push({id:"portal_"+id,type:"ENTRY",destination:"ARRIVAL",positions:1});changed();renderEditor();}));
    box.append(node("h4",{text:"Дополнительные точки удержания"}));options["control-points"].forEach((p,index)=>box.append(node("div",{class:"fields"},[field("ID точки удержания",p.id,v=>{p.id=v.trim();}),field("Радиус точки удержания",p.radius??4,v=>{p.radius=v;},{type:"number",min:1,max:256,step:"any"}),button("Удалить точку удержания",()=>{options["control-points"].splice(index,1);changed();renderEditor();})])));box.append(button("+ Точка удержания",()=>{if(options["control-points"].length>=16)return;let id=1;while(options["control-points"].some(p=>p.id==="point_"+id))id++;options["control-points"].push({id:"point_"+id,radius:4});changed();renderEditor();}),node("p",{class:"help",text:"Чтобы за удержание начислялись очки, включи механику удержания зоны. Все позиции спавнов, порталов и точек отмечаются в игре; входные порталы можно ставить снаружи арены."}));return box;
  }

  function arenaOptionFields(d){const options=d["arena-options"]||={},m=options.modifiers||={mode:"INHERIT"},box=node("div",{});box.append(field("Убрать сундуки через сколько секунд после события",options["loot-cleanup-delay-seconds"]??60,v=>{options["loot-cleanup-delay-seconds"]=v;},{type:"number",min:0,max:86400}),selectField("Модификаторы сложности",m.mode||"INHERIT",{INHERIT:"Наследовать настройки сервера",DISABLED:"Отключить",FIXED:"Постоянный набор",RANDOM:"Случайный набор"},v=>{m.mode=v;renderEditor();}));
    box.append(choices("Применять модификаторы",m.enabled===false?"NO":"YES",{YES:"Да",NO:"Нет"},v=>{m.enabled=v==="YES";}));
    const names=(owner,key,title)=>{owner[key]||=[];const group=node("fieldset",{class:"condition-group"},node("legend",{text:title}));for(const [id,label] of Object.entries(C.MODIFIERS)){const input=node("input",{type:"checkbox",checked:owner[key].includes(id)});input.addEventListener("change",()=>{if(input.checked&&!owner[key].includes(id))owner[key].push(id);else if(!input.checked)owner[key]=owner[key].filter(x=>x!==id);changed();renderEditor();});group.append(node("label",{},[input," "+label]));}return group;};
    if(m.mode==="FIXED")box.append(names(m,"fixed","Какие модификаторы включить"));
    if(m.mode==="RANDOM"){const r=m.random||={chance:1,"min-count":0,"max-count":2};box.append(field("Общий шанс включения модификаторов, %",(r.chance??1)*100,v=>{r.chance=v/100;},{type:"number",min:0,max:100,step:".1"}),field("Минимум модификаторов за запуск",r["min-count"]??0,v=>{r["min-count"]=v;},{type:"number",min:0,max:8}),field("Максимум модификаторов за запуск",r["max-count"]??2,v=>{r["max-count"]=v;},{type:"number",min:0,max:8}),names(r,"allowed","Из каких выбирать: пусто — все с шансами ниже"));if(!r.allowed.length){const defaultEnabled=r.types==null;r.types||={};for(const [id,label] of Object.entries(C.MODIFIERS)){r.types[id]||={enabled:defaultEnabled,chance:1};const t=r.types[id];box.append(choices(label,t.enabled===false?"NO":"YES",{YES:"Участвует в выборе",NO:"Исключить"},v=>{t.enabled=v==="YES";}),field(label+": шанс попасть в выбор, %",(t.chance??1)*100,v=>{t.chance=v/100;},{type:"number",min:0,max:100,step:".1"}));}}}return box;
  }

  function fullSpawnFields(d){const a=d["arena-settings"]||={},box=node("div",{class:"fields"});for(const [key,label,fallback] of C.SPAWN_FIELDS){if(C.explicitSpawns(d)&&!["max-mobs","boss-count","interval"].includes(key))continue;const save=v=>{a[key]=v;for(const [other,,def] of C.SPAWN_FIELDS)if(key.replace(/-(min|max)$/,"")===other.replace(/-(min|max)$/,"")&&a[other]===undefined)a[other]=def;};if(typeof fallback==="boolean")box.append(choices(label,(a[key]??fallback)?"YES":"NO",{YES:"Да",NO:"Нет"},v=>{save(v==="YES");}));else box.append(field(label,a[key]??fallback,save,{type:"number",min:0,max:key==="interval"?3600:10000}));}return box;}

  function finalRewardFields(d){const e=d.event;
    const finish = node("div", { class: "fields" });
    finish.append(choices("Когда выдавать награду", e["finish-mode"], { OBJECTIVE: "После выполнения", TIMER: "В конце таймера" }, value => { e["finish-mode"] = value; }), choices("Кто получает награду", e["winner-mode"], { COMPLETERS: "Выполнившие цель", TOP_SCORE: "Лучшие по очкам" }, value => { e["winner-mode"] = value; if (value === "TOP_SCORE") e["finish-mode"] = "TIMER"; renderEditor(); }));
    if (e.scope === "GLOBAL") finish.append(node("p", { class: "muted small span", text: "При личном прогрессе событие остаётся доступным другим игрокам до конца таймера. После выполнения общей цели событие может закрыться сразу." }));
    if (e["winner-mode"] === "TOP_SCORE") finish.append(field("Победителей", e["winner-count"] || 1, value => { e["winner-count"] = value; }, { type: "number", min: 1 }), field("Минимум очков для победы", e["min-score-to-win"] == null ? 1 : e["min-score-to-win"], value => { e["min-score-to-win"] = value; }, { type: "number", min: 0 }));
    finish.append(field("Деньги", e.rewards.money, value => { e.rewards.money = value; }, { type: "number", min: 0, step: ".01" }), field("Команды награды", e.rewards.commands.join("\n"), value => { e.rewards.commands = value.split("\n").map(v => v.trim()).filter(Boolean); }, { textarea: true, wide: true, help: "Одна команда в строке, без /. Ник игрока: {player}." }));
    return finish;
  }
  function scenarioNodeFields(d,n) {
    const box=node("div",{class:"scenario-node-fields"});
    if(n.type==="START")box.append(button("Основное событие и участие",()=>{activeStep=0;renderEditor();}),button("Место и порталы",()=>{activeStep=2;renderEditor();}),button("Запуск и расписание",()=>{activeStep=5;renderEditor();}),fullEventFields(d));
    if(n.type==="SUCCESS"){
      box.append(finalRewardFields(d),button("+ Сундук, предметы или дроп перед успехом",()=>{const reward=C.newScenarioNode(d,"REWARD");for(const edge of d.event.graph.edges)if(edge.to===n.id)edge.to=reward.id;d.event.graph.nodes.push(reward);d.event.graph.edges.push({from:reward.id,to:n.id,port:"next"});window.RiftGraphEditor.select(d,reward.id);changed();renderEditor();}));
    }
    if(n.type==="GOAL") {
      const s=d.event["quest-chain"].find(s=>s["graph-id"]===n.stage);if(!s){box.append(node("p",{text:"Не найдено задание шага."}));return box;}
      box.append(goalStageFields(d,s),field("Срок задания, секунд",n["timeout-seconds"]||0,v=>{n["timeout-seconds"]=v;renderEditor();},{type:"number",min:0,max:86400,help:"0 — без отдельного срока. Для выхода по истечении времени используй схему связей."}));
    } else if(n.type==="SPAWN_MOBS") {
      const groups=Object.fromEntries(d.mobs.map(m=>[C.mobKey(m),C.mobLabel(m)+" · "+m.id]));
      box.append(selectField("Кого создать",n["mob-group"]||"",{"":"Выбери группу",...groups},v=>{n["mob-group"]=v;}),field("Количество мобов",n.count??1,v=>{n.count=v;},{type:"number",min:1,max:512}),selectField("Как появляются",n["spawn-mode"]||"ONCE",{ONCE:"Указанное количество, без пополнения",REFILL:"Поддерживать указанное число живых до конца задания"},v=>{n["spawn-mode"]=v;renderEditor();}));
      if(n["spawn-mode"]==="REFILL")box.append(selectField("До завершения какого задания",n["until-node"]||"",Object.fromEntries([["","Выбери следующее задание"],...d.event.graph.nodes.filter(g=>g.type==="GOAL").map(g=>[g.id,d.event["quest-chain"].find(s=>s["graph-id"]===g.stage)?.message||g.id])]),v=>{n["until-node"]=v;}));
      box.append(node("details",{class:"inline-mob-library"},[node("summary",{text:"Создать или изменить группы мобов"}),mobFields(d)]));
      box.append(node("p",{class:"help",text:"Появление начинается в этом месте последовательности. Для задержки добавь паузу перед ним. Точки этой группы отметишь в игре. Если мобов больше лимита арены, оставшиеся ждут свободного места. Явные появления заменяют автоматическое пополнение всего события."}),button("Настроить группы и точки мобов",()=>{activeStep=3;renderEditor();}));
    } else if(n.type==="REWARD") {n.reward||={delivery:"INVENTORY",table:[],money:0,commands:[]};box.append(stepRewardFields(d,n.reward));}
    else if(n.type==="DELAY")box.append(field("Сколько ждать, секунд",n.seconds??5,v=>{n.seconds=v;},{type:"number",min:1,max:86400}));
    else if(["CONDITION","WAIT_CONDITION"].includes(n.type)) {n.conditions||=C.legacyCondition(n);box.append(conditionFields(n,"conditions"));if(n.type==="WAIT_CONDITION")box.append(field("Срок ожидания, секунд",n["timeout-seconds"]||0,v=>{n["timeout-seconds"]=v;renderEditor();},{type:"number",min:0,max:86400,help:"0 — до конца события. При отдельном сроке подключи выход «Время истекло» в схеме."}));}
    else if(n.type==="SET_VARIABLE") {
      box.append(field("Ключ переменной",n["variable-key"]||"quest.value",v=>{n["variable-key"]=v.trim();}),selectField("Что сделать со значением",n["variable-operation"]||"SET",{SET:"Установить значение",ADD:"Прибавить число",REMOVE:"Удалить переменную"},v=>{n["variable-operation"]=v;if(v==="ADD")n["variable-value"]=Number(n["variable-value"])||0;renderEditor();}));
      if(n["variable-operation"]!=="REMOVE") {const type=typeof n["variable-value"];box.append(selectField("Тип значения",type,{number:"Число",string:"Текст",boolean:"Да / нет"},v=>{n["variable-value"]=v==="number"?0:v==="boolean"?false:"";renderEditor();}));if(type==="boolean")box.append(choices("Значение",n["variable-value"]?"YES":"NO",{YES:"Да",NO:"Нет"},v=>{n["variable-value"]=v==="YES";}));else box.append(field("Значение",n["variable-value"]??0,v=>{n["variable-value"]=v;},{type:type==="number"?"number":"text",min:-1e9,max:1e9,step:"any"}));}
    }
    if(n.type!=="GOAL")box.append(field("Сообщение игроку при входе в шаг",n.message||"",v=>{n.message=v;},{textarea:true,help:"Необязательно, цвет через &."}));
    return box;
  }

  function renderEditor() {
    const d = current(), container = $("editor"); container.replaceChildren(); $("empty").hidden = !!d; container.hidden = !d;
    if (!d) return;
    C.extend(d);editState(d);
    const e = d.event, heading = node("div", { class: "editor-head" });
    const headingText = node("div", {}, [node("div", { class: "scope-label", text: e.scope==="UNSET"?"МЕСТО ПРОВЕДЕНИЯ НЕ ВЫБРАНО":e.type==="ISLAND_WAR"?"ВОЙНА ОСТРОВОВ · SKYBOUND":e.scope === "GLOBAL" ? "ОБЩЕЕ СОБЫТИЕ · БЕЗ АРЕНЫ" : "СЦЕНАРИЙ НА АРЕНЕ" }), node("h2", { text: e["display-name"], tabindex: "-1", id: "scenario-heading" }), node("div", { id: "summary", class: "summary" })]);
    const actions = node("div", { class: "actions" }, [button("Копия варианта", () => { const copy = C.clone(d); copy.id = C.uniqueId(d.id, drafts); copy.event["display-name"] += " — вариант"; drafts.push(copy); selected = copy.id; persist(); render(); }), button("Удалить", () => { const previous = C.clone(drafts), was = selected; drafts = drafts.filter(item => item !== d); selected = drafts[0]?.id || ""; persist(); render(); notify("Вариант удалён", () => { drafts = previous; selected = was; persist(); render(); }); }, "danger")]);
    actions.prepend(button("Отменить правку",()=>restoreEdit(d,"undo")),button("Вернуть правку",()=>restoreEdit(d,"redo")));
    heading.append(headingText, actions); container.append(heading,versionControls(d), node("div", { id: "validation", class: "error-box", tabindex: "-1", role: "alert", hidden: true }));
    const general = node("div", { class: "fields" });
    general.append(field("Название для игроков", e["display-name"], value => { e["display-name"] = value; $("scenario-heading").textContent = value; }), field("Постоянный ID", d.id, (value, input) => { if (!/^[a-z0-9][a-z0-9_-]{0,47}$/.test(value) || drafts.some(other => other !== d && other.id === value)) { input.value = d.id; notify("Нужен уникальный ID: строчная латиница, цифры, _ или -."); return; } d.id = value; selected = value; history.replaceState(null, "", "#" + value); }, { help: "Не меняй ID ради правки награды или названия" }));
    general.append(selectField("Тип события", e.type, C.TYPES, value => { const scope=e.scope;C.changeType(d,value);if(scope!==e.scope)notify("Для выбранного сценария нужна арена. Место проведения изменено; ID и текущий вариант сохранены.");renderEditor(); }), field("Время всего события, секунд", e["duration-seconds"], value => { e["duration-seconds"] = value; }, { type: "number", min: 1, max: 604800 }));
    general.append(selectField("Место проведения", e.scope, e.type==="ISLAND_WAR"?{ARENA:"На родных островах SkyBound"}:{ ...(e.scope==="UNSET"?{UNSET:"Выбери место проведения"}:{}),ARENA: "На отдельной арене", GLOBAL: "В обычных мирах" }, value => {
      try {C.changeScope(d,value);persist();render();notify("Место проведения изменено. Настройки арены сохранены; проверь, подходят ли цели новому месту.");}
      catch(error){notify(error.message);renderEditor();}
    }));
    if (e.scope === "GLOBAL") general.append(field("Миры, где считать действия", e.worlds.join(", "), value => { e.worlds = value.split(",").map(v => v.trim()).filter(Boolean); }, { wide: true, help: "Имена через запятую. Пусто — все миры. Учитывается выживание." }));
    general.append(field("Минимум игроков", e["min-players"], value => { e["min-players"] = value; }, { type: "number", min: 1, max: 1000 }), field("Максимум игроков", e["max-players"], value => { e["max-players"] = value; }, { type: "number", min: 1, max: 1000 }));
    const basicGroup=(title,help,items)=>node("fieldset",{class:"basic-group"},[node("legend",{text:title}),node("p",{class:"help",text:help}),node("div",{class:"fields"},items)]);
    const basicFields=[...general.children],world=e.scope==="GLOBAL"?basicFields[5]:null;
    general.className="basic-groups";general.replaceChildren(
      basicGroup("1. Что за событие","Задай название и основу механики. Конкретные задания и этапы настроишь дальше, на вкладке «Сценарий».",[basicFields[0],basicFields[2]]),
      basicGroup("2. Где проходит","Арена — отдельная отмеченная локация. Обычные миры — действия игроков без переноса на арену.",[basicFields[4],...(world?[world]:[])]),
      basicGroup("3. Продолжительность и размер группы","Общее время ограничивает всё событие. Минимум игроков нужен для старта, максимум ограничивает число участников.",[basicFields[3],...basicFields.slice(world?6:5)]),
      node("details",{class:"basic-technical"},[node("summary",{text:"Служебный ID события"}),node("p",{class:"help",text:"Используется в командах и файлах. Для обычной настройки менять не нужно."}),basicFields[1]])
    );
    container.append(section("Основное", [node("p",{class:"basic-intro",text:"Сначала определи, что это за событие, где оно проходит и кто участвует. Затем переходи к заданиям на вкладке «Сценарий». Награды и расписание находятся на своих вкладках."}),general, node("p",{class:"help",text:"Прогресс заданий: личный — каждый выполняет цели для себя; общий — действия участников складываются."}), choices("Прогресс этапов", e["quest-progress"], { PLAYER: "Каждый проходит сам", TEAM: "Общая цель участников" }, value => { e["quest-progress"] = value; })]));
    if(e.type!=="ISLAND_WAR"){
      e.admission||={};const admission=e.admission,fields=node("div",{class:"fields"});
      for(const [key,label,max,help] of [["join-window-seconds","Сколько секунд открыт вход после старта",604800,"0 — вход открыт до конца события."],["max-entries","Сколько раз можно войти за одно событие",1000,"0 — без ограничения. Прогресс при повторном входе сохраняется."],["lives","Сколько смертей разрешено за одно событие",1000,"0 — без ограничения. После последней смерти участник выбывает; перезаход жизни не восстанавливает."]])fields.append(field(label,admission[key]||0,v=>{admission[key]=v;},{type:"number",min:0,max,help}));
      const participation=section("Условия участия",[node("p",{class:"help",text:"Определи правила входа и повторного участия. Нули в полях ниже означают отсутствие соответствующего ограничения."}),fields]);if(admission.conditions)participation.append(conditionFields(admission,"conditions",true),button("Убрать дополнительные условия входа",()=>{delete admission.conditions;changed();renderEditor();}));else participation.append(button("Добавить условия входа",()=>{admission.conditions={operator:"ALL",rules:[{fact:"level",compare:"GTE",value:0}]};changed();renderEditor();}));container.append(participation);
    }
    if (e.scope === "GLOBAL") [...container.children].find(el=>el.querySelector("h3")?.textContent==="Условия участия")?.prepend(choices("Как игрок становится участником", e.participation, { AUTO: "Автоматически в выбранных мирах", MANUAL: "По команде /event join" }, value => { e.participation = value; }));
    container.append(section("Оформление и объявления",[disclosure(d,"announcements","Описание для игроков и сообщения о событии",()=>fullEventFields(d,"announcements"))]));
    if(e.type!=="ISLAND_WAR")container.append(puzzleFields(d));
    if(e.type!=="ISLAND_WAR")container.append(window.RiftScenarioEditor.render({d,C,node,button,field,selectField,section,changed,refresh:renderEditor,notify,importScenario:()=>{d._editorMode="graph";$("file").click();},exportScenario:()=>download([d],d.id+".json"),saveScenario:()=>download([d],d.id+".editor.json",true),openSettings:()=>{activeStep=0;renderEditor();},history:{undo:()=>restoreEdit(d,"undo"),redo:()=>restoreEdit(d,"redo"),canUndo:()=>editState(d).undo.length>0,canRedo:()=>editState(d).redo.length>0},editNode:n=>scenarioNodeFields(d,n)}));
    else container.append(section("Сценарий события",[node("p",{text:"Война островов использует правила SkyBound. Выбери участников и параметры на вкладке «Основное», а расписание — на вкладке «Запуск»."})]));
    if(e.type!=="ISLAND_WAR") {
      const actions=node("div",{class:"fields"});
      const enabled=(key,fallback)=>e.mechanics[key]??fallback;
      const toggle=(label,key,fallback)=>choices(label,enabled(key,fallback)?"YES":"NO",{YES:"Да",NO:"Нет"},value=>{e.mechanics[key]=value==="YES";renderEditor();});
      actions.append(toggle("Получать очки за добычу и предметы","resources",e.type==="RESOURCE_RACE"));
      if(C.hasArena(d))actions.append(toggle("Получать очки за PvP-убийства","pvp",e.type==="PVP_ARENA"),toggle("Удерживать отмеченную зону","control",["CAPTURE_POINT","KING_OF_THE_HILL"].includes(e.type)));
      const scores=node("div",{class:"fields span"});
      const scoreField=(label,group,key,def,help,min=0)=>scores.append(field(label,e[group]?.[key]??def,value=>{e[group]||={};e[group][key]=value;},{type:"number",min,max:key==="radius"?256:1000000,help}));
      if(enabled("resources",e.type==="RESOURCE_RACE")){scoreField("Очков за один разрушенный блок","resource-race","default-block-score",1);scoreField("Очков за один подобранный предмет","resource-race","default-item-score",1);}
      if(C.hasArena(d)&&enabled("pvp",e.type==="PVP_ARENA")){scoreField("Очков за убийство игрока","pvp","kill-score",1,"PvP должно быть разрешено в мире сервера.");scoreField("Снять очков за смерть","pvp","death-penalty",0);}
      if(C.hasArena(d)&&enabled("control",["CAPTURE_POINT","KING_OF_THE_HILL"].includes(e.type))){scoreField("Очков за секунду в зоне","control","score-per-second",1);scoreField("Сколько игроков получают очки одновременно","control","max-scoring-players",1,"Центр зоны отметишь в игре.",1);scoreField("Радиус зоны, блоков","control","radius",4,undefined,1);actions.append(choices("Останавливать очки, когда в зоне соперники",e.control?.["contested-stops-scoring"]?"YES":"NO",{YES:"Да",NO:"Нет"},value=>{e.control||={};e.control["contested-stops-scoring"]=value==="YES";}));}
      actions.append(scores,node("p",{class:"muted small span",text:"Включи только нужные дополнительные действия. Их параметры появляются здесь; задачи игрока настраиваются в сценарии."}));
      container.append(section("Дополнительные действия",[node("p",{class:"help",text:"Это дополнительные источники очков и механики события. Основные задачи игрока задаются в сценарии; включай здесь только нужные действия."}),actions,disclosure(d,"scoring","Подробные правила начисления очков",()=>fullEventFields(d,"scoring")),...(e.type==="EXTRACTION"?[disclosure(d,"artifact","Предмет для эвакуации",()=>fullEventFields(d,"extraction"))]:[])]));
    }else container.append(section("Правила войны островов",[node("p",{text:"Участники регистрируют свои острова через меню события. Сердца островов, победа и распределение ресурсов управляются SkyBound и правилами island-war в config.yml, как в игровом визарде. Отдельная арена и порталы не нужны."})]));
    if(e["quest-chain"].some(stage=>stage.objectives.some(goal=>goal.type==="REVIVE_PLAYER")))container.append(choices("Подключена внешняя система возрождения, вызывающая onRevive",e.integrations?.revive?"YES":"NO",{NO:"Нет — цель пока не работает",YES:"Да, интеграция настроена"},value=>{e.integrations||={};e.integrations.revive=value==="YES";}));
    const arena = section("Арена и порталы", [node("p", { class: "muted", text: e.scope==="UNSET"?"Выбери место проведения на первом шаге, чтобы настроить локацию.":e.type==="ISLAND_WAR"?"Событие проходит на существующих островах SkyBound. Размечать арену не нужно.":e.scope === "GLOBAL" ? "Это событие проходит в обычных мирах. Границы, спавны и порталы не требуются." : "Подготовь постройки в мире. После переноса сценария плагин проведёт по точкам: границы объёма → вход → прибытие → выход → спавны → цели. Координаты вводить в браузере не нужно." })]);
    if(C.hasArena(d))arena.append(arenaOptionFields(d),spatialFields(d));
    if (C.hasArena(d)) arena.append(choices("Выход из арены", e["exit-required"] ? "YES" : "NO", { YES: "Через выходной портал", NO: "Можно без портала" }, value => { e["exit-required"] = value === "YES"; if(!e["exit-required"])e["exit-opens-on-complete"]=false;renderEditor(); }), ...(e["exit-required"]?[choices("Когда открывать выход", e["exit-opens-on-complete"] ? "COMPLETE" : "START", { START: "С начала события", COMPLETE: "После выполнения целей" }, value => { e["exit-opens-on-complete"] = value === "COMPLETE"; })]:[]));
    if(C.hasArena(d))arena.append(choices("Естественный спавн мобов в зоне",e["block-natural-spawns"]?"BLOCK":"ALLOW",{ALLOW:"Разрешён",BLOCK:"Запрещён во время события"},value=>{e["block-natural-spawns"]=value==="BLOCK";}));
    arena.append(choices("Обычный дроп мобов сценария",e["vanilla-mob-drops"]===false?"NO":"YES",{YES:"Разрешён",NO:"Отключён — только настроенные награды"},value=>{e["vanilla-mob-drops"]=value==="YES";}));
    if(C.hasArena(d))arena.append(selectField("Куда вернуть после закрытия события",e["return-mode"]||"ORIGIN",{ORIGIN:"К месту входа; если его нет — на спаун",SPAWN:"На спаун сервера"},value=>{e["return-mode"]=value;}));
    arena.append(choices("Навигация к текущей цели",e["navigation-mode"]??(e["navigation-compass"]?"COMPASS":"NONE"),{NONE:"Выключена",COMPASS:"Компас в инвентаре",HUD:"Полоска сверху с направлением и расстоянием"},value=>{e["navigation-mode"]=value;delete e["navigation-compass"];}));
    arena.append(choices("Текст текущего этапа",e["scenario-display"]??"CHAT",{CHAT:"В чат",PANEL:"Постоянная панель справа",BOTH:"Панель и чат"},value=>{e["scenario-display"]=value;}));
    arena.append(choices("Сигнал смены задания",e["stage-notification"]??"DEFAULT",{DEFAULT:"Как в config.yml",NONE:"Выключено",TITLE:"Текст в центре",SOUND:"Только звук",BOTH:"Текст и звук"},value=>{e["stage-notification"]=value;}));
    arena.append(node("p",{class:"help",text:"Панель постоянно показывает текущие сообщения сценария и прогресс без открытия чата. Длинные указания показываются частями, будущие этапы не раскрываются."}));
    arena.append(choices("Книги и дневник",e["hint-display"]??"CHAT",{CHAT:"Обычные книги и чат",JOURNAL:"Дневник на экране",BOTH:"Обычный вид и архив дневника"},value=>{e["hint-display"]=value;}));
    arena.append(node("p",{class:"help",text:"Дневник содержит только найденные записи. Он открывается при чтении личной книги или запросе подсказки; /event journal открывает его повторно. Без принятого ресурспака используются обычные страницы и упрощённая полоска."}));
    container.append(arena);
    if (C.hasArena(d)) {
      container.append(mobFields(d),section("Лимиты и пополнение мобов",[fullSpawnFields(d)]));
      chestSettings(container,d);
    }
    const finish=finalRewardFields(d);
    if(e.type!=="ISLAND_WAR")container.append(section("Завершение и награды", [finish]));
    else container.append(section("Завершение и награды", [node("p", {text:"Победа и передача сердец определяются правилами войны островов SkyBound. Общие награды конструктора здесь не применяются; настрой правила войны в конфигурации сервера."})]));
    if(e.type!=="ISLAND_WAR")container.append(section("Награды за участие и рейтинг",[node("p",{class:"help",text:"Дополнительные итоговые награды. Они не заменяют награды за отдельные задания или убийство босса."}),disclosure(d,"rating-rewards","Участие, места в рейтинге и ограничения выдачи",()=>fullEventFields(d,"rewards"))]));
    const schedule = node("div", { class: "fields" }, selectField("Расписание после включения", e.schedule, { MANUAL: "Вручную", INTERVAL: "Через интервал", RANDOM_INTERVAL: "Случайный интервал этого события", RANDOM_POOL: "Непредсказуемый общий пул", DAILY: "Каждый день", WEEKLY: "Раз в неделю" }, value => { e.schedule = value; if (!e["schedule-time"]) e["schedule-time"] = "18:00"; if (!e["schedule-day"]) e["schedule-day"] = "SATURDAY"; e["random-interval-min-seconds"] ||= 1800; e["random-interval-max-seconds"] ||= 7200; renderEditor(); }));
    if (e.schedule === "RANDOM_INTERVAL") schedule.append(field("Минимальный перерыв, секунд", e["random-interval-min-seconds"], value => { e["random-interval-min-seconds"] = value; }, { type: "number", min: 30 }), field("Максимальный перерыв, секунд", e["random-interval-max-seconds"], value => { e["random-interval-max-seconds"] = value; }, { type: "number", min: 30 }));
    if (e.schedule === "RANDOM_POOL") { const pool = e["random-pool"]; schedule.append(field("Вес события в пуле", pool.weight, value => { pool.weight = value; }, { type: "number", min: 1, max: 10000, help: "Вес 10 выбирается в 10 раз чаще веса 1 среди подходящих событий. Это не число запусков." }), field("Перерыв между запусками этого события, секунд", pool["cooldown-seconds"], value => { pool["cooldown-seconds"] = value; }, { type: "number", min: 1 }), field("Минимум игроков онлайн", pool["min-online"], value => { pool["min-online"] = value; }, { type: "number", min: 1, max: 1000 }), node("p", { class: "muted small span", text: "Каждая проверка может ничего не запустить. Частота проверок, общий шанс, пауза между любыми событиями и дневной предел задаются один раз в config.yml → random-events. Будущий победитель и время заранее не выбираются и не показываются." })); }
    if (e.schedule === "INTERVAL") schedule.append(field("Интервал, секунд", e["interval-seconds"], value => { e["interval-seconds"] = value; }, { type: "number", min: 30 }));
    if (["DAILY", "WEEKLY"].includes(e.schedule)) schedule.append(field("Время сервера", e["schedule-time"], value => { e["schedule-time"] = value; }, { type: "time" }));
    if (e.schedule === "WEEKLY") schedule.append(selectField("День недели", e["schedule-day"], { MONDAY: "Понедельник", TUESDAY: "Вторник", WEDNESDAY: "Среда", THURSDAY: "Четверг", FRIDAY: "Пятница", SATURDAY: "Суббота", SUNDAY: "Воскресенье" }, value => { e["schedule-day"] = value; }));
    container.append(section("Запуск", [schedule]));
    container.append(node("details", {}, [node("summary", { text: "Посмотреть файл сценария" }), node("pre", { id: "json-preview" })]), node("div", { class: "editor-foot" }, [node("p", { text: "Скачивание не запускает и не изменяет события на сервере." }), button("Скачать этот вариант", () => download([d], d.id + ".json"), "primary")]));
    applySteps(container); renderValidation();
  }
  function download(items, name, archive) {
    try { const content = JSON.stringify(archive?C.archive(items):C.bundle(items), null, 2), url = URL.createObjectURL(new Blob([content], { type: "application/json" })); const link = node("a", { href: url, download: name }); document.body.append(link); link.click(); link.remove(); setTimeout(() => URL.revokeObjectURL(url), 1000); notify(archive?"Библиотека сохранена вместе с незавершёнными вариантами.":"Файл подготовлен. Следующий шаг — импорт на сервере."); }
    catch (error) { const invalid = items.find(d => C.validate(d).length); if (invalid) select(invalid.id); const details=$("validation")?.querySelector("details");if(details)details.open=true;$("validation")?.focus(); notify(error.message); }
  }
  function render() { history.replaceState(null, "", "#" + encodeURIComponent(selected)); renderList(); renderEditor(); renderPlan(); document.title = (current()?.event["display-name"] || "Мастер сценариев") + " — VoidRift"; }
  function templates() { $("templates").showModal(); }
  $("new-draft").onclick = templates; $("empty-new").onclick = templates; $("close-templates").onclick = () => $("templates").close();
  C.TEMPLATES.forEach(t => $("template-list").append(button("", () => { const d = C.create(t[0], drafts); drafts.push(d); selected = d.id; activeStep = 0; $("templates").close(); persist(); render(); $("scenario-heading")?.focus(); }, "template")));
  const search=node("input",{type:"search",id:"template-search",placeholder:"Например: босс, PvP, ресурсы, артефакт"});
  const searchLabel=node("div",{class:"field"},[node("label",{for:"template-search",text:"Найти готовый сценарий"}),search]);
  $("template-list").before(searchLabel);
  search.addEventListener("input",()=>{const query=search.value.trim().toLocaleLowerCase("ru");[...$("template-list").children].forEach((button,index)=>{const template=C.TEMPLATES[index];button.hidden=![template[3],template[4],C.TYPES[template[2]]].join(" ").toLocaleLowerCase("ru").includes(query);});});
  [...$("template-list").children].forEach((b, i) => { const t = C.TEMPLATES[i]; b.append(node("span", { text: t[1] === "GLOBAL" ? "БЕЗ АРЕНЫ" : t[2]==="ISLAND_WAR"?"SkyBound":"НА АРЕНЕ" }), node("strong", { text: t[3] }), node("small", { text: t[4] })); });
  $("open-file").onclick = () => $("file").click(); $("export-all").onclick = () => download(drafts, "voidrift-drafts.json");
  $("save-library").onclick=()=>download(drafts,"voidrift-library.editor.json",true);
  const importDialog = node("dialog", { id: "import-choice" }, [node("h2", { text: "В файле есть знакомые ID" }), node("p", { class: "muted", text: "Заменить совпадающие варианты или добавить их как новые копии? Остальные черновики сохранятся." })]);
  function acceptImport(replace) {
    for (const incoming of pendingImport || []) { if(current()?._editorMode==="graph")incoming._editorMode="graph"; const at = drafts.findIndex(d => d.id === incoming.id); if (at >= 0 && replace) drafts[at] = incoming; else { incoming.id = C.uniqueId(incoming.id, drafts); drafts.push(incoming); } selected = incoming.id; }
    pendingImport = null; importDialog.close(); persist(); render(); notify("Черновики загружены. Серверные события не изменены.");
  }
  importDialog.append(node("div", { class: "actions" }, [button("Добавить как варианты", () => acceptImport(false), "primary"), button("Заменить совпавшие", () => acceptImport(true)), button("Отмена", () => { pendingImport = null; importDialog.close(); })])); document.body.append(importDialog);
  if (window.RiftConnection?.available) {
    const actions = document.querySelector(".top .actions");
    actions.append(button("Загрузить с сервера", async () => { try { pendingImport = await window.RiftConnection.load(); if (!pendingImport.length) { notify("На сервере ещё нет черновиков."); return; } if (pendingImport.some(d => drafts.some(old => old.id === d.id))) importDialog.showModal(); else acceptImport(false); } catch (error) { notify("Не загружено: " + error.message); } }));
    const dialog = node("dialog", { id: "server-choice" }, [node("h2", { text: "Сохранить черновик на сервере" }), node("p", { text: "Событие не запускается. При обновлении существующего ID сохраняются совместимые точки. Импорт нового ID не заменяет другие черновики." })]);
    let sending = false;
    const send = async replace => { if (sending) return; sending = true; [...dialog.querySelectorAll("button")].forEach(b => { b.disabled = true; }); try { const result = await window.RiftConnection.send([current()], replace); dialog.close(); notify("Сохранено на сервере: " + result + ". Продолжи привязку в игре."); } catch (error) { dialog.close(); notify("Не отправлено: " + error.message); } finally { sending = false; [...dialog.querySelectorAll("button")].forEach(b => { b.disabled = false; }); } };
    dialog.append(node("div", { class: "actions" }, [button("Добавить новый ID", () => send(false), "primary"), button("Обновить существующий ID", () => send(true)), button("Отмена", () => dialog.close())])); document.body.append(dialog);
  }
  $("file").onchange = async () => { try { const file = $("file").files[0]; if (!file) return; if (file.size > 2 * 1024 * 1024) throw new Error("Файл больше 2 МБ."); pendingImport = C.parse(await file.text()); if (pendingImport.some(d => drafts.some(old => old.id === d.id))) importDialog.showModal(); else acceptImport(false); } catch (error) { pendingImport = null; notify("Файл не загружен: " + error.message); } finally { $("file").value = ""; } };
  window.addEventListener("hashchange", () => { let id; try { id = decodeURIComponent(location.hash.slice(1)); } catch (error) { return; } if (drafts.some(d => d.id === id)) { selected = id; render(); } });
  window.addEventListener("storage", event => { if (event.key === KEY) notify("Библиотека изменена в другой вкладке. Скачай свои правки перед обновлением страницы."); });
  render();
})();
