'use strict';
const find = id => document.getElementById(id);
const all = selector => [...document.querySelectorAll(selector)];
const clamp = (value, min, max) => Math.min(max, Math.max(min, value));
const state = {
  page: 'cast', tab: 'connection', mode: '主屏镜像', source: 'Mac 主屏', quality: '标准',
  dock: true, mouse: false, keyboard: false, focus: false, needsReview: false, held: false,
  zoom: 1, panX: 0, panY: 0, scale: 1, x: null, y: null, px: .18, py: .34,
  scenario: 'live', top: 40, width: 1280, height: 800, bottom: 23, side: 30,
  initialized: false, native: false, sound: true, volume:100, clipboard:false
};
const icons = {
  mouse: '<rect x="6" y="3" width="12" height="18" rx="6"/><path d="M12 3v7M6 10h12"/>',
  keyboard: '<rect x="2" y="5" width="20" height="14" rx="2"/><path d="M6 9h.1m4 0h.1m4 0h.1m4 0h.1M6 13h.1m4 0h.1m4 0h.1m4 0h.1M8 16h8"/>',
  fit: '<path d="M9 4H4v5m11-5h5v5M4 15v5h5m11-5v5h-5"/><rect x="8" y="8" width="8" height="8" rx="1"/>',
  mode: '<rect x="2" y="4" width="14" height="11" rx="2"/><path d="M6 19h7m-4-4v4m9-12h2a2 2 0 012 2v11H10"/>',
  more: '<circle cx="5" cy="12" r="1"/><circle cx="12" cy="12" r="1"/><circle cx="19" cy="12" r="1"/>',
  source: '<rect x="3" y="4" width="18" height="13" rx="2"/><path d="M8 21h8m-4-4v4"/>',
  sound: '<path d="M3 9h4l5-4v14l-5-4H3zM16 9a4 4 0 010 6m2-8a7 7 0 010 10"/>',
  mute: '<path d="M3 9h4l5-4v14l-5-4H3zM16 10l5 5m0-5-5 5"/>',
  quality: '<rect x="3" y="6" width="18" height="12" rx="2"/><path d="M7 9v6m0-3h3m0-3v6m4-6h2a2 2 0 010 6h-2z"/>',
  diagnose: '<path d="M2 13h4l3-7 4 13 3-6h6"/>',
  watch: '<path d="M2 12s4-5 10-5 10 5 10 5-4 5-10 5-10-5-10-5Z"/><circle cx="12" cy="12" r="2"/>',
  deck: '<rect x="3" y="3" width="7" height="7" rx="1"/><rect x="14" y="3" width="7" height="7" rx="1"/><rect x="3" y="14" width="7" height="7" rx="1"/><rect x="14" y="14" width="7" height="7" rx="1"/>',
  mac: '<rect x="3" y="4" width="18" height="13" rx="2"/><path d="m8 10 2 2-2 2m5 0h3m-7 7h6m-3-4v4"/>',
  app: '<rect x="3" y="4" width="18" height="16" rx="2"/><path d="M3 8h18m-7 8 3-3-3-3m3 3h-7"/>',
  close: '<path d="m6 6 12 12M18 6 6 18"/>',
  back: '<path d="m12 5-7 7 7 7M5 12h14"/>',
  desktop: '<rect x="3" y="4" width="18" height="13" rx="2"/><path d="M8 21h8m-4-4v4"/>',
  maximize: '<path d="M9 4H4v5m11-5h5v5M4 15v5h5m11-5v5h-5m3-8 3-3m-3 0h3v3"/>',
  restore: '<rect x="3" y="8" width="13" height="12" rx="2"/><path d="M8 4h12v12"/>',
  sleep: '<path d="M20 15a8 8 0 0 1-11-11 8 8 0 1 0 11 11Z"/>',
  restart: '<path d="M4 12a8 8 0 1 1 2 5m-2-5V6m0 6h6"/>',
  power: '<path d="M12 3v9m5-7a8 8 0 1 1-10 0"/>',
  hide: '<path d="m5 15 7-7 7 7"/>'
};
const iconMarkup=key=>'<svg viewBox="0 0 24 24" aria-hidden="true">'+icons[key]+'</svg>';
function icon(el,key) { el.innerHTML=iconMarkup(key); }
all('[data-icon]').forEach(el => icon(el,el.dataset.icon));
const deckApps={
  'com.apple.finder':'Finder',
  'com.apple.Safari':'Safari',
  'com.apple.TextEdit':'文本编辑'
};
const shortcutOptions={
  source:['来源','source'],sound:['声音','sound'],quality:['画质','quality'],
  diagnose:['诊断','diagnose'],watch:['仅观看','watch'],
  mac:['Mac 操作','mac'],deck:['Control Deck','deck']
};
const appOptions=Object.fromEntries(Object.entries(deckApps).map(([id,label])=>['app:'+id,[label,'app']]));
const knownShortcut=(action)=>Object.prototype.hasOwnProperty.call(shortcutOptions,action) ||
  (typeof action==='string' && /^app:[A-Za-z0-9.-]{1,120}$/.test(action));
const defaultShortcuts=()=>['source','sound','quality'].map(action=>({action,label:''}));
const topModes={auto:'自动',top:'固定上方',side:'仅侧边'};
let shortcuts=defaultShortcuts();
let immersiveTop='auto';
try{
  const saved=JSON.parse(localStorage.getItem('cast-review-shortcuts-v2'));
  if(Array.isArray(saved) && saved.length===3) shortcuts=saved.map((slot,i)=>
    slot && (slot.action==='empty'||knownShortcut(slot.action)) && typeof slot.label==='string' ? slot : defaultShortcuts()[i]);
}catch{}
try{
  const preference=localStorage.getItem('cast-review-immersive-top');
  if(Object.prototype.hasOwnProperty.call(topModes,preference)) immersiveTop=preference;
}catch{}
function topModeOptions() {
  return Object.entries(topModes).map(([value,label])=>
    '<option value="'+value+'"'+(value===immersiveTop?' selected':'')+'>'+label+'</option>').join('');
}
function setImmersiveTop(next) {
  if(!Object.prototype.hasOwnProperty.call(topModes,next)) return;
  immersiveTop=next;
  try{localStorage.setItem('cast-review-immersive-top',next);}catch{}
  render();
}
const notices = {
  waiting: ['正在切换来源', '收到当前来源的首帧后，鼠标和键盘恢复。', '演示首帧'],
  recover: ['USB 连接已断开', '重新连接后，可继续观看与操作。输入已释放。', '重新连接'],
  permission: ['Mac 辅助功能未授权', '仍可观看。在 Mac 系统设置允许 Aico Deck Cast 后，重新连接。', '查看 Mac 状态'],
  screen: ['Mac 录屏未授权', '在 Mac 系统设置允许屏幕与系统音频录制后，开始投屏。', '查看 Mac 状态'],
  focus: ['Mac 编辑焦点已变更', '请在投屏中重新点选编辑位置。之前的输入已停止。', '返回画面选焦点'],
  timeout: ['结果未确认，请检查远端', '队列已暂停。核对 Mac 当前内容后，清除待发输入并重新选焦点。', '已核对，清除待发'],
  legacy: ['Mac 端支持兼容输入', '鼠标和旧版快捷键仍可用。双端升级可启用实时编辑。', '打开手动文本'],
  move: ['未能移入扩展屏', '原来源仍在使用。检查 Mac 主屏、辅助功能和选中窗口后可重试。', '切换来源']
};
const watchAvailable=()=>!['waiting','recover','permission','screen'].includes(state.scenario);
function toggleWatch() {
  if(!watchAvailable()) return;
  setScenario(state.scenario==='watch' ? state.beforeWatch||'live' : 'watch');
}
const allowsControl = () => !['waiting','recover','watch','permission','screen'].includes(state.scenario);
function sizeStage() {
  const video = find('picture');
  const [w, h] = find('ratio').value.split(':').map(Number);
  const keyboard = find('keyboard');
  const available = state.height - (state.keyboard ? keyboard.offsetHeight : 0);
  const width = Math.round(Math.min(state.width, available * w / h));
  const height = Math.round(Math.min(available, state.width * h / w));
  const left = Math.floor((state.width - width) / 2);
  const centerY = Math.floor((available - height) / 2);
  const endBar = available - height - centerY;
  const immersive=find('immersive').checked;
  const policy=immersive?immersiveTop:'auto';
  state.top=immersive?0:40;
  const dock=find('dock');
  const count=dock.querySelectorAll('button:not([hidden])').length;
  const dockWidth=count*54;
  const dockHeight=count*48;
  const bottomReserve=state.keyboard?0:state.bottom;
  const topNeed=state.top+56;
  const delta=Math.max(0,topNeed-centerY);
  const topFits=dockWidth+12<=state.width-state.side*2 && available-bottomReserve>=topNeed;
  const topBlack=topFits && (centerY>=topNeed ||
    (!state.keyboard&&left===0&&centerY>0&&endBar-delta>=bottomReserve));
  const sideFits=available-state.top-bottomReserve>=dockHeight+10;
  const sideBlack=sideFits&&left>=state.side+54+12;
  let y=centerY;
  let anchor='上侧悬浮';
  let dx=state.width-state.side-dockWidth-6;
  let dy=state.top+4;
  let vertical=false;
  if(policy!=='side'&&topBlack) {
    anchor=delta?'顶部黑边 · 最小纵移 '+delta+' px':'顶部黑边';
    y+=delta;
    dx=(state.width-dockWidth)/2;
  } else if(policy==='top'&&topFits) {
    anchor='固定上方 · 悬浮';
    dx=(state.width-dockWidth)/2;
  } else if(sideBlack||(policy==='side'&&sideFits)) {
    anchor=sideBlack?'右侧黑边':'右侧悬浮';
    vertical=true;
    dy=Math.max(state.top+6,Math.floor((available-dockHeight)/2));
    dx=sideBlack?Math.floor((state.width-left+state.width-state.side-54)/2):state.width-state.side-54-6;
  } else if(policy==='side') {
    anchor='右侧横排悬浮';
    dy=Math.max(state.top+4,available-bottomReserve-54);
  }
  state.rect={left,y,width,height,available,dx,dy,vertical,dockWidth,dockHeight};
  Object.assign(video.style, {left: left+'px', top: y+'px', width: width+'px', height: height+'px'});
  const sampleWidth = Math.min(width,Math.max(0,height-31)*1200/720);
  const sampleHeight = sampleWidth*720/1200;
  Object.assign(find('sourceClip').style,{
    left:(width-sampleWidth)/2+'px',top:(31+(height-31-sampleHeight)/2)+'px',
    width:sampleWidth+'px',height:sampleHeight+'px'
  });
  video.hidden = ['waiting','recover','screen'].includes(state.scenario);
  dock.classList.toggle('vertical', vertical);
  dock.style.left = dx+'px'; dock.style.top = dy+'px';
  const handle = find('handle');
  handle.style.left = (vertical ? dx : dx+dockWidth-48)+'px';
  handle.style.top = dy+'px';
  const drawer=find('drawer');
  const drawerTop=vertical||dy>available/2?Math.max(64,state.top+8):Math.max(64,dy+56);
  drawer.style.top=drawerTop+'px';
  drawer.style.right=(vertical?Math.max(96,state.width-dx+8):96)+'px';
  const drawerBottom=dy>available/2&&!vertical?available-dy+8:Math.max(state.bottom+8,38);
  drawer.style.maxHeight=Math.max(0,available-drawerTop-drawerBottom)+'px';
  find('geometry').textContent = width+' × '+height+' · '+anchor+' · x '+left+', y '+y;
  find('guideLayer').querySelector('.top').style.height = state.top+'px';
  find('guideLayer').querySelector('.top').hidden = !state.top;
  placeMouse();
  transform();
}
function transform() {
  const {width, height} = state.rect;
  state.panX = clamp(state.panX, width * (1-state.zoom), 0);
  state.panY = clamp(state.panY, height * (1-state.zoom), 0);
  find('remote').style.transform = 'translate('+state.panX+'px,'+state.panY+'px) scale('+state.zoom+')';
}
function defaultView() {
  state.zoom = 1; state.panX = 0; state.panY = 0;
  if (state.rect) transform();
}
function releaseMouse(message) {
  const gesture=mouseGesture;
  const wasHeld=state.held;
  mouseGesture=null;
  state.held=false;
  demoSelection=undefined;
  if (gesture && mouseControl.hasPointerCapture(gesture.id)) mouseControl.releasePointerCapture(gesture.id);
  all('[data-mouse][data-down]').forEach(zone=>zone.removeAttribute('data-down'));
  if(message || wasHeld) reportMouse(message || '按键已释放');
}
function placeMouse() {
  const {left, available, dx, dy, vertical, dockWidth, dockHeight} = state.rect;
  const mouse=find('mouse');
  if(mouse.hidden) return;
  const minX=state.side+6, minY=state.top+4;
  const maxX=state.width-state.side-mouse.offsetWidth-6;
  const maxY=available-(state.keyboard?0:state.bottom)-mouse.offsetHeight-6;
  const parked=left-state.side>=mouse.offsetWidth+12;
  let x=clamp(state.x??(parked?minX:maxX-18),minX,maxX);
  let y=clamp(state.y??(maxY-28),minY,maxY);
  const w=mouse.offsetWidth,h=mouse.offsetHeight;
  const dw=state.dock?(vertical?54:dockWidth):48;
  const dh=state.dock?(vertical?dockHeight:48):48;
  const dockX=state.dock||vertical?dx:dx+dockWidth-48;
  if(x<dockX+dw+4 && x+w>dockX-4 && y<dy+dh+4 && y+h>dy-4) {
    const candidates=[[dockX-w-4,y],[dockX+dw+4,y],[x,dy-h-4],[x,dy+dh+4]]
      .filter(([cx,cy])=>cx>=minX&&cx<=maxX&&cy>=minY&&cy<=maxY);
    candidates.sort(([ax,ay],[bx,by])=>Math.hypot(ax-x,ay-y)-Math.hypot(bx-x,by-y));
    if(candidates.length) [x,y]=candidates[0];
  }
  mouse.style.left=x+'px';mouse.style.top=y+'px';
  find('mouseStatus').style.left=x+'px';
  find('mouseStatus').style.top=(y+h+34<=available-state.bottom?y+h+5:y-30)+'px';
}
function updateFocus() {
  const target = find('remoteText');
  target.classList.toggle('show', state.keyboard || state.initialized);
  target.classList.toggle('bound', state.focus);
  find('focusStatus').textContent = state.needsReview ? '队列暂停 · 请核对远端' : state.focus ? 'Mac 编辑焦点已就绪' : '请点一下 Mac 编辑位置';
  find('localInput').disabled = state.needsReview || state.scenario === 'legacy';
}
function render() {
  find('reviewTopMode').value=immersiveTop;
  find('reviewTopMode').disabled=!find('immersive').checked;
  if(find('toolTopMode')) find('toolTopMode').value=immersiveTop;
  find('stage').dataset.material=find('material').value;
  const sample=find('sample').value;
  find('remote').dataset.sample=sample;
  find('sourceClip').hidden=sample!=='photo';
  find('demoDocument').hidden=sample==='photo';
  find('mouseStatus').hidden=!state.mouse;
  if(!state.mouse) find('demoMenu').hidden=true;
  renderShortcuts();
  find('dock').hidden = !state.dock;
  find('handle').hidden = state.dock;
  find('mouse').hidden = !state.mouse;
  find('cursor').style.display = state.mouse ? 'block' : 'none';
  find('cursor').style.left=state.px*100+'%';
  find('cursor').style.top=state.py*100+'%';
  find('keyboard').hidden = !state.keyboard;
  find('guideLayer').hidden = !find('guides').checked;
  const nextMode = state.mode === '独立扩展屏' ? '镜像' : '扩展';
  find('mode').setAttribute('aria-label','切换到'+nextMode);
  find('mode').querySelector('span').textContent = nextMode;
  for (const name of ['mouse','keyboard','mode']) {
    const button = find('dock').querySelector('[data-action="'+name+'"]');
    button.disabled = !allowsControl();
    if (name !== 'mode') button.classList.toggle('is-active',state[name]);
  }
  find('watchBadge').hidden=state.scenario!=='watch';
  refreshControlValues();
  const notice = find('notice');
  const details = notices[state.needsReview && state.scenario === 'live' ? 'timeout' : state.scenario];
  notice.hidden = !details;
  if (details) {
    notice.querySelector('strong').textContent = details[0];
    notice.querySelector('p').textContent = details[1];
    find('resolve').textContent = details[2];
  }
  notice.classList.toggle('compact', !['waiting','recover','screen'].includes(state.scenario));
  updateFocus();
  sizeStage();
}
function setScenario(value) {
  if(value==='watch' && state.scenario!=='watch') state.beforeWatch=state.scenario;
  state.scenario = value;
  find('scenario').value = value;
  if (value !== 'live') {
    releaseMouse();
    lastTap=null;
    state.focus = false;
    clearComposition();
  }
  if (!allowsControl()) {
    closeKeyboard();
    state.mouse = false;
  }
  if (value === 'timeout') {
    state.needsReview = true;
    if (!state.keyboard) openKeyboard();
  }
  if (value === 'focus' && !state.keyboard) openKeyboard();
  render();
}
function closeKeyboard() {
  state.keyboard = false; state.focus = false;
  clearComposition();
  for (const el of all('[data-key][aria-pressed]')) el.setAttribute('aria-pressed','false');
  find('functionKeys').hidden = true;
  if (state.viewportBeforeIME) {
    Object.assign(state,state.viewportBeforeIME);
    state.viewportBeforeIME = null;
  }
}
function openKeyboard() {
  if (state.scenario === 'legacy') return showDrawer('旧版兼容');
  releaseMouse();
  state.mouse = false;
  state.viewportBeforeIME = {zoom:state.zoom,panX:state.panX,panY:state.panY};
  defaultView();
  state.keyboard = true;
  state.initialized = true;
}
function switchSource(mode, label) {
  releaseMouse();
  closeKeyboard();
  state.mode = mode; state.source = label;
  defaultView();
  find('sourceTitle').textContent=label;
  find('written').textContent = '';
  state.initialized = false;
  setScenario('waiting');
}
function clearComposition() {
  find('preedit').textContent = ''; find('localInput').value = '';
}
function bindFocus() {
  if (!state.keyboard || state.needsReview || !allowsControl()) return;
  if (state.scenario === 'focus') setScenario('live');
  state.focus = true;
  updateFocus();
  find('localInput').focus({preventScroll:true});
}
function commit(text) {
  if (!state.focus || state.needsReview || !allowsControl()) {
    if (!state.needsReview) find('focusStatus').textContent = '请先点远端编辑位置 · 已暂停';
    return;
  }
  find('written').textContent += text;
  clearComposition();
}
function edit(key) {
  if (!state.focus || state.needsReview) return;
  if (key === '退格') {
    if (find('preedit').textContent) {
      find('preedit').textContent = [...find('preedit').textContent].slice(0,-1).join('');
    } else {
      const target = find('written');
      const segments = typeof Intl.Segmenter === 'function'
        ? [...new Intl.Segmenter('zh',{granularity:'grapheme'}).segment(target.textContent)].map(part=>part.segment)
        : Array.from(target.textContent);
      target.textContent = segments.slice(0,-1).join('');
    }
    return;
  }
  find('focusStatus').textContent = '已派发 · '+key;
}
function action(name) {
  if (name === 'mouse' && allowsControl()) {
    state.mouse = !state.mouse;
    if (state.mouse) {
      closeKeyboard();
      if(!find('mouseStatus').textContent) reportMouse('左键跟手拖拽 · 下半区移动浮窗');
    }
    else {releaseMouse();lastTap=null;}
    find('cursor').style.display = state.mouse ? 'block':'none';
  } else if (name === 'keyboard' && allowsControl()) {
    if (state.keyboard) closeKeyboard();
    else openKeyboard();
  } else if (name === 'fit') defaultView();
  else if (name === 'mode' && allowsControl()) {
    const mode = state.mode === '独立扩展屏' ? '主屏镜像' : '独立扩展屏';
    switchSource(mode,mode);
  } else if (name === 'menu') showDrawer('操作中心');
  else if (name === 'hide') state.dock = false;
  render();
}
document.addEventListener('click',event => {
  const button = event.target.closest('button');
  if (!button) return;
  if (button.dataset.action) action(button.dataset.action);
  if (button.dataset.page) page(button.dataset.page);
  if (button.dataset.drawer) showDrawer(button.dataset.drawer);
  if (button.dataset.system) { state.tab=button.dataset.system; page('system'); }
  if (button.dataset.source) { find('drawer').hidden=true; switchSource(button.dataset.source,button.textContent); }
  if (button.id==='watchToggle') toggleWatch();
  if (button.dataset.mac && allowsControl()) {
    find('macActionStatus').textContent='已选择「'+button.textContent+'」';
  }
  if (button.dataset.power && allowsControl()) {
    state.pendingPower=button.textContent;
    showDrawer('Mac 确认');
  }
  if (button.dataset.copy) find('clipboardStatus').textContent = '原型演示 · '+button.dataset.copy;
  if (button.dataset.quality) { state.quality=button.dataset.quality; refreshControlValues(); }
  if (button.dataset.word) commit(button.dataset.word);
  if (button.dataset.letter) commit(button.dataset.letter);
  if (button.dataset.slot !== undefined) runShortcut(Number(button.dataset.slot));
  if (button.dataset.materialChoice) {
    find('material').value=button.dataset.materialChoice;
    page('cast');
    if(!state.mouse) action('mouse');
  }
  if (button.dataset.key) {
    if (button.hasAttribute('aria-pressed')) button.setAttribute('aria-pressed',button.getAttribute('aria-pressed')!=='true');
    else edit(button.dataset.key);
  }
});
find('handle').onclick = () => {state.dock=true;render();find('dock').querySelector('button:not(:disabled)').focus();};
find('closeKeyboard').onclick = () => {closeKeyboard();render();};
find('remoteText').onclick = bindFocus;
find('remoteText').onkeydown = event => {if(event.key==='Enter') bindFocus();};
find('cancelComposition').onclick = clearComposition;
find('backspace').onclick = () => edit('退格');
find('fn').onclick = () => {find('functionKeys').hidden=!find('functionKeys').hidden;sizeStage();};
find('functionKeys').innerHTML = Array.from({length:12},(_,i)=>'<button data-key="F'+(i+1)+'">F'+(i+1)+'</button>').join('');
find('keys').innerHTML = [...'abcdef'].map(key=>'<button data-letter="'+key+'">'+key+'</button>').join('')+
  '<button id="composeDemo">拼音 ni</button>';
find('composeDemo').onclick = () => {find('preedit').textContent='ni';};
find('localInput').addEventListener('compositionend',event=>commit(event.data));
find('localInput').addEventListener('beforeinput',event => {
  if (event.isComposing || event.inputType==='insertCompositionText') return;
  if (event.inputType==='insertText' && event.data) {event.preventDefault();commit(event.data);}
  if (event.inputType==='deleteContentBackward') {event.preventDefault();edit('退格');}
});
find('resolve').onclick = () => {
  const value = state.scenario;
  if (value==='permission' || value==='screen') return page('mac');
  if (value==='recover') return setScenario('waiting');
  if (value==='legacy') return showDrawer('旧版兼容');
  if (value==='move') return showDrawer('来源');
  if (value==='timeout' || (value==='live' && state.needsReview)) state.needsReview=false;
  setScenario('live');
};
for (const id of ['ratio','immersive','guides','material','sample']) find(id).onchange=()=>{if(id==='ratio')defaultView();render();};
find('reviewTopMode').onchange=event=>setImmersiveTop(event.target.value);
find('scenario').onchange = event => setScenario(event.target.value);
find('native').onclick = () => {
  state.native=!state.native;
  find('native').setAttribute('aria-pressed',state.native);
  scaleStage();
};
const mouseControl = find('mouse');
const demoLines = all('#demoText p span');
let mouseGesture;
let lastTap;
let demoSelection;

function reportMouse(message) {
  find('mouseStatus').textContent = message;
}

function setMark(start, end) {
  for (let i = 0; i < demoLines.length; i++) {
    const line = demoLines[i];
    const text = line.textContent;
    const from = clamp(Math.min(start, end)-i*100,0,text.length);
    const to = clamp(Math.max(start, end)-i*100,0,text.length);
    if (to === from) {
      if (line.querySelector('mark')) line.textContent = text;
      continue;
    }
    const mark = document.createElement('mark');
    mark.textContent = text.slice(from,to);
    line.replaceChildren(text.slice(0,from),mark,text.slice(to));
  }
}

function cursorIndex() {
  const picture = find('picture').getBoundingClientRect();
  const x = picture.left+state.px*picture.width;
  const y = picture.top+state.py*picture.height;
  let nearest = 0;
  let distance = Infinity;
  for (let i=0;i<demoLines.length;i++) {
    const box=demoLines[i].getBoundingClientRect();
    const delta=Math.abs(y-(box.top+box.bottom)/2);
    if(delta<distance){distance=delta;nearest=i;}
  }
  const line=demoLines[nearest];
  const box=line.getBoundingClientRect();
  return nearest*100 + Math.round(clamp((x-box.left)/Math.max(box.width,1),0,1)*line.textContent.length);
}

function movePointer(dx,dy) {
  state.px=clamp(state.px+dx/state.rect.width,0,.985);
  state.py=clamp(state.py+dy/state.rect.height,0,.975);
  find('cursor').style.left=state.px*100+'%';
  find('cursor').style.top=state.py*100+'%';
  if(state.held && demoSelection!==undefined) setMark(demoSelection,cursorIndex());
}

function scrollDemo(dx,dy) {
  if (!dx && !dy) return;
  find('demoText').scrollBy({left:dx*1.35,top:dy*1.35});
  const horizontal=dx?(dx>0?'右':'左'):'';
  const vertical=dy?(dy>0?'下':'上'):'';
  reportMouse('向'+vertical+horizontal+'滚动');
}

function moveFloat(dx,dy) {
  state.x=mouseControl.offsetLeft+dx;
  state.y=mouseControl.offsetTop+dy;
  placeMouse();
}

function tapMouse(kind) {
  if (kind === 'left') find('demoMenu').hidden=true;
  if (kind === 'left') {
    const now=performance.now();
    const double=lastTap && now-lastTap.time<400 && Math.hypot(state.px-lastTap.x,state.py-lastTap.y)<.012;
    lastTap=double?null:{time:now,x:state.px,y:state.py};
    const index=cursorIndex();
    setMark(index,double?index+5:index);
    reportMouse(double?'左键双击':'左键单击');
  } else if(kind==='right') {
    lastTap=null;
    const menu=find('demoMenu');
    menu.hidden=false;
    menu.style.left=clamp(state.rect.width*state.px,0,state.rect.width-menu.offsetWidth)+'px';
    menu.style.top=clamp(state.rect.height*state.py,0,state.rect.height-menu.offsetHeight)+'px';
    reportMouse('右键单击');
  }
}

mouseControl.addEventListener('pointerdown',event => {
  const zone=event.target.closest('[data-mouse]');
  if (event.button!==0 || !zone || !state.mouse || !allowsControl()) return;
  if (mouseGesture) {releaseMouse('触点变化 · 左键释放'); return;}
  const origin=[event.clientX,event.clientY];
  mouseGesture={id:event.pointerId,zone,origin,last:origin,moved:false};
  mouseControl.setPointerCapture(event.pointerId);
  zone.setAttribute('data-down','');
  find('demoMenu').hidden=true;
});
mouseControl.addEventListener('pointermove',event => {
  const g=mouseGesture;
  if(!g || g.id!==event.pointerId) return;
  const kind=g.zone.dataset.mouse;
  const offset=[(event.clientX-g.origin[0])/state.scale,(event.clientY-g.origin[1])/state.scale];
  if(!g.moved && Math.hypot(...offset)<7) return;
  const dx=(event.clientX-g.last[0])/state.scale;
  const dy=(event.clientY-g.last[1])/state.scale;
  if(!g.moved) {
    g.moved=true;
    lastTap=null;
    if(kind==='left') {
      state.held=true;
      demoSelection=cursorIndex();
    }
  }
  g.last=[event.clientX,event.clientY];
  if(kind==='left') {
    moveFloat(dx,dy);
    movePointer(dx,dy);
    reportMouse('左键按住 · 浮窗跟手拖拽');
  } else if(kind==='grip'||kind==='body') {
    moveFloat(dx,dy);
    reportMouse('移动浮窗');
  } else if(kind==='wheel') {
    scrollDemo(dx,dy);
  }
});
mouseControl.addEventListener('pointerup',event=>{
  const g=mouseGesture;
  if(!g || g.id!==event.pointerId) return;
  const wasDragging=state.held;
  releaseMouse(wasDragging?'左键已释放 · 保留选区':'');
  if (!g.moved) tapMouse(g.zone.dataset.mouse);
});
for(const name of ['pointercancel','lostpointercapture']){
  mouseControl.addEventListener(name,event=>{
    if(mouseGesture?.id===event.pointerId) releaseMouse('输入已取消 · 按键释放');
  });
}
mouseControl.addEventListener('click',event=>{
  const zone=event.target.closest('[data-mouse]');
  if(zone && event.detail===0 && state.mouse) tapMouse(zone.dataset.mouse);
});
find('wheel').addEventListener('wheel',event=>{
  event.preventDefault();
  if(!state.held) scrollDemo(event.deltaX,event.deltaY);
},{passive:false});
find('stage').addEventListener('pointerdown',event=>{
  if(!mouseGesture || mouseGesture.id===event.pointerId) return;
  releaseMouse('触点变化 · 左键释放');
  lastTap=null;
  event.stopPropagation();
},true);
const contact = new Map();
let gesture;
const picture = find('picture');
picture.addEventListener('pointerdown',event => {
  if (event.target.closest('.remote-text') && contact.size===0) return;
  const r=picture.getBoundingClientRect();
  contact.set(event.pointerId,[(event.clientX-r.left)/state.scale,(event.clientY-r.top)/state.scale]);
  picture.setPointerCapture(event.pointerId);
  if (contact.size===2) {
    releaseMouse();
    gesture={...metrics(),mode:null};
  } else if (contact.size>2 && gesture) gesture.mode='cancel';
});
function metrics() {
  const [a,b] = contact.values();
  return {x:(a[0]+b[0])/2,y:(a[1]+b[1])/2,d:Math.hypot(a[0]-b[0],a[1]-b[1])};
}
function zoomAt(next,x,y) {
  const ratio = next/state.zoom;
  state.panX = x-(x-state.panX)*ratio; state.panY=y-(y-state.panY)*ratio;
  state.zoom=next;transform();
}
picture.addEventListener('pointermove',event => {
  if (!contact.has(event.pointerId)) return;
  const r=picture.getBoundingClientRect();
  contact.set(event.pointerId,[(event.clientX-r.left)/state.scale,(event.clientY-r.top)/state.scale]);
  if (!gesture || contact.size!==2 || gesture.mode==='cancel') return;
  const now=metrics();
  const delta=Math.abs(now.d-gesture.d);
  const move=Math.hypot(now.x-gesture.x,now.y-gesture.y);
  if (!gesture.mode && Math.max(delta,move)<10) return;
  const mode=gesture.mode || (delta>=move?'pinch':state.zoom>1?'pan':'scroll');
  if (mode==='pinch') zoomAt(clamp(state.zoom*(now.d/Math.max(gesture.d,1)),1,3),now.x,now.y);
  if (mode==='pan') {state.panX+=now.x-gesture.x;state.panY+=now.y-gesture.y;transform();}
  if (mode==='scroll') find('geometry').textContent='FIT · 远端滚动预览 · '+(now.y-gesture.y>0?'下':'上');
  gesture={...now,mode};
});
function clearContact(event) {
  contact.delete(event.pointerId);
  if (gesture) gesture.mode='cancel';
  if (!contact.size) gesture=null;
}
picture.addEventListener('pointerup',clearContact);
picture.addEventListener('pointercancel',clearContact);
picture.addEventListener('wheel',event=>{
  if (!event.ctrlKey && !event.altKey) return;
  event.preventDefault();
  const r=picture.getBoundingClientRect();
  zoomAt(clamp(state.zoom*Math.exp(-event.deltaY*.008),1,3),(event.clientX-r.left)/state.scale,(event.clientY-r.top)/state.scale);
},{passive:false});
window.addEventListener('blur',()=>releaseMouse());
document.addEventListener('visibilitychange',()=>{if(document.hidden)releaseMouse();});
window.addEventListener('keydown',event=>{
  if(event.key!=='Escape') return;
  if (!find('drawer').hidden) find('drawer').hidden = true;
  else if(state.keyboard){ closeKeyboard(); render(); }
  else if(state.mouse) action('mouse');
});
const button = (label,attrs='') => '<button '+attrs+'>'+label+'</button>';
const sourceRows = [
  ['Mac 主屏','主屏镜像'],['Pro 8 扩展屏','独立扩展屏'],
  ...Object.values(deckApps).map(label=>[label+' · 测试窗口','应用窗口'])
];
function renderShortcuts() {
  all('[data-slot]').forEach(el=>{
    const slot=Number(el.dataset.slot);
    const {action,label}=shortcuts[slot];
    el.hidden=action==='empty';
    if(el.hidden) return;
    const [name,graphic]=shortcutOptions[action]||appOptions[action]||['应用失效','app'];
    const iconName=action==='sound'&&!state.sound?'mute':graphic;
    const caption=label||(action==='sound'&&!state.sound?'静音':action==='deck'?'控制台':action==='mac'?'Mac':name);
    const span=el.querySelector('span');
    if(span.textContent!==caption) span.textContent=caption;
    el.title=(label?label+' · ':'')+name;
    el.setAttribute('aria-label','快捷键 '+(slot+1)+' · '+el.title);
    el.disabled=(action==='sound'&&['waiting','recover','screen'].includes(state.scenario)) ||
      (action==='watch'&&!watchAvailable())||
      (action.startsWith('app:')&&(!appOptions[action]||!allowsControl()));
    el.classList.toggle('is-active',(action==='watch'&&state.scenario==='watch')||(action==='sound'&&!state.sound));
    const glyph=el.querySelector('i');
    if(glyph.dataset.icon!==iconName){glyph.dataset.icon=iconName;icon(glyph,iconName);}
  });
}
function runShortcut(index) {
  const {action}=shortcuts[index];
  const destinations={source:'来源',quality:'画质',diagnose:'诊断',mac:'Mac 操作'};
  if(action==='sound') {state.sound=!state.sound;renderShortcuts();refreshControlValues();}
  else if(action==='watch') toggleWatch();
  else if(destinations[action]) showDrawer(destinations[action]);
  else if(action==='deck') {state.tab='deck';page('system');}
  else if(appOptions[action]&&allowsControl()) {
    find('drawer').hidden=true;
    switchSource('应用窗口',appOptions[action][0]+' · 测试窗口');
  }
}
function shortcutForm() {
  const option=(key,name,value)=>'<option value="'+key+'"'+(key===value?' selected':'')+'>'+name+'</option>';
  const appNames=Object.entries(deckApps).map(([id,name])=>['app:'+id,name]);
  const fields=shortcuts.map(({action},i)=>{
    const builtins=Object.entries(shortcutOptions).map(([key,[name]])=>option(key,name,action)).join('');
    const apps=appNames.map(([key,name])=>option(key,name,action)).join('');
    const missing=action.startsWith('app:')&&!appOptions[action]?option(action,'应用已不可用',action):'';
    return '<div class="shortcut-row"><label for="shortcut-action-'+i+'">快捷键 '+(i+1)+'</label>'+
      '<select id="shortcut-action-'+i+'">'+option('empty','留空',action)+
      '<optgroup label="Cast 与 Mac">'+builtins+'</optgroup><optgroup label="Control Deck 应用 · 原型示例">'+apps+missing+'</optgroup></select>'+
      '<input id="shortcut-label-'+i+'" aria-label="快捷键 '+(i+1)+' 的显示名" maxlength="4" placeholder="短名（选填）"></div>';
  }).join('');
  return '<p class="shortcut-hint">留空位置自动收起，可在这里重新分配。</p><form id="shortcutForm" class="drawer-stack">'+fields+'</form>';
}
function saveShortcutSettings() {
  shortcuts=shortcuts.map((_,i)=>({action:find('shortcut-action-'+i).value,label:find('shortcut-label-'+i).value.trim()}));
  try{localStorage.setItem('cast-review-shortcuts-v2',JSON.stringify(shortcuts));}catch{}
  find('drawer').hidden=true;
  render();
  find('dock').querySelector('[data-action="menu"]').focus();
}
const qualityOptions=['省资源','标准','文字优先','自动'];
function qualityButtons(style='') {
  return qualityOptions.map(value=>button(value,style+' data-quality="'+value+'" aria-pressed="'+(state.quality===value)+'"')).join('');
}
function soundControls() {
  return button(state.sound?'声音开启':'已静音','class="wide" id="soundToggle" aria-pressed="'+state.sound+'"')+
    '<label class="volume" for="volume"><span>接收音量</span><output id="volumeValue" for="volume">'+state.volume+'%</output>'+
    '<input id="volume" type="range" min="0" max="100" value="'+state.volume+'"></label>';
}
function refreshControlValues() {
  const status=find('centerStatus');
  if(status) status.textContent=state.source+' · USB · '+state.quality+(state.scenario==='watch'?' · 仅观看':'');
  const watch=find('watchToggle');
  if(watch) {
    watch.setAttribute('aria-checked',state.scenario==='watch');
    watch.disabled=!watchAvailable();
  }
  all('#drawer [data-quality]').forEach(key=>key.setAttribute('aria-pressed',key.dataset.quality===state.quality));
  const sound=find('soundToggle');
  if(sound) {
    sound.textContent=state.sound?'声音开启':'已静音';
    sound.setAttribute('aria-pressed',state.sound);
  }
  const volume=find('volumeValue');
  if(volume) volume.textContent=state.volume+'%';
}
function controlCenter() {
  const drawerButton=(label,action=label)=>button(label,'data-drawer="'+action+'"');
  const section=(name,control)=>'<section class="control-group"><h3>'+name+'</h3>'+control+'</section>';
  const tiles=(...keys)=>'<div class="control-actions">'+keys.join('')+'</div>';
  return '<p id="centerStatus" class="statusline">'+state.source+' · USB · '+state.quality+'</p><div class="control-grid">'+
    section('画面',button('切换来源','class="wide" data-drawer="来源"')+tiles(qualityButtons()))+
    section('声音',soundControls())+
    section('输入与显示',
      button('<span>仅观看</span><span class="switch-track" aria-hidden="true"></span>',
        'id="watchToggle" class="switch-row" role="switch" aria-checked="'+(state.scenario==='watch')+'"')+
      tiles(drawerButton('键盘／剪贴板'),drawerButton('Mac 操作'),drawerButton('工具设置')))+
    section('连接与快捷键',tiles(drawerButton('编辑快捷栏'),drawerButton('诊断'),
      button('Control Deck','data-system="deck"'),button('连接状态','data-system="connection"')))+
    '</div>';
}
function macActions() {
  const tile=(label,key,power=false)=>button(iconMarkup(key)+'<span>'+label+'</span>',
    'class="mac-tile" '+(power?'data-power=':'data-mac=')+'"'+key+'"'+(allowsControl()?'':' disabled'));
  const group=(label,tiles,compact=false)=>'<section class="mac-action-group"><h3>'+label+'</h3>'+
    '<div class="drawer-grid'+(compact?' mac-grid-three':'')+'">'+tiles+'</div></section>';
  return group('桌面',tile('调度中心','deck')+tile('显示桌面','desktop'))+
    group('窗口',tile('最大化','maximize')+tile('恢复大小','restore'))+
    group('电源',tile('睡眠','sleep',true)+tile('重启','restart',true)+tile('关机','power',true),true)+
    '<p class="mac-action-status" id="macActionStatus" aria-live="polite">'+
    (allowsControl()?'':'恢复 Mac 控制后可使用这些操作。')+'</p>';
}
function showDrawer(title,slot=0) {
  releaseMouse();
  const drawer = find('drawer');
  drawer.classList.toggle('control-center',title==='操作中心');
  const top='<div class="rail"><h2>'+title+'</h2>'+button(iconMarkup('close'),'id="closeDrawer" class="nav-chrome nav-close" aria-label="关闭" title="关闭"')+'</div>';
  let body;
  switch (title) {
    case '操作中心':
      body=controlCenter();break;
    case '来源':
      body='<input id="searchSource" placeholder="搜索显示器或应用窗口" aria-label="搜索来源"><div id="sourceRows" class="drawer-stack">'+
        sourceRows.map(([label,mode])=>button(label,'class="row" data-source="'+mode+'"')).join('')+'</div><small>可控窗口 · 选中后尝试移入扩展屏</small>';break;
    case '画质':
      body='<div class="drawer-grid">'+qualityButtons()+'</div>';break;
    case '声音':
      body=soundControls();break;
    case 'Mac 操作':
      body=macActions();break;
    case 'Mac 确认':
      body='<p>在 Mac 本机确认「'+(state.pendingPower||'电源操作')+'」。</p>';break;
    case '诊断':
      body='<p>USB 已连接　·　标准档</p><dl><dt>实显</dt><dd>30 FPS（原型示例）</dd><dt>输入队列</dt><dd>0 项</dd><dt>连接与来源</dt><dd>当前会话 · 当前来源</dd></dl>';break;
    case '工具设置':
      body='<label class="tool-top" for="toolTopMode">沉浸态顶部快捷栏<select id="toolTopMode">'+topModeOptions()+'</select></label><p>此设置只在沉浸态生效。快捷栏按画面比例布局，并避开系统手势区。</p><p>四指切换待 X08A 实测，目前可用 Dock 的模式按钮。</p>';break;
    case '编辑快捷栏':
      body=shortcutForm();break;
    case '键盘／剪贴板':
      body='<p>剪贴板默认关闭。启用后可显式选择传输方向。</p><label class="drawer-toggle"><input type="checkbox" id="enableClipboard" '+(state.clipboard?'checked':'')+'> 启用剪贴板</label><div class="drawer-grid">'+button('发送到 Mac',state.clipboard?'data-copy="发送到 Mac"':'disabled') +button('从 Mac 获取',state.clipboard?'data-copy="从 Mac 获取"':'disabled')+'</div><p id="clipboardStatus" aria-live="polite"></p>';break;
    case '旧版兼容':
      body='<p>一次发送手动文本。焦点变化或结果未确认时请检查远端。</p><input aria-label="兼容文本">'+button('发送到 Mac','id="legacySend"');break;
  }
  const previousPage=title==='Mac 确认'?'Mac 操作':'操作中心';
  let footer=button(iconMarkup('back')+'<span>返回</span>',
    'class="nav-chrome nav-back" data-drawer="'+previousPage+'" aria-label="返回'+previousPage+'"');
  if(title==='操作中心') footer=button('退出投屏','class="footer-action" data-system="connection"');
  if(title==='编辑快捷栏') footer=button('保存','class="footer-action" type="submit" form="shortcutForm"')+
    button('恢复默认','class="footer-action" id="resetShortcuts" type="button"')+footer;
  drawer.innerHTML=top+'<div class="drawer-content">'+body+'</div><div class="drawer-footer">'+footer+'</div>';
  drawer.hidden=false;
  find('closeDrawer').onclick=()=>{drawer.hidden=true;find('dock').querySelector('[data-action="menu"]').focus({preventScroll:true});};
  find('closeDrawer').focus({preventScroll:true});
  if(find('shortcutForm')){
    shortcuts.forEach(({label},i)=>{find('shortcut-label-'+i).value=label;});
    find('shortcutForm').onsubmit=event=>{event.preventDefault();saveShortcutSettings();};
    find('resetShortcuts').onclick=()=>{
      defaultShortcuts().forEach(({action,label},i)=>{
        find('shortcut-action-'+i).value=action;find('shortcut-label-'+i).value=label;
      });
    };
    find('shortcut-action-'+slot).focus();
  }
  if(find('toolTopMode'))find('toolTopMode').onchange=event=>setImmersiveTop(event.target.value);
  if(find('searchSource'))find('searchSource').oninput=event=>{
    find('sourceRows').querySelectorAll('button').forEach(row=>{
      row.hidden=!row.textContent.toLowerCase().includes(event.target.value.toLowerCase().trim());
    });
  };
  if(find('enableClipboard'))find('enableClipboard').onchange=event=>{state.clipboard=event.target.checked;showDrawer('键盘／剪贴板');find('enableClipboard').focus();};
  if(find('soundToggle'))find('soundToggle').onclick=()=>{
    state.sound=!state.sound;refreshControlValues();renderShortcuts();
  };
  if(find('volume'))find('volume').oninput=event=>{
    state.volume=Number(event.target.value);refreshControlValues();
  };
  refreshControlValues();
  if(find('legacySend'))find('legacySend').onclick=()=>{drawer.hidden=true;setScenario('timeout');};
}
const consoleTabs=[['connection','连接状态'],['deck','Control Deck'],['agent','Agent'],['terminal','受控终端'],['launcher','Launcher']];
const consoleStates={
  connection:['投屏连接','USB 已就绪', '等待 Mac 开启自动连接，或从此处重新连接。'],
  deck:['Control Deck','USB · 纯控制','常用应用、快捷操作和按应用保存的投屏设置。'],
  agent:['Agent','Mac 状态授权待确认','仅展示在线情况和请求数。Mac 允许后刷新。'],
  terminal:['受控终端','等待 Mac 本机确认','本机确认后才允许打开。断线、返回或切换会话会结束终端。'],
  launcher:['Aico Deck','常用应用','从 Launcher 进入 Cast 或 Control Deck。']
};
function consoleBody() {
  const [title,status,detail]=consoleStates[state.tab];
  const tabs=consoleTabs.map(([id,label])=>button(label,'data-system="'+id+'" aria-pressed="'+(id===state.tab)+'"')).join('');
  let body='<div class="strip">'+tabs+'</div><h2>'+title+'</h2><p>'+status+'</p><p>'+detail+'</p>';
  if(state.tab==='deck'){
    body+='<div class="cardgrid">'+[...Object.values(deckApps),'添加快捷操作'].map(item=>
      '<div class="card"><h3>'+item+'</h3>'+button(item==='添加快捷操作'?'选类型':'查看选项','class="deck-option"')+'</div>').join('')+'</div><p id="deckDetail" aria-live="polite"></p>';
  } else if(state.tab==='terminal') {
    body+='<div class="terminal" role="img" aria-label="模拟终端状态">本机授权待确认\n会话：未打开</div><p><small>受控样本 · Android 生产页面保留 FLAG_SECURE。</small></p>'+button('取消','data-system="deck"');
  } else if(state.tab==='launcher') {
    body+='<div class="cardgrid"><div class="card"><canvas width="48" height="48" data-mark="'+selectedDusk+'"></canvas><h3>Aico Deck Cast</h3>'+button('打开投屏','data-page="cast"')+'</div><div class="card"><canvas width="48" height="48" data-mark="A"></canvas><h3>Control Deck</h3>'+button('打开控制台','data-system="deck"')+'</div></div>';
  } else if(state.tab==='agent') {
    body+='<div class="card"><h3>LocalAiMux</h3><p>活动请求 —</p><p>任务名称 —</p><p>待确认 —</p></div>';
  } else {
    body+='<div class="card"><h3>小米触屏音箱 Pro 8</h3><p>USB · 等待会话</p>'+button('连接','id="connect"')+'</div>';
  }
  return body+'<div class="strip">'+button('返回投屏','data-page="cast"')+'</div>';
}
function macBody() {
  const capture=state.scenario==='screen'?'待授权':'已允许';
  const ax=state.scenario==='permission'?'待授权':'已允许';
  return '<h2>Mac 菜单栏</h2><div class="menubar"><span>屏幕与系统音频录制</span><span>USB</span><canvas class="template" width="18" height="18" data-mark="A"></canvas></div>'+
    '<div class="mac-menu surface"><div class="mac-row"><strong>Aico Deck Cast</strong></div><section>'+
    '<div class="mac-row">X08A · USB · '+state.source+'</div><div class="mac-row">屏幕与系统音频录制 · '+capture+'</div><div class="mac-row">辅助功能 · '+ax+'</div></section><section>'+
    button('开始自动连接','id="macConnect"')+button('排查权限…','id="macPermissions"')+button('断开投屏','id="macDisconnect"')+'</section></div><p id="macHint" aria-live="polite"></p>';
}
const palettes={
  teal:['雾青','#15353a','#b5f3e4'],
  blue:['钴蓝','#1c3060','#dce9ff'],
  warm:['暖瓷','#ede2cb','#33312c'],
  aurora:['极光','#1e2754','#f0fff8','radial-gradient(ellipse at 5% 10%, #187565, transparent 60%), linear-gradient(140deg,#234c8d 18%,#19345e 57%,#67379e 100%)','青绿 · 钴蓝 · 紫'],
  dusk:['霞光','#342350','#fff4ea','radial-gradient(ellipse at 100% 8%, #a44365, transparent 56%), linear-gradient(145deg,#674077 12%,#39396e 56%,#284f85 100%)','珊瑚 · 梅紫 · 深蓝']
};
// All cutouts share the top and bottom edges of the original geometry.
const duskVariants={
  'dusk-a':{label:'A · 均衡',description:'三角加宽，斜条保留清晰的边缘。',triangle:[53,39,67],stripeWidth:10,outerRight:83},
  'dusk-b':{label:'B · 突出三角',description:'三角更饱满，斜条更细。',triangle:[54,38.5,69.5],stripeWidth:8,outerRight:83.5},
  'dusk-c':{label:'C · 极细斜条',description:'三角最大，斜条最细、倾角更大。',triangle:[55.5,39,72],stripeWidth:6,outerRight:83}
};
const selectedDusk='dusk-c';
const baseCutouts={triangle:[51,39,61],stripeWidth:16,outerRight:83};
function stripeEdges({triangle:[tip,,right],stripeWidth,outerRight}) {
  const run=right-tip;
  return [outerRight-stripeWidth-run,outerRight-run,outerRight,outerRight-stripeWidth];
}
const sample=(id,size,template=false,kind='full')=>{
  const css=[template?'template':'',kind==='circle'?'mark-circle':''].filter(Boolean).join(' ');
  return '<canvas data-mark="'+id+'" data-icon-kind="'+kind+'" class="'+css+'" width="'+size+'" height="'+size+'"></canvas>';
};
function logoBody() {
  return '<h2>Logo A · 双屏</h2><p>前屏以两枚居中的几何镂空表现 AI，后屏轮廓留出断点。</p><div class="palette-line">'+
    Object.entries(palettes).map(([id,[label,bg,ink,,note]])=>'<figure>'+sample(id==='dusk'?selectedDusk:id,116)+'<figcaption>'+label+'</figcaption><small>'+(note||bg+' / '+ink)+'</small></figure>').join('')+
    '</div><table class="mark-table"><thead><tr><th>使用位置</th><th>实际尺寸预览</th><th>边界与细节</th></tr></thead><tbody>'+
    '<tr><th>Android Launcher / Cast</th><td><div class="mark-samples">'+sample(selectedDusk,48,false,'circle')+sample(selectedDusk,48,false,'adaptive')+sample(selectedDusk,24,false,'adaptive')+'</div></td><td>圆形 / 圆角方形 · 前景居中 · 24 dp 实心</td></tr>'+
    '<tr><th>Mac App / Dock</th><td><div class="mark-samples">'+sample(selectedDusk,80)+sample(selectedDusk,32)+'</div></td><td>主图形加大 · 两枚镂空</td></tr>'+
    '<tr><th>Mac 菜单栏</th><td><div class="mark-samples"><div class="mark-light">'+sample('teal',18,true)+
    '</div><div class="mark-dark">'+sample('teal',16,true)+'</div></div></td><td>18 / 16 pt 单色模板 · 单枚三角镂空</td></tr></tbody></table>'+
    '<p><a href="logo.md">图标构造、配色与平台规范 ↗</a></p>';
}
function duskBody() {
  const candidates=[['dusk',{label:'原霞光',description:'用作大小与粗细对照。'}],...Object.entries(duskVariants)];
  const sizes=(id)=>'<div class="dusk-sizes"><span>'+sample(id,48,false,'adaptive')+'<small>48 dp</small></span>'+
    '<span>'+sample(id,32)+'<small>32 pt</small></span></div>';
  return '<h2>霞光 · 前屏镂空对照</h2><p>三款微调沿用霞光底色。镂空等高、整体居中，三角右边与斜条严格平行。</p><div class="dusk-grid">'+
    candidates.map(([id,{label,description}])=>'<figure'+(id===selectedDusk?' class="dusk-selected"':'')+'>'+sample(id,160)+'<figcaption>'+label+(id===selectedDusk?' · 已选':'')+'</figcaption>'+
      '<p>'+description+'</p>'+sizes(id)+'</figure>').join('')+
    '</div><div class="dusk-menu"><h3>菜单栏</h3>'+
    '<figure><div class="mark-light">'+sample('dusk',18,true)+'</div><figcaption>18 pt</figcaption></figure>'+
    '<figure><div class="mark-dark">'+sample('dusk',16,true)+'</div><figcaption>16 pt</figcaption></figure>'+
    '<figure><div class="mark-light mark-enlarged">'+sample('dusk',48,true)+'</div><figcaption>放大 · 亮底</figcaption></figure>'+
    '<figure><div class="mark-dark mark-enlarged">'+sample('dusk',48,true)+'</div><figcaption>放大 · 暗底</figcaption></figure>'+
    '<p>稍宽的单色轮廓，前屏中央留一枚三角镂空。</p></div>';
}
function drawMarks() {
  all('canvas[data-mark]').forEach(canvas=>{
    const unit=canvas.width/100;
    const g=canvas.getContext('2d');
    g.setTransform(unit,0,0,unit,0,0);
    g.clearRect(0,0,100,100);
    const template=canvas.classList.contains('template');
    const simplifiedApp=canvas.width<32;
    const variant=duskVariants[canvas.dataset.mark];
    const [,background,foreground,gradient]=variant?palettes.dusk:(palettes[canvas.dataset.mark]||palettes.teal);
    if(['adaptive','circle'].includes(canvas.dataset.iconKind)) {
      // Fit within Android's 66/108 foreground safe zone, with space for the circle mask.
      g.translate(14,14);
      g.scale(.72,.72);
    }
    const ink=template?(canvas.closest('.mark-light')?'#141c1d':'#f4f8f7'):foreground;
    canvas.style.backgroundColor=template?'transparent':background;
    canvas.style.backgroundImage=template?'none':gradient||'none';
    g.strokeStyle=ink;g.fillStyle=ink;
    const [rearX,rearTop,rearBottom,rearEnd]=template?[9,11,72,17]:[12,15,70,19];
    const front=template?[28,30,67,61,3]:[29,32,64,55,3];
    g.lineWidth=template?8:simplifiedApp?7:6;
    g.lineCap='round';g.lineJoin='round';
    g.beginPath();
    g.moveTo(68,rearTop);g.lineTo(rearX,rearTop);g.lineTo(rearX,rearBottom);g.lineTo(rearEnd,rearBottom);
    g.stroke();
    g.beginPath();
    g.roundRect(...front);
    g.fill();
    if(simplifiedApp&&!template)return;
    g.globalCompositeOperation='destination-out';
    g.beginPath();
    if(template){
      const [screenX,screenY,screenWidth,screenHeight]=front;
      const centerX=screenX+screenWidth/2;
      const centerY=screenY+screenHeight/2;
      const half=15;
      g.moveTo(centerX,centerY-half);
      g.lineTo(centerX-half,centerY+half);
      g.lineTo(centerX+half,centerY+half);
      g.closePath();
    }else{
      const cutouts=variant||baseCutouts;
      const [tip,left,right]=cutouts.triangle;
      const [topLeft,topRight,bottomRight,bottomLeft]=stripeEdges(cutouts);
      g.moveTo(tip,42);g.lineTo(left,77);g.lineTo(right,77);g.closePath();
      g.moveTo(topLeft,42);g.lineTo(topRight,42);g.lineTo(bottomRight,77);g.lineTo(bottomLeft,77);g.closePath();
    }
    g.fill();
    g.globalCompositeOperation='source-over';
  });
}
const materials={
  fog:['雾面烟灰','半透明单色填充，边缘细描线。推荐。'],
  ink:['实色石墨','高对比实色快捷栏，鼠标保留浅透。'],
  rim:['珐琅亮边','固定渐变和亮边，轮廓更接近实体按键。']
};
function materialBody() {
  const swatch=(key,light)=>'<div class="material-test'+(light?' light':'')+'"><div class="material-pill stage" data-material="'+key+'"><button>鼠标</button><button>键盘</button><button>适应</button></div></div>';
  return '<h2>控件材质</h2><p>同一组控件，分别叠在深、浅内容上。</p><div class="material-grid">'+
    Object.entries(materials).map(([key,[name,description]])=>'<section class="material-card"><h3>'+name+'</h3>'+
      swatch(key,false)+swatch(key,true)+'<p>'+description+'</p>'+button('带到投屏预览','data-material-choice="'+key+'"')+'</section>').join('')+
    '</div><p>三个方向都使用静态填色。视频层继续由现有 SurfaceView 直接显示。</p><p><a href="materials.md">查看 X08A 性能影响与测法 ↗</a></p>';
}
const references=[
  ['投屏主界面','01-cast-main.png'],['原控制台','03-control-deck.png'],['Agent','04-agent-status.png'],
  ['原键盘入口','22-cast-keyboard-and-clipboard-options.png'],['搜狗输入法','24-cast-local-ime.png'],
  ['原鼠标模式入口','30-cast-mouse-mode.png'],['画质','32-cast-quality.png'],['诊断','35-cast-diagnostics.png'],
  ['控制台网格','39-control-deck-grid.png']
];
function referenceBody() {
  return '<h2>0.7.0/13 · X08A 实机界面</h2><p>选中截图可打开原尺寸。新 Dock 和浮窗所在页面为交互稿。</p><div class="reference">'+references.map(([label,file])=>{
    const src='../pro8-cast-screenshots-2026-12-04/'+file;
    return '<figure><a href="'+src+'"><img src="'+src+'" alt="'+label+'"></a><figcaption>'+label+'</figcaption></figure>';
  }).join('')+'</div>';
}
function page(name) {
  state.page=name;
  find('stage').dataset.page=name;
  all('[data-page]').filter(el=>el.tagName==='BUTTON').forEach(el=>el.setAttribute('aria-pressed',el.dataset.page===name));
  find('controls').hidden=name!=='cast';
  find('cast').hidden=name!=='cast';
  const secondary=find('secondary');
  secondary.classList.add('secondary');
  secondary.hidden=name==='cast';
  const builders={system:consoleBody,mac:macBody,marks:logoBody,dusk:duskBody,materials:materialBody,references:referenceBody};
  if(name==='cast'){render();}
  else{
    closeKeyboard(); releaseMouse(); state.mouse=false; find('drawer').hidden=true;
    secondary.innerHTML='<div class="body">'+builders[name]()+'</div>';
    drawMarks();
    all('.deck-option').forEach(el=>el.onclick=()=>{find('deckDetail').textContent='应用选项 · 来源、画质、输入模式与快捷操作';});
    if(find('connect'))find('connect').onclick=()=>{page('cast');setScenario('waiting');};
    if(find('macConnect'))find('macConnect').onclick=()=>{page('cast');setScenario('waiting');};
    if(find('macDisconnect'))find('macDisconnect').onclick=()=>{page('cast');setScenario('recover');};
    if(find('macPermissions'))find('macPermissions').onclick=()=>{find('macHint').textContent='打开 Mac 系统设置 → 隐私与安全性，检查屏幕录制与辅助功能。';};
  }
  find('footnote').textContent=name==='cast'
    ? '交互样机 · 左键拖拽时浮窗跟手；中间键和下半区只挪浮窗。更多 → 编辑快捷栏。电脑用 Alt / Ctrl + 滚轮模拟缩放。四指暂由 Dock 的同层按钮演示。'
    : '1280 × 800 评审画布 · 所有连接、窗口和权限状态均为模拟。';
}
function scaleStage() {
  const frame=find('frame');
  state.scale=state.native?1:Math.min(1,(frame.clientWidth-48)/1280);
  find('stage').style.transform='scale('+state.scale+')';
  find('stage').style.marginBottom=(800*(state.scale-1))+'px';
}
window.addEventListener('resize',scaleStage);
find('reviewTopMode').innerHTML=topModeOptions();
page(new URLSearchParams(location.search).get('view')==='dusk'?'dusk':'cast');
scaleStage();
