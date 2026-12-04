'use strict';
const find = id => document.getElementById(id);
const all = selector => [...document.querySelectorAll(selector)];
const clamp = (value, min, max) => Math.min(max, Math.max(min, value));
const state = {
  page: 'cast', tab: 'connection', mode: '主屏镜像', source: 'Mac 主屏', quality: '标准',
  dock: true, mouse: false, keyboard: false, focus: false, needsReview: false, held: false,
  zoom: 1, panX: 0, panY: 0, scale: 1, x: null, y: null, px: .55, py: .47,
  scenario: 'live', top: 40, width: 1280, height: 800, bottom: 23, side: 30,
  initialized: false, native: false, sound: true, clipboard:false
};
const icons = {
  mouse: '<rect x="6" y="3" width="12" height="18" rx="6"/><path d="M12 3v7M6 10h12"/>',
  keyboard: '<rect x="2" y="5" width="20" height="14" rx="2"/><path d="M6 9h.1m4 0h.1m4 0h.1m4 0h.1M6 13h.1m4 0h.1m4 0h.1m4 0h.1M8 16h8"/>',
  fit: '<path d="M9 4H4v5m11-5h5v5M4 15v5h5m11-5v5h-5"/><rect x="8" y="8" width="8" height="8" rx="1"/>',
  mode: '<rect x="2" y="4" width="14" height="11" rx="2"/><path d="M6 19h7m-4-4v4m9-12h2a2 2 0 012 2v11H10"/>',
  more: '<circle cx="5" cy="12" r="1"/><circle cx="12" cy="12" r="1"/><circle cx="19" cy="12" r="1"/>',
  hide: '<path d="m5 15 7-7 7 7"/>'
};
all('[data-icon]').forEach(el => {
  el.innerHTML = '<svg viewBox="0 0 24 24" aria-hidden="true">' + icons[el.dataset.icon] + '</svg>';
});
const notices = {
  waiting: ['正在切换来源', '收到当前来源的首帧后，鼠标和键盘恢复。', '演示首帧'],
  recover: ['USB 连接已断开', '重新连接后，可继续观看与操作。输入已释放。', '重新连接'],
  watch: ['仅观看', '画面可缩放与平移。要操作 Mac，请恢复控制。', '恢复控制'],
  permission: ['Mac 辅助功能未授权', '仍可观看。在 Mac 系统设置允许 Aico Deck Cast 后，重新连接。', '查看 Mac 状态'],
  screen: ['Mac 录屏未授权', '在 Mac 系统设置允许屏幕与系统音频录制后，开始投屏。', '查看 Mac 状态'],
  focus: ['Mac 编辑焦点已变更', '请在投屏中重新点选编辑位置。之前的输入已停止。', '返回画面选焦点'],
  timeout: ['结果未确认，请检查远端', '队列已暂停。核对 Mac 当前内容后，清除待发输入并重新选焦点。', '已核对，清除待发'],
  legacy: ['Mac 端支持兼容输入', '鼠标和旧版快捷键仍可用。双端升级可启用实时编辑。', '打开手动文本'],
  move: ['未能移入扩展屏', '原来源仍在使用。检查 Mac 主屏、辅助功能和选中窗口后可重试。', '切换来源']
};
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
  state.top = find('immersive').checked ? 0 : 40;
  let y = centerY;
  let anchor = '上侧悬浮';
  let dx = state.width - state.side - 344 - 6;
  let dy = state.top + 4;
  let vertical = false;
  const topNeed = state.top + 56;
  const delta = Math.max(0, topNeed - centerY);
  const bottomReserve = state.keyboard ? 0 : state.bottom;
  if (centerY >= topNeed || (!state.keyboard && left === 0 && centerY > 0 && endBar - delta >= bottomReserve)) {
    anchor = delta ? '顶部黑边 · 最小纵移 ' + delta + ' px' : '顶部黑边';
    y += delta;
    dx = (state.width - 344) / 2;
  } else if (left >= state.side + 54 + 12 && available - state.top - bottomReserve >= 318) {
    anchor = '右侧黑边';
    vertical = true;
    dy = Math.max(state.top + 6, Math.floor((available - 308) / 2));
    dx = Math.floor((state.width - left + state.width - state.side - 54) / 2);
  }
  state.rect = { left, y, width, height, available, dx, dy };
  Object.assign(video.style, {left: left+'px', top: y+'px', width: width+'px', height: height+'px'});
  const sampleWidth = Math.min(width,Math.max(0,height-31)*1200/720);
  const sampleHeight = sampleWidth*720/1200;
  Object.assign(find('sourceClip').style,{
    left:(width-sampleWidth)/2+'px',top:(31+(height-31-sampleHeight)/2)+'px',
    width:sampleWidth+'px',height:sampleHeight+'px'
  });
  video.hidden = ['waiting','recover','screen'].includes(state.scenario);
  const dock = find('dock');
  dock.classList.toggle('vertical', vertical);
  dock.style.left = dx+'px'; dock.style.top = dy+'px';
  const handle = find('handle');
  handle.style.left = (vertical ? dx : dx+296)+'px';
  handle.style.top = dy+'px';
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
  state.held = false;
  find('drag').setAttribute('aria-pressed','false');
  find('mouseStatus').textContent = message || '按键已释放';
}
function placeMouse() {
  const {left, available} = state.rect;
  const mouse = find('mouse');
  const maxX = state.width - state.side - mouse.offsetWidth - 6;
  const maxY = available - (state.keyboard ? 0 : state.bottom) - mouse.offsetHeight - 6;
  const parked = left - state.side >= mouse.offsetWidth + 12;
  if (state.x === null) {
    mouse.style.left = (parked ? state.side + 6 : maxX - 18)+'px';
    mouse.style.top = Math.max(state.top+60, maxY-24)+'px';
    find('park').title = parked ? '停靠在左侧黑边' : '停在默认安全位置';
  } else {
    mouse.style.left = clamp(state.x,state.side+6,maxX)+'px';
    mouse.style.top = clamp(state.y,state.top+4,maxY)+'px';
  }
}
function updateFocus() {
  const target = find('remoteText');
  target.classList.toggle('show', state.keyboard || state.initialized);
  target.classList.toggle('bound', state.focus);
  find('focusStatus').textContent = state.needsReview ? '队列暂停 · 请核对远端' : state.focus ? 'Mac 编辑焦点已就绪' : '请点一下 Mac 编辑位置';
  find('localInput').disabled = state.needsReview || state.scenario === 'legacy';
}
function render() {
  find('dock').hidden = !state.dock;
  find('handle').hidden = state.dock;
  find('mouse').hidden = !state.mouse;
  find('cursor').style.display = state.mouse ? 'block' : 'none';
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
  state.scenario = value;
  find('scenario').value = value;
  if (value !== 'live') {
    releaseMouse();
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
  document.querySelector('.titlebar span:last-child').textContent = label;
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
    if (state.mouse) closeKeyboard();
    else releaseMouse();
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
  if (button.dataset.copy) find('clipboardStatus').textContent = '原型演示 · '+button.dataset.copy;
  if (button.dataset.quality) { state.quality=button.dataset.quality; showDrawer('画质'); }
  if (button.dataset.word) commit(button.dataset.word);
  if (button.dataset.letter) commit(button.dataset.letter);
  if (button.dataset.click) find('mouseStatus').textContent='已派发 · '+button.dataset.click;
  if (button.dataset.key) {
    if (button.hasAttribute('aria-pressed')) button.setAttribute('aria-pressed',button.getAttribute('aria-pressed')!=='true');
    else edit(button.dataset.key);
  }
});
find('handle').onclick = () => {state.dock=true;render();find('dock').querySelector('button:not(:disabled)').focus();};
find('closeKeyboard').onclick = () => {closeKeyboard();render();};
find('remoteText').onclick = bindFocus;
find('remoteText').onkeydown = event => {if(event.key==='Enter') bindFocus();};
find('park').onclick = () => {state.x=null;placeMouse();};
find('release').onclick = () => releaseMouse();
find('drag').onclick = () => {
  if (state.held) return releaseMouse();
  state.held = true; find('drag').setAttribute('aria-pressed','true');
  find('mouseStatus').textContent = '左键已按住 · 移动操作面后释放';
};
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
for (const id of ['ratio','immersive','guides']) find(id).onchange=()=>{if(id==='ratio')defaultView();render();};
find('scenario').onchange = event => setScenario(event.target.value);
find('native').onclick = () => {
  state.native=!state.native;
  find('native').setAttribute('aria-pressed',state.native);
  scaleStage();
};
function drag(el, callback) {
  let last;
  el.onpointerdown = event => {last=event;el.setPointerCapture(event.pointerId);};
  el.onpointermove = event => {
    if (!last || last.pointerId!==event.pointerId) return;
    callback((event.clientX-last.clientX)/state.scale,(event.clientY-last.clientY)/state.scale);
    last=event;
  };
  el.onpointerup = () => {last=null;};
  el.onpointercancel = () => {last=null;releaseMouse();};
}
drag(find('grip'),(dx,dy) => {
  state.x = find('mouse').offsetLeft+dx; state.y = find('mouse').offsetTop+dy;
  placeMouse();
});
drag(find('pad'),(dx,dy) => {
  state.px = clamp(state.px+dx/state.rect.width,0,.99);
  state.py = clamp(state.py+dy/state.rect.height,0,.98);
  find('cursor').style.display='block';
  find('cursor').style.left=state.px*100+'%'; find('cursor').style.top=state.py*100+'%';
  find('mouseStatus').textContent = state.held ? '拖拽中 · 点释放结束' : '相对移动';
});
drag(find('wheel'),(_,dy)=>{find('mouseStatus').textContent=dy>0?'向下滚动':'向上滚动';});
find('wheel').onwheel = event => {
  event.preventDefault();
  find('mouseStatus').textContent = event.deltaY>0?'向下滚动':'向上滚动';
};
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
window.addEventListener('keydown',event=>{
  if(event.key!=='Escape') return;
  if (!find('drawer').hidden) find('drawer').hidden = true;
  else if(state.keyboard){ closeKeyboard(); render(); }
  else if(state.mouse) action('mouse');
});
const button = (label,attrs='') => '<button '+attrs+'>'+label+'</button>';
const sourceRows = [
  ['Mac 主屏','主屏镜像'],['Pro 8 扩展屏','独立扩展屏'],
  ['文本编辑 · 截图测试','应用窗口'],['浏览器 · 合成窗口','应用窗口']
];
function showDrawer(title) {
  const drawer = find('drawer');
  const cast = ['来源','画质','声音','Mac 操作','诊断','仅观看','工具设置','键盘／剪贴板'];
  const values = ['省资源','标准','文字优先','自动'];
  const top = '<div class="rail"><h2>'+title+'</h2>'+button('关闭','id="closeDrawer"')+'</div>';
  let body;
  switch (title) {
    case '操作中心':
      body='<p>'+state.source+' · USB · '+state.quality+'</p>'+cast.map(label=>button(label,'class="row" data-drawer="'+label+'"')).join('')+
        button('Control Deck','class="row" data-system="deck"')+button('连接状态','class="row" data-system="connection"')+
        button('退出投屏','class="row" data-system="connection"');break;
    case '来源':
      body='<input id="searchSource" placeholder="搜索显示器或应用窗口" aria-label="搜索来源"><div id="sourceRows">'+
        sourceRows.map(([label,mode])=>button(label,'class="row" data-source="'+mode+'"')).join('')+'</div><small>可控窗口 · 选中后尝试移入扩展屏</small>';break;
    case '画质':
      body=values.map(value=>button(value,'class="row" data-quality="'+value+'" aria-pressed="'+(state.quality===value)+'"')).join('');break;
    case '声音':
      body=button(state.sound?'系统声音 · 开':'系统声音 · 关','class="row" id="soundToggle"')+
        '<label>接收音量 <input type="range" min="0" max="100" value="100"></label>';break;
    case 'Mac 操作':
      body=['调度中心','显示桌面','窗口最大化','恢复窗口','睡眠、重启与关机…'].map(label=>button(label,'class="row" data-drawer="Mac 确认"')).join('');break;
    case 'Mac 确认':
      body='<p>涉及电源的操作等待 Mac 本机确认。</p>'+button('取消','data-drawer="Mac 操作"');break;
    case '诊断':
      body='<p>USB 已连接　·　标准档</p><dl><dt>实显</dt><dd>30 FPS（原型示例）</dd><dt>输入队列</dt><dd>0 项</dd><dt>连接与来源</dt><dd>当前会话 · 当前来源</dd></dl>';break;
    case '仅观看':
      body='<p>关闭对 Mac 的键鼠控制。</p>'+button(state.scenario==='watch'?'恢复控制':'启用仅观看','id="watchToggle"');break;
    case '工具设置':
      body='<p>工具位置随画面比例自动布局。</p><p>四指切换待 X08A 实测。可使用 Dock 模式按钮。</p><p>输入灵敏度、滚动方向、辅助菜单与剪贴板沿用现有位置。</p>';break;
    case '键盘／剪贴板':
      body='<p>剪贴板默认关闭。启用后可显式选择传输方向。</p><label><input type="checkbox" id="enableClipboard" '+(state.clipboard?'checked':'')+'> 启用剪贴板</label><p>'+button('发送到 Mac',state.clipboard?'data-copy="发送到 Mac"':'disabled')+' '+button('从 Mac 获取',state.clipboard?'data-copy="从 Mac 获取"':'disabled')+'</p><p id="clipboardStatus" aria-live="polite"></p>';break;
    case '旧版兼容':
      body='<p>一次发送手动文本。焦点变化或结果未确认时请检查远端。</p><input aria-label="兼容文本"><p>'+button('发送到 Mac','id="legacySend"')+'</p>';break;
  }
  drawer.innerHTML=top+body+(title==='操作中心'?'':button('返回操作中心','data-drawer="操作中心"'));
  drawer.hidden=false;
  find('closeDrawer').onclick=()=>{drawer.hidden=true;find('dock').querySelector('[data-action="menu"]').focus();};
  find('closeDrawer').focus();
  if(find('searchSource'))find('searchSource').oninput=event=>{
    find('sourceRows').querySelectorAll('button').forEach(row=>{
      row.hidden=!row.textContent.toLowerCase().includes(event.target.value.toLowerCase().trim());
    });
  };
  if(find('enableClipboard'))find('enableClipboard').onchange=event=>{state.clipboard=event.target.checked;showDrawer('键盘／剪贴板');find('enableClipboard').focus();};
  if(find('soundToggle'))find('soundToggle').onclick=()=>{state.sound=!state.sound;showDrawer('声音');};
  if(find('watchToggle'))find('watchToggle').onclick=()=>{drawer.hidden=true;setScenario(state.scenario==='watch'?'live':'watch');};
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
    body+='<div class="cardgrid">'+['Finder','Safari','文本编辑','添加快捷操作'].map(item=>
      '<div class="card"><h3>'+item+'</h3>'+button(item==='添加快捷操作'?'选类型':'查看选项','class="deck-option"')+'</div>').join('')+'</div><p id="deckDetail" aria-live="polite"></p>';
  } else if(state.tab==='terminal') {
    body+='<div class="terminal" role="img" aria-label="模拟终端状态">本机授权待确认\n会话：未打开</div><p><small>受控样本 · Android 生产页面保留 FLAG_SECURE。</small></p>'+button('取消','data-system="deck"');
  } else if(state.tab==='launcher') {
    body+='<div class="cardgrid"><div class="card"><canvas width="48" height="48" data-mark="A"></canvas><h3>Aico Deck Cast</h3>'+button('打开投屏','data-page="cast"')+'</div><div class="card"><canvas width="48" height="48" data-mark="A"></canvas><h3>Control Deck</h3>'+button('打开控制台','data-system="deck"')+'</div></div>';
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
const sample=(id,size,template=false)=>'<canvas data-mark="'+id+'"'+(template?' class="template"':'')+' width="'+size+'" height="'+size+'"></canvas>';
function logoBody() {
  return '<h2>Logo 备选</h2><table class="mark-table"><thead><tr><th>使用位置</th><th>A · 双屏</th><th>B · 两端靠拢</th></tr></thead><tbody>'+
    [['Android Launcher · 48 / 32 dp',48,32],['Android Cast · 48 / 24 dp',48,24],['Mac App / Dock · 96 / 32 pt',96,32]].map(([label,a,b])=>
      '<tr><th>'+label+'</th>'+['A','B'].map(id=>'<td><div class="mark-samples">'+sample(id,a)+sample(id,b)+'</div></td>').join('')+'</tr>').join('')+
    '<tr><th>Mac 菜单栏 · 18 / 16 pt</th>'+['A','B'].map(id=>'<td><div class="mark-samples"><div class="mark-light">'+sample(id,18,true)+'</div><div class="mark-dark">'+sample(id,16,true)+'</div></div></td>').join('')+'</tr></tbody></table>'+
    '<p>A 保留清楚的前后屏轮廓，推荐作为 Cast 和扩展模式的共同视觉。B 用对向轮廓表达设备配对，适合强调 USB 协作。</p><small>Android 图形居中放入自适应图标安全区；Mac 菜单栏采用单色模板，随系统亮暗切换。</small>';
}
function drawMarks() {
  all('canvas[data-mark]').forEach(canvas=>{
    const unit=canvas.width/100;
    const context=canvas.getContext('2d');
    context.scale(unit,unit);
    const template=canvas.classList.contains('template');
    const dark=canvas.closest('.mark-light');
    const id=canvas.dataset.mark;
    if(!template) {
      context.fillStyle=id==='A'?'#17333b':'#272d4a';context.fillRect(0,0,100,100);
    }
    context.strokeStyle=template?(dark?'#12191f':'#f5f8fa'):(id==='A'?'#a7eee3':'#dadedf');
    context.lineWidth=template?9:5;context.lineCap='round';context.lineJoin='round';
    context.beginPath();
    if(id==='A'){
      context.moveTo(64,29);context.lineTo(24,29);context.lineTo(24,64);context.lineTo(34,64);
      context.moveTo(43,44);context.lineTo(77,44);context.lineTo(77,71);context.lineTo(43,71);context.closePath();
    }else{
      context.moveTo(37,27);context.lineTo(24,27);context.lineTo(24,73);context.lineTo(37,73);
      context.moveTo(63,27);context.lineTo(76,27);context.lineTo(76,73);context.lineTo(63,73);
      context.moveTo(39,50);context.lineTo(61,50);context.moveTo(54,43);context.lineTo(61,50);context.lineTo(54,57);
    }
    context.stroke();
  });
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
  const builders={system:consoleBody,mac:macBody,marks:logoBody,references:referenceBody};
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
    ? '交互样机 · 在触屏设备上可试双指缩放。电脑用 Alt / Ctrl + 滚轮模拟缩放。四指暂由 Dock 的同层按钮演示。'
    : '1280 × 800 评审画布 · 所有连接、窗口和权限状态均为模拟。';
}
function scaleStage() {
  const frame=find('frame');
  state.scale=state.native?1:Math.min(1,(frame.clientWidth-48)/1280);
  find('stage').style.transform='scale('+state.scale+')';
  find('stage').style.marginBottom=(800*(state.scale-1))+'px';
}
window.addEventListener('resize',scaleStage);
page('cast');
scaleStage();
