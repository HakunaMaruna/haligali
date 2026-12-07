(function(){
  const modal = document.getElementById('modal');
  const open = () => { modal.hidden = false; };
  const close = () => { modal.hidden = true; };
  const btn = document.getElementById('createChannel');
  if (btn) btn.addEventListener('click', open);
  const closeBtn = document.getElementById('closeModal'); if (closeBtn) closeBtn.addEventListener('click', close);
  const cancel = document.getElementById('cancelModal'); if (cancel) cancel.addEventListener('click', close);
  modal?.addEventListener('click', (e) => { if (e.target === modal) close(); });
  document.addEventListener('keydown', (e) => { if (e.key === 'Escape') close(); });
})();
