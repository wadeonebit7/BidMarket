import {initializeApp} from 'firebase-admin/app';
import {getAuth} from 'firebase-admin/auth';
import {getDatabase} from 'firebase-admin/database';
import {getStorage} from 'firebase-admin/storage';
import {onCall, HttpsError} from 'firebase-functions/v2/https';
import {setGlobalOptions} from 'firebase-functions/v2';
import {Publication, settle, bid} from './domain';

initializeApp();
setGlobalOptions({region: 'us-central1', minInstances: 0, maxInstances: 2, concurrency: 20});
const db = getDatabase();
type Obj = Record<string, any>;
function requireValue(ok: unknown, message: string): asserts ok {
  if (!ok) throw new HttpsError('failed-precondition', message);
}
function key(value: unknown): string {
  requireValue(typeof value === 'string' && /^[A-Za-z0-9_-]{1,128}$/.test(value), 'Identificador inválido'); return value;
}
function text(value: unknown, max: number, min = 1): string {
  requireValue(typeof value === 'string' && value.trim().length >= min && value.trim().length <= max, 'Texto inválido'); return value.trim();
}
function integer(value: unknown, min = 1, max = 1e12): number {
  requireValue(Number.isSafeInteger(value) && Number(value) >= min && Number(value) <= max, 'Número inválido'); return Number(value);
}
async function profile(uid: string): Promise<Obj> {
  const p = (await db.ref(`bmProfiles/profiles/${uid}`).get()).val();
  requireValue(p && p.active !== false, 'Completa tu perfil para continuar'); return p;
}
async function project(p: Publication): Promise<void> {
  // A versioned projection cannot overwrite a newer concurrent edit or closure.
  let changed = false;
  await db.ref(`bmCatalog/${p.id}`).transaction(old => {
    changed = false;
    if (old && old.version >= p.version) return;
    changed = true;
    return {id: p.id, seller: p.seller, version: p.version, updatedAt: p.updatedAt, status: p.status};
  });
  if (changed) await db.ref(`bmSignals/${p.seller}/publications`).set(Date.now());
}
async function market(id: string): Promise<Publication> {
  const ref = db.ref(`bmMarkets/${id}`);
  const result = await ref.transaction((m: Obj | null) => {
    if (!m?.publicacion) return m || null;
    if (settle(m.publicacion, Date.now()) && m.publicacion.winner) {
      m.sale = {buyer: m.publicacion.winner, seller: m.publicacion.seller, amount: m.publicacion.amount,
        createdAt: m.publicacion.closedAt, status: 'CONFIRMADA'};
    }
    return m;
  });
  const p = result.snapshot.child('publicacion').val() as Publication;
  requireValue(p, 'Publicación inexistente');
  // Repair projections even if a previous request committed but lost its response.
  await project(p); return p;
}
async function decorate(p: Publication): Promise<Obj> {
  const uids = [...new Set([p.seller, p.leader, p.winner].filter(Boolean))];
  const people: Obj = {};
  for (const uid of uids) people[uid] = await profile(uid);
  return {...p, people};
}
async function photos(uid: string, input: unknown): Promise<{path: string; url: string}[]> {
  requireValue(Array.isArray(input) && input.length >= 1 && input.length <= 10, 'Agrega de 1 a 10 fotos');
  const output = [];
  for (const item of input) {
    const path = text(item.path, 250); requireValue(path.startsWith(`media/${uid}/`) && path.split('/').length === 3, 'Foto ajena');
    const [meta] = await getStorage().bucket().file(path).getMetadata();
    requireValue(Number(meta.size) <= 2 * 1024 * 1024 && meta.contentType === 'image/jpeg', 'Foto inválida');
    const token = String(meta.metadata?.firebaseStorageDownloadTokens || '').split(',')[0];
    requireValue(token, 'La foto no tiene URL de descarga');
    output.push({path, url: `https://firebasestorage.googleapis.com/v0/b/${meta.bucket}/o/${encodeURIComponent(path)}?alt=media&token=${token}`});
  }
  requireValue(new Set(output.map(p => p.path)).size === output.length, 'No repitas fotografías');
  return output;
}
/** Every mutation requires Firebase auth and a client operation ID; no offline queue. */
export const mercado = onCall(async request => {
  const uid = request.auth?.uid;
  if (!uid) throw new HttpsError('unauthenticated', 'Inicia sesión');
  const account = await getAuth().getUser(uid);
  requireValue(!account.disabled, 'Cuenta suspendida');
  const d: Obj = request.data || {};
  const action = text(d.action, 40);
  if (action === 'profileGet') {
    const p = (await db.ref(`bmProfiles/profiles/${uid}`).get()).val();
    requireValue(!p || p.active !== false, 'Cuenta suspendida');
    return {profile: p, email: account.email || '', password: account.providerData.some(x => x.providerId === 'password'), google: account.providerData.some(x => x.providerId === 'google.com')};
  }
  if (action === 'username') {
    const name = text(d.username, 30).toLowerCase();
    requireValue(/^[a-z0-9_]{3,30}$/.test(name), 'Usuario: 3 a 30 letras, números o guiones bajos');
    const owner = (await db.ref(`bmProfiles/usernames/${name}`).get()).val(); return {available: !owner || owner === uid};
  }
  if (action === 'profileSave') {
    const name = text(d.name, 80), username = text(d.username, 30).toLowerCase(), description = text(d.description || '', 500, 0);
    requireValue(/^[a-z0-9_]{3,30}$/.test(username), 'Nombre de usuario inválido');
    const photo = d.photo ? (await photos(uid, [d.photo]))[0] : null;
    let error = '';
    const result = await db.ref('bmProfiles').transaction((state: Obj | null) => {
      state ||= {}; state.profiles ||= {}; state.usernames ||= {};
      const owner = state.usernames[username];
      if (owner && owner !== uid) {error = 'Ese nombre de usuario ya está en uso'; return;}
      const old = state.profiles[uid];
      if (old?.active === false) {error = 'Cuenta suspendida'; return;}
      if (old?.username && old.username !== username) delete state.usernames[old.username];
      state.usernames[username] = uid;
      state.profiles[uid] = {uid, name, username, description, photo, active: true}; return state;
    });
    requireValue(result.committed, error || 'No se pudo guardar el perfil');
    await db.ref(`bmSignals/${uid}/profile`).set(Date.now());
    return {profile: result.snapshot.child(`profiles/${uid}`).val()};
  }
  await profile(uid);
  if (action === 'sync') {
    const catalogQuery = db.ref('bmCatalog').orderByChild('status').startAt('Activo');
    const cat = await (d.before ? catalogQuery.endBefore('Activo',key(d.before)) : catalogQuery.endAt('Activo')).limitToLast(30).get();
    let ownQuery = db.ref('bmCatalog').orderByChild('seller').startAt(uid);
    const own = await (d.ownBefore ? ownQuery.endBefore(uid,key(d.ownBefore)) : ownQuery.endAt(uid)).limitToLast(30).get();
    const saved = (await db.ref(`bmSaved/${uid}`).get()).val() || {};
    let chatQuery = db.ref(`bmChatIndex/${uid}`).orderByValue();
    if(d.chatBefore) chatQuery=chatQuery.endBefore(integer(d.chatBefore),key(d.chatKey));
    const chatIndex=await chatQuery.limitToLast(30).get();
    const ids = new Set<string>([...Object.keys(cat.val() || {}), ...Object.keys(own.val() || {}), ...Object.keys(saved).filter(k=>!d.savedBefore || k<key(d.savedBefore)).sort().slice(-30)]);
    if (Array.isArray(d.ids)) for (const id of d.ids.slice(0, 100)) ids.add(key(id));
    const chats: Obj[] = [];
    for (const chatId of Object.keys(chatIndex.val() || {})) {
      const c = (await db.ref(`bmChats/${chatId}/meta`).get()).val();
      if (!c || (c.buyer !== uid && c.seller !== uid)) continue;
      ids.add(c.publication); chats.push({...c, id: chatId, people: {[c.buyer]: await profile(c.buyer), [c.seller]: await profile(c.seller)}});
    }
    const publications = [];
    for (const id of ids) {
      const exists = (await db.ref(`bmMarkets/${id}/publicacion/id`).get()).exists();
      if (exists) publications.push(await decorate(await market(id)));
    }
    const chatKeys=Object.keys(chatIndex.val() || {});
    const oldestChat=chatKeys.sort((a,b)=>chatIndex.val()[a]-chatIndex.val()[b] || a.localeCompare(b))[0] || '';
    const savedKeys=Object.keys(saved).filter(k=>!d.savedBefore || k<d.savedBefore).sort().slice(-30);
    return {publications, chats, saved, nextOwn:Object.keys(own.val() || {})[0] || '', moreOwn:own.numChildren()===30,
      nextChat:oldestChat, nextChatDate:oldestChat?chatIndex.val()[oldestChat]:0, moreChat:chatIndex.numChildren()===30,
      nextSaved:savedKeys[0] || '', moreSaved:savedKeys.length===30, profile: await profile(uid), email: account.email || '', password: account.providerData.some(x=>x.providerId==='password'), google: account.providerData.some(x=>x.providerId==='google.com'), next: Object.keys(cat.val() || {})[0] || '', more: cat.numChildren() === 30};
  }
  if (action === 'cleanup') {
    const references = new Set<string>();
    const own = await db.ref('bmCatalog').orderByChild('seller').equalTo(uid).get();
    for (const id of Object.keys(own.val() || {})) {
      const p = (await db.ref('bmMarkets/'+id+'/publicacion').get()).val();
      for (const photo of p?.photos || []) references.add(photo.path);
    }
    const current = await profile(uid); if (current.photo) references.add(current.photo.path);
    const [files] = await getStorage().bucket().getFiles({prefix: 'media/'+uid+'/', maxResults: 200, autoPaginate: false});
    for (const file of files) if (!references.has(file.name) && Date.now()-Date.parse(file.metadata.timeCreated || '') > 3600000)
      await file.delete({ignoreNotFound: true});
    return {ok:true};
  }
  if (action === 'messages') {
    const id = key(d.chat); const c = (await db.ref(`bmChats/${id}/meta`).get()).val();
    requireValue(c && (c.buyer === uid || c.seller === uid), 'Chat privado');
    let q = db.ref(`bmChats/${id}/messages`).orderByChild('sequence');
    if (d.before) q = q.endBefore(integer(d.before));
    const messages = (await q.limitToLast(50).get()).val() || {};
    return {meta: c, messages};
  }
  if (action === 'saved') {
    const id = key(d.id), p = await market(id);
    requireValue(p.seller !== uid, 'No puedes guardar tu propia publicación');
    requireValue(typeof d.saved === 'boolean', 'Estado inválido');
    requireValue(!d.saved || p.status === 'Activo', 'Publicación no disponible');
    await db.ref(`bmSaved/${uid}/${id}`).set(d.saved ? Date.now() : null);
    await db.ref(`bmSignals/${uid}/saved`).set(Date.now()); return {saved: d.saved};
  }
  const operation = key(d.operation);
  if (action === 'save' || action === 'state' || action === 'bid') {
    const id = key(d.id), ref = db.ref(`bmMarkets/${id}`);
    const receipt = (await ref.child(`operations/${operation}`).get()).val();
    if (receipt) {requireValue(receipt.uid === uid && receipt.action === action, 'Operación ajena');return {publication: await decorate(await market(id))};}
    let previous: Publication | undefined, prepared: Obj = {};
    if (action === 'save') {
      prepared = {title: text(d.title, 120), description: text(d.description || '', 5000, 0), price: integer(d.price),
        category: integer(d.category, 1, 8), condition: text(d.condition, 40), location: text(d.location, 150), mode: d.mode};
      requireValue(['VENTA', 'SUBASTA'].includes(prepared.mode), 'Modalidad inválida');
      requireValue(['Nuevo', 'Usado como nuevo', 'Buen Estado', 'Aceptable'].includes(prepared.condition), 'Condición inválida');
      prepared.photos = await photos(uid, d.photos);
      prepared.start = prepared.mode === 'SUBASTA' ? integer(d.start, 0, 9e15) : 0;
      prepared.end = prepared.mode === 'SUBASTA' ? integer(d.end, 0, 9e15) : 0;
      requireValue(prepared.mode !== 'SUBASTA' || (prepared.end > prepared.start && prepared.end > Date.now()), 'Fechas inválidas');
      if (d.lat != null || d.lon != null) {
        requireValue(Number.isFinite(d.lat) && Math.abs(d.lat) <= 90 && Number.isFinite(d.lon) && Math.abs(d.lon) <= 180, 'Ubicación inválida');
        prepared.lat = d.lat; prepared.lon = d.lon;
      }
    }
    let error = '';
    const result = await ref.transaction((m: Obj | null) => {
      m ||= {}; m.operations ||= {};
      const receipt = m.operations[operation];
      if (receipt) {if (receipt.uid !== uid || receipt.action !== action) return; return m;}
      const now = Date.now(); let p = m.publicacion as Publication | undefined;
      if (!p && (action !== 'save' || Number(d.version) !== 0)) return null;
      if (p) { previous = {...p}; settle(p, now); }
      try {
        if (action === 'save') {
          requireValue(!p || p.seller === uid, 'Solo el propietario puede editar');
          requireValue((!p && Number(d.version) === 0) || (p && p.version === d.version), 'La publicación cambió; vuelve a abrirla');
          requireValue(!p || (['Activo', 'Pausado'].includes(p.status) && !p.leader && !p.closedAt), 'Esta publicación no admite edición');
          p = {...prepared, id, seller: uid, status: p?.status || 'Activo', version: (p?.version || 0) + 1,
            createdAt: p?.createdAt || now, updatedAt: now, auctionStatus: prepared.start > now ? 'PROGRAMADA' : 'ACTIVA',
            amount: 0, leader: '', winner: '', closedAt: 0} as Publication;
          m.publicacion = p;
        } else {
          requireValue(p, 'Publicación inexistente');
          if (action === 'bid') {bid(p, uid, integer(d.amount), now);m.bids ||= {};m.bids[operation]={uid,amount:p.amount,createdAt:now};}
          else {
            requireValue(p.seller === uid && p.version === d.version, 'Publicación ajena o desactualizada');
            requireValue(['Activo', 'Pausado'].includes(p.status) && ['Activo', 'Pausado', 'Borrado'].includes(d.status), 'Transición inválida');
            requireValue(d.status !== 'Activo' || !p.closedAt, 'La subasta ya terminó');
            requireValue(!p.leader, 'Una subasta con ofertas no puede pausarse ni retirarse');
            p.status = d.status; p.updatedAt = now; p.version++;
            if (d.status === 'Borrado' && p.mode === 'SUBASTA') p.auctionStatus = 'CANCELADA';
          }
        }
        m.operations[operation] = {uid, action, version: p.version}; return m;
      } catch (e) { error = e instanceof Error ? e.message : 'Operación inválida'; return; }
    });
    if (!result.committed) {if (previous) await market(id); throw new HttpsError('failed-precondition', error || 'Operación no confirmada');}
    const p = result.snapshot.child('publicacion').val() as Publication; await project(p);
    return {publication: await decorate(p)};
  }
  if (action === 'send' || action === 'read') {
    const publication = key(d.publication), p = await market(publication);
    const buyer = uid === p.seller ? key(d.buyer || p.winner) : uid;
    const id = `${publication}_${buyer}`;
    requireValue(buyer !== p.seller, 'No puedes escribirte a ti mismo');
    if (p.mode === 'SUBASTA') requireValue(p.auctionStatus === 'FINALIZADA' && p.winner === buyer, 'Solo el ganador puede conversar tras el cierre');
    let error = '';
    const result = await db.ref(`bmMarkets/${publication}`).transaction((m: Obj | null) => {
      if(!m?.publicacion)return null;
      const current = m.publicacion as Publication;
      if(current.mode === 'SUBASTA' && (current.auctionStatus !== 'FINALIZADA' || current.winner !== buyer)){error='Solo el ganador puede conversar tras el cierre';return;}
      m.chats ||= {};
      const c: Obj=m.chats[buyer] || {};
      c.operations ||= {};
      if (c.operations[operation]) {if(c.operations[operation].uid !== uid || c.operations[operation].action !== action) return; return m;}
      if (c.meta && c.meta.buyer !== uid && c.meta.seller !== uid) {error = 'Chat privado'; return;}
      if (action === 'send') {
        if (current.status === 'Borrado' || (!c.meta && current.mode === 'VENTA' && (current.status !== 'Activo' || uid === current.seller))) {error = 'Publicación no disponible'; return;}
        const message = text(d.text, 2000); c.messages ||= {};
        const sequence = (c.meta?.sequence || 0) + 1;
        c.meta ||= {publication, buyer, seller: p.seller, createdAt: Date.now(), buyerRead: 0, sellerRead: 0};
        c.messages[operation] = {sequence, author: uid, text: message, sentAt: Date.now()};
        Object.assign(c.meta, {sequence, last: message, updatedAt: c.messages[operation].sentAt});
      } else {
        if (!c.meta) return null;
        const field = uid === buyer ? 'buyerRead' : 'sellerRead';
        c.meta[field] = Math.max(c.meta[field] || 0, Math.min(integer(d.until, 0), c.meta.sequence));
      }
      c.operations[operation] = {uid, action}; c.meta.revision=(c.meta.revision || 0)+1; m.chats[buyer]=c; return m;
    });
    requireValue(result.committed, error || 'No se pudo guardar el mensaje');
    const chat=result.snapshot.child('chats/'+buyer).val();
    const meta=chat?.meta;
    requireValue(meta, 'Chat inexistente');
    await db.ref(`bmChats/${id}`).transaction(old=>{
      if(old?.meta?.revision >= meta.revision)return;
      return chat;
    });
    for (const person of [buyer, p.seller]) {
      await db.ref(`bmChatIndex/${person}/${id}`).transaction(old => Math.max(Number(old || 0), meta.updatedAt));
      await db.ref(`bmSignals/${person}/chats`).set(Date.now());
    }
    return {chat: id};
  }
  throw new HttpsError('invalid-argument', 'Acción desconocida');
});
