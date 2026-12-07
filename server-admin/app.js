(function(){
  const modal = document.getElementById('modal');
  const open = () => { if (modal) modal.hidden = false; };
  const close = () => { if (modal) modal.hidden = true; };
  const btn = document.getElementById('createChannel'); if (btn) btn.addEventListener('click', open);
  const closeBtn = document.getElementById('closeModal'); if (closeBtn) closeBtn.addEventListener('click', close);
  const cancel = document.getElementById('cancelModal'); if (cancel) cancel.addEventListener('click', close);
  modal?.addEventListener('click', (e) => { if (e.target === modal) close(); });
  document.addEventListener('keydown', (e) => { if (e.key === 'Escape') close(); });

  const $content = document.querySelector('.content');
  const esc = (s) => String(s ?? '').replace(/[&<>'"]/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;',"'":'&#39;','"':'&quot;'}[c]));
  const fmtBytes = (b) => { b=Number(b||0); if(b>=1073741824)return (b/1073741824).toFixed(1)+' ГБ'; if(b>=1048576)return (b/1048576).toFixed(1)+' МБ'; if(b>=1024)return (b/1024).toFixed(0)+' КБ'; return b+' Б'; };
  const fmtUptime = (s) => { s=Number(s||0); const d=Math.floor(s/86400),h=Math.floor(s%86400/3600),m=Math.floor(s%3600/60); return (d?d+'д ':'')+(h?h+'ч ':'')+m+'м'; };
  const pill = (s,kind='') => `<span class="pill ${kind}">${esc(s)}</span>`;

  function spark(data, valueKey, color='#7c5cff'){
    const vals=(data||[]).map(x=>Number(x[valueKey]||0)); if(!vals.length) return '';
    const max=Math.max(1,...vals); const min=Math.min(0,...vals); const w=240,h=48; 
    const pts=vals.map((v,i)=>{ const x=vals.length===1?0:i*w/(vals.length-1); const y=h-((v-min)/(max-min||1))*(h-4)-2; return x.toFixed(1)+','+y.toFixed(1); }).join(' ');
    return `<svg viewBox="0 0 ${w} ${h}" width="100%" height="48" preserveAspectRatio="none"><polyline fill="none" stroke="${color}" stroke-width="2.5" points="${pts}"/></svg>`;
  }

  function donut(percent,color='#7c5cff'){
    percent=Math.max(0,Math.min(100,Number(percent||0))); const r=36,c=2*Math.PI*r, dash=c*percent/100;
    return `<svg viewBox="0 0 96 96" width="96" height="96"><circle cx="48" cy="48" r="${r}" fill="none" stroke="var(--surface-3)" stroke-width="10"/><circle cx="48" cy="48" r="${r}" fill="none" stroke="${color}" stroke-width="10" stroke-linecap="round" stroke-dasharray="${dash} ${c-dash}" transform="rotate(-90 48 48)"/><text x="48" y="53" text-anchor="middle" fill="var(--fg)" font-size="18">${percent.toFixed(0)}%</text></svg>`;
  }

  function card(title,kpi,sub,extra=''){ return `<div class="card"><h3>${esc(title)}</h3><div class="kpi">${esc(kpi)}</div><div class="sub">${esc(sub||'')}</div>${extra}</div>`; }

  async function renderDashboard(){
    if(!$content) return;
    let d=null,h=[];
    try { d=await (await fetch('/api/dashboard')).json(); h=await (await fetch('/api/dashboard/history')).json(); } catch(e){}
    if(!d || d.error){
      $content.innerHTML = `<div class="pageHead"><div><h1>Дашборд ejabberd</h1></div></div><div class="empty">Нет данных API: ${esc(d?.error||'server unavailable')}</div>`; return;
    }
    const sys=d.system||{}; const mem=sys.memory||{}; const disk=sys.disk||{}; const cpu=sys.cpu||{}; const xmpp=d.xmpp||{};
    const cards=d.cards||{}; 
    const users=d.users||[]; const onlineSet=new Set((d.onlineSessions||[]).map(j=>j.split('/')[0]));
    const channels=d.channels||[];
    const serverMetric = (title,value,sub,pct,color,key)=>`<div class="card"><h3>${title}</h3><div style="display:flex;align-items:center;justify-content:space-between;gap:12px"><div><div class="kpi">${value}</div><div class="sub">${sub||''}</div></div>${donut(pct,color)}</div>${spark(h,key,color)}</div>`;
    $content.innerHTML = `
      <div class="pageHead"><div><h1>Дашборд ejabberd</h1><p>Live ejabberd + XMPP + серверные метрики.</p></div><div class="rowActions"><button class="btn" id="refresh">Обновить</button><button class="btn btnPrimary">+ Канал</button></div></div>
      <div class="cards">
        ${card('Пользователи',cards.users||0,'registered')}
        ${card('Активные сессии',cards.online||0,'online')}
        ${card('Каналы / MUC',cards.muc||0,'online rooms')}
        ${card('Сообщения',cards.messages||0,'MAM + offline')}
      </div>
      <div class="cards">
        ${serverMetric('CPU',(cpu.percent||0)+'%',(cpu.load||[])[0]?.toFixed?.(2)+' load',cpu.percent,'#7c5cff','cpu')}
        ${serverMetric('Память',fmtBytes(mem.used),fmtBytes(mem.total)+' total',mem.percent,'#4ad8ff','memoryPercent')}
        ${serverMetric('Диск',fmtBytes(disk.used),fmtBytes(disk.total)+' total',disk.percent,'#ffb454','diskPercent')}
        ${serverMetric('Uptime',fmtUptime(sys.uptimeSeconds),'server',Math.min(100,(sys.uptimeSeconds||0)/86400),'#8ff0b4','uptimeSeconds')}
      </div>
      <div class="cards">
        ${card('Load 1 / 5 / 15',[(cpu.load||[])[0],(cpu.load||[])[1],(cpu.load||[])[2]].map(x=>Number(x||0).toFixed(2)).join(' / '),'CPU load') + ''}
      </div>
      <div class="grid2">
        <div class="panel"><div class="panelHead"><h2>Метрики CPU / Memory / Disk</h2></div><div class="card">${spark(h,'cpu','#7c5cff')}${spark(h,'memoryPercent','#4ad8ff')}${spark(h,'diskPercent','#ffb454')}</div></div>
        <div class="panel"><div class="panelHead"><h2>XMPP</h2></div><div class="card">MAM ${xmpp.mamCount||0} · Offline ${xmpp.offline||0} · Occupants ${xmpp.mucOccupants||0}${spark(h,'mamCount','#d4b7ff')}</div></div>
      </div>
      <div class="panel"><div class="panelHead"><h2>Каналы и MUC-комнаты</h2>${pill(channels.length+' total','pillPurple')}</div><div class="tableWrap"><table>
        <thead><tr><th>Канал</th><th>JID</th><th class="right">Occupants</th></tr></thead><tbody>
        ${channels.length?channels.map(r=>`<tr><td><div class="userCell"><span class="pill pillPurple">C</span>${esc(r.name)}</div></td><td class="mono muted">${esc(r.jid)}</td><td class="right">${esc(r.occupants ?? '—')}</td></tr>`).join(''):'<tr><td colspan="3" class="empty">Нет онлайн-комнат</td></tr>'}
      </tbody></table></div></div>
      <div class="panel"><div class="panelHead"><h2>Пользователи</h2>${pill(users.length+' registered','pillBlue')}</div><div class="tableWrap"><table>
        <thead><tr><th>Пользователь</th><th>JID</th><th>Presence</th></tr></thead><tbody>
        ${users.length?users.map(u=>{const bare=(u.jid||'').split('/')[0]; return `<tr><td><div class="userCell"><div class="avatar">${esc((u.jid||'?').slice(0,1).toUpperCase())}</div><strong>${esc((u.jid||'').split('@')[0])}</strong></div></td><td class="mono muted">${esc(u.jid)}</td><td>${(u.online||onlineSet.has(bare))?pill('online','pillGreen'):pill('offline')}</td></tr>`;}).join(''):'<tr><td colspan="3" class="empty">Нет пользователей</td></tr>'}
      </tbody></table></div></div>`;
    document.getElementById('refresh')?.addEventListener('click', renderDashboard);
  }

  async function renderUsers(){
    if(!$content) return;
    let users=[];
    try { users=await (await fetch('/api/users')).json(); } catch(e){ users=[]; }
    if(users.error) users=[];
    $content.innerHTML = `
      <div class="pageHead"><div><h1>Пользователи</h1><p>Аккаунты, presence, бан, роли, создание и удаление.</p></div><button class="btn btnPrimary" id="newUser">+ Пользователь</button></div>
      <div class="panel">
        <div class="toolbar"><input id="userFilter" placeholder="Фильтр по JID"/><button class="btn" id="applyFilter">Применить</button></div>
        <div class="tableWrap"><table><thead><tr><th>Пользователь</th><th>JID</th><th>Presence</th><th>Сессии</th><th>Статус</th><th class="right">Действия</th></tr></thead><tbody id="userRows">
        ${users.length?users.map(u=>`<tr data-jid="${esc(u.localpart)}">
          <td><div class="userCell"><div class="avatar">${esc((u.localpart||'?').slice(0,1).toUpperCase())}</div><strong>${esc(u.localpart)}</strong></div></td>
          <td class="mono muted">${esc(u.jid)}</td><td>${u.online?pill('online','pillGreen'):pill('offline')}</td><td class="right">${esc(u.sessions||0)}</td><td>${u.banned?pill('banned','pillAmber'):pill(u.role||'user','pillBlue')}</td>
          <td class="actions"><button class="btn btnSm" data-act="password">Пароль</button> ${u.banned?`<button class="btn btnSm" data-act="unban">Разбан</button>`:`<button class="btn btnSm btnDanger" data-act="ban">Бан</button>`} <button class="btn btnSm btnDanger" data-act="delete">Удалить</button></td></tr>`).join(''):'<tr><td colspan="6" class="empty">Нет пользователей</td></tr>'}
        </tbody></table></div></div>`;
    document.getElementById('newUser')?.addEventListener('click', async()=>{
      const user=prompt('Имя пользователя (localpart)'); if(!user) return; const password=prompt('Пароль'); if(!password) return;
      await fetch('/api/users',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({user,password})}); renderUsers();
    });
    document.getElementById('applyFilter')?.addEventListener('click',()=>{ const q=(document.getElementById('userFilter')?.value||'').toLowerCase(); document.querySelectorAll('#userRows tr[data-jid]').forEach(r=>{ r.style.display=r.textContent.toLowerCase().includes(q)?'':'none'; }); });
    document.querySelectorAll('#userRows [data-act]').forEach(b=>b.addEventListener('click', async()=>{
      const row=b.closest('tr'); const user=row?.dataset.jid; const act=b.dataset.act; if(!user||!act) return;
      if(act==='password'){ const password=prompt('Новый пароль'); if(!password) return; await fetch('/api/users/'+encodeURIComponent(user)+'/password',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({password})}); return; }
      if(act==='ban'){ const reason=prompt('Причина бана')||''; if(!confirm('Заблокировать '+user+'?')) return; await fetch('/api/users/'+encodeURIComponent(user)+'/ban',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({reason})}); renderUsers(); return; }
      if(act==='unban'){ await fetch('/api/users/'+encodeURIComponent(user)+'/unban',{method:'POST'}); renderUsers(); return; }
      if(act==='delete'){ if(!confirm('Удалить пользователя '+user+'?')) return; await fetch('/api/users/'+encodeURIComponent(user),{method:'DELETE'}); renderUsers(); }
    }));
  }

  async function renderRooms(){
    if(!$content) return; let rooms=[];
    try { rooms=await (await fetch('/api/rooms')).json(); } catch(e){ rooms=[]; } if(rooms.error) rooms=[];
    $content.innerHTML=`
      <div class="pageHead"><div><h1>MUC-комнаты / Каналы</h1><p>MUC ` + '`XEP-0045`' + `, persistent/moderated/members-only/public, MAM, roles.</p></div><button class="btn btnPrimary" id="newRoom">+ Канал</button></div>
      <div class="panel"><div class="tableWrap"><table><thead><tr><th>Название</th><th>JID</th><th>Тип</th><th class="right">Occupants</th><th>Флаги</th><th class="right">Действия</th></tr></thead><tbody>
      ${rooms.length?rooms.map(r=>`<tr data-room="${esc(r.name)}"><td><strong>${esc(r.title||r.name)}</strong><div class="sub">${esc(r.description||'')}</div></td><td class="mono muted">${esc(r.jid)}</td><td>${r.membersOnly?pill('private','pillAmber'):pill('public','pillGreen')}</td><td class="right">${esc(r.occupants??'—')}</td><td>${r.moderated?pill('moderated','pillBlue'):''} ${r.persistent?pill('persistent','pillPurple'):''} ${r.mam?pill('MAM','pillGreen'):''}</td><td class="actions"><button class="btn btnSm" data-act="member">+ member</button> <button class="btn btnSm" data-act="admin">+ admin</button> <button class="btn btnSm btnDanger" data-act="destroy">Удалить</button></td></tr>`).join(''):'<tr><td colspan="6" class="empty">Нет онлайн-комнат</td></tr>'}
      </tbody></table></div></div>`;
    document.getElementById('newRoom')?.addEventListener('click', async()=>{
      const name=prompt('Имя комнаты'); if(!name) return; const title=prompt('Название')||name; const description=prompt('Описание')||'';
      const membersOnly=confirm('Приватный канал / members-only?'); const owner=prompt('Owner JID или localpart')||'';
      await fetch('/api/rooms',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({name,title,description,membersOnly,public:!membersOnly,persistent:true,moderated:true,mam:true,owner})}); renderRooms();
    });
    document.querySelectorAll('[data-act]').forEach(b=>b.addEventListener('click',async()=>{
      const room=b.closest('tr')?.dataset.room; const act=b.dataset.act; if(!room||!act) return;
      if(act==='destroy'){ if(!confirm('Удалить комнату '+room+'?')) return; await fetch('/api/rooms/'+encodeURIComponent(room),{method:'DELETE'}); renderRooms(); return; }
      const jid=prompt('JID или localpart'); if(!jid) return; const affiliation=act==='admin'?'admin':'member';
      await fetch('/api/rooms/'+encodeURIComponent(room)+'/affiliation',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({jid,affiliation})}); renderRooms();
    }));
  }

  async function renderSessions(){
    if(!$content) return;
    let sessions=[]; let loadError='';
    try {
      const resp=await fetch('/api/sessions');
      const data=await resp.json().catch(()=>({}));
      if(!resp.ok || data.error) throw new Error(data.error || 'HTTP '+resp.status);
      sessions=Array.isArray(data) ? data : [];
    } catch(e){ loadError=e?.message || String(e); }
    if(loadError){
      $content.innerHTML=`<div class="pageHead"><div><h1>Сессии</h1><p>Активные XMPP-сессии ejabberd.</p></div></div><div class="empty">Не удалось загрузить сессии: ${esc(loadError)}</div>`;
      return;
    }
    const rows=sessions.map(s=>{
      const jid=s.jid || (s.fullJid||'').split('/')[0] || '';
      const resource=s.resource || (s.fullJid||'').split('/').slice(1).join('/') || '';
      const fullJid=s.fullJid || (jid + (resource?'/'+resource:''));
      return {s,jid,resource,fullJid,user:s.user||jid.split('@')[0]||'',host:s.host||(jid.split('@')[1]||'')||''};
    });
    $content.innerHTML=`
      <div class="pageHead"><div><h1>Сессии</h1><p>Активные подключения: JID, resource, IP, presence, uptime, node. Содержимое сообщений не показывается.</p></div><button class="btn" id="refreshSessions">Обновить</button></div>
      <div class="panel">
        <div class="toolbar"><input id="sessionFilter" placeholder="Фильтр по JID, resource, IP, node"/><button class="btn" id="applySessionFilter">Применить</button>${pill(sessions.length+' session(s)','pillGreen')}</div>
        <div class="tableWrap"><table>
          <thead><tr><th>JID</th><th>Resource</th><th>IP</th><th class="right">Port</th><th class="right">Priority</th><th>Show</th><th>Status</th><th>Uptime</th><th>Node</th><th>Connection</th><th class="right">Действия</th></tr></thead>
          <tbody id="sessionRows">
          ${rows.length?rows.map(({s,jid,resource,fullJid,user,host})=>`<tr data-jid="${esc(jid)}" data-user="${esc(user)}" data-host="${esc(host)}" data-resource="${esc(resource)}" data-full-jid="${esc(fullJid)}">
            <td class="mono"><strong>${esc(jid||'—')}</strong><div class="sub">${esc(fullJid)}</div></td>
            <td>${esc(resource||'—')}</td>
            <td class="mono">${esc(s.ip||'—')}</td>
            <td class="right mono">${esc(s.port ?? '—')}</td>
            <td class="right mono">${esc(s.priority ?? '—')}</td>
            <td>${s.show?pill(s.show,'pillBlue'):'—'}</td>
            <td>${esc(s.status||'')}</td>
            <td>${s.uptime == null ? '—' : fmtUptime(s.uptime)}</td>
            <td class="mono muted">${esc(s.node||'—')}</td>
            <td>${esc(s.connection||'—')}</td>
            <td class="actions"><button class="btn btnSm" data-act="kick_session">Отключить сессию</button> <button class="btn btnSm btnDanger" data-act="kick_user">Отключить пользователя</button></td>
          </tr>`).join(''):'<tr><td colspan="11" class="empty">Нет активных сессий</td></tr>'}
          </tbody></table></div></div>`;
    document.getElementById('refreshSessions')?.addEventListener('click', renderSessions);
    document.getElementById('applySessionFilter')?.addEventListener('click',()=>{
      const q=(document.getElementById('sessionFilter')?.value||'').toLowerCase();
      document.querySelectorAll('#sessionRows tr[data-jid]').forEach(r=>{ r.style.display=r.textContent.toLowerCase().includes(q)?'':'none'; });
    });
    document.querySelectorAll('#sessionRows [data-act]').forEach(b=>b.addEventListener('click',async()=>{
      const row=b.closest('tr'); if(!row) return; const act=b.dataset.act;
      const jid=row.dataset.jid||''; const user=row.dataset.user||jid.split('@')[0]||''; const host=row.dataset.host||(jid.split('@')[1]||'')||''; const resource=row.dataset.resource||'';
      const fullJid=row.dataset.fullJid||(jid + (resource?'/'+resource:''));
      async function postSession(action,payload){
        try {
          const resp=await fetch('/api/sessions/'+action,{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(payload)});
          const result=await resp.json().catch(()=>({}));
          if(!resp.ok || !result.ok){ alert('Не удалось выполнить '+action+': '+(result.error||resp.status)); return false; }
          return true;
        } catch(e){ alert('Не удалось выполнить '+action+': '+(e?.message||e)); return false; }
      }
      if(act==='kick_user'){
        if(!jid || !user) return; if(!confirm('Отключить пользователя '+jid+'? Будут закрыты все сессии.')) return;
        if(await postSession('kick_user',{jid,user,host})) renderSessions(); return;
      }
      if(act==='kick_session'){
        if(!jid || !user || !resource) return; if(!confirm('Отключить сессию '+fullJid+'?')) return;
        const reason=prompt('Причина отключения')||'admin panel';
        if(await postSession('kick_session',{jid,user,host,resource,reason})) renderSessions();
      }
    }));
  }

  let currentPage='dashboard';
  function renderPage(page){
    currentPage=page || 'dashboard';
    if(currentPage==='dashboard') renderDashboard();
    else if(currentPage==='users') renderUsers();
    else if(currentPage==='rooms' || currentPage==='channels' || currentPage==='groups') renderRooms();
    else if(currentPage==='sessions') renderSessions();
  }

  document.querySelectorAll('.nav a').forEach(a=>a.addEventListener('click',(e)=>{
    e.preventDefault(); document.querySelectorAll('.nav a').forEach(x=>x.classList.remove('active')); a.classList.add('active');
    renderPage(a.dataset.page || 'dashboard');
  }));
  renderDashboard(); setInterval(()=>{ if(currentPage==='dashboard') renderDashboard(); },5000);
})();
