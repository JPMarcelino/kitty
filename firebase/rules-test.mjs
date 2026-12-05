import { initializeApp, deleteApp } from 'firebase/app';
import { getAuth, createUserWithEmailAndPassword, updateProfile, deleteUser } from 'firebase/auth';
import { getFirestore, doc, collection, writeBatch, setDoc, updateDoc, getDoc, getDocs, query, where, orderBy,
  serverTimestamp, arrayUnion, arrayRemove, addDoc } from 'firebase/firestore';
import fs from 'fs';
const props = Object.fromEntries(fs.readFileSync(process.argv[2], 'utf8').trim().split('\n').map(l => l.split('=')));
const cfg = { apiKey: props.apiKey, projectId: props.projectId, appId: props.appId };
const stamp = Date.now();
async function user(name) {
  const app = initializeApp(cfg, name);
  const auth = getAuth(app);
  const c = await createUserWithEmailAndPassword(auth, `kitty-test-${name}-${stamp}@example.com`, 'test-pass-123');
  await updateProfile(c.user, { displayName: name });
  return { app, auth, db: getFirestore(app), uid: c.user.uid, name };
}
let pass = 0, fail = 0;
async function ok(label, p) { try { await p; pass++; console.log('  ok   ', label); } catch (e) { fail++; console.log('  FAIL ', label, '-', e.code || e.message); } }
async function denied(label, p) { try { await p; fail++; console.log('  FAIL ', label, '- was allowed'); } catch (e) { if (e.code === 'permission-denied') { pass++; console.log('  ok   ', label, '(denied)'); } else { fail++; console.log('  FAIL ', label, e.code || e.message); } } }
const ev = (u, kind, text, targets = [], refId = '') => ({ actorId: u.uid, actorName: u.name, kind, text, targets, refId, createdAt: serverTimestamp(), clientAt: Date.now() });

const owner = await user('Owner'), ana = await user('Ana'), eve = await user('Eve');
const today = new Date().toISOString().slice(0, 10);
const subRef = doc(collection(owner.db, 'subs')); const S = subRef.id; const code = 'T' + String(stamp).slice(-5);
console.log('invite-only');
const mkSub = (u, id, c) => { const b = writeBatch(u.db); const r = doc(u.db, 'subs', id);
  b.set(r, { name: 'X', emoji: 'x', color: 1, ownerId: u.uid, ownerName: u.name, totalCents: 100, currency: 'EUR', cycle: 'monthly', anchor: today,
    inviteCode: c, remindBefore: 3, note: '', archived: false, memberIds: [u.uid], allIds: [u.uid], createdAt: serverTimestamp(), updatedAt: serverTimestamp() });
  b.set(doc(u.db, 'subs', id, 'members', u.uid), { name: u.name, isOwner: true, state: 'active', joinedOn: today, shares: [], waived: [] });
  return b.commit(); };
await denied('untrusted stranger creates a sub', mkSub(eve, 'eve' + stamp, 'E' + stamp));
await denied('stranger marks themselves trusted', setDoc(doc(eve.db, 'users', eve.uid), { name: 'Eve', trusted: true }));
await ok('stranger writes own profile', setDoc(doc(eve.db, 'users', eve.uid), { name: 'Eve' }));
await denied('stranger marks Ana trusted', setDoc(doc(eve.db, 'users', ana.uid), { trusted: true }, { merge: true }));
// the project owner trusts "Owner" out of band (stands in for the private owners list)
const r = await fetch(`https://firestore.googleapis.com/v1/projects/${cfg.projectId}/databases/(default)/documents/users/${owner.uid}`, {
  method: 'PATCH', headers: { Authorization: 'Bearer ' + process.env.ADMIN_TOKEN, 'Content-Type': 'application/json' },
  body: JSON.stringify({ fields: { name: { stringValue: 'Owner' }, trusted: { booleanValue: true } } }) });
if (!r.ok) throw new Error('admin write failed ' + r.status);
await denied('trusted Owner un-trusts... (only true allowed)', setDoc(doc(owner.db, 'users', eve.uid), { trusted: false }, { merge: true }));
await denied('Owner keeps trusted when editing profile, cannot drop it', setDoc(doc(owner.db, 'users', owner.uid), { trusted: false }, { merge: true }));
await ok('Owner edits own profile keeping trust', setDoc(doc(owner.db, 'users', owner.uid), { name: 'Owner' }, { merge: true }));
console.log('create');
{
  const b = writeBatch(owner.db);
  b.set(subRef, { name: 'Spotify', emoji: '🎵', color: 1, ownerId: owner.uid, ownerName: 'Owner', totalCents: 1799, currency: 'EUR', cycle: 'monthly', anchor: today,
    inviteCode: code, remindBefore: 3, note: '', archived: false, memberIds: [owner.uid], allIds: [owner.uid], createdAt: serverTimestamp(), updatedAt: serverTimestamp() });
  b.set(doc(owner.db, 'subs', S, 'members', owner.uid), { name: 'Owner', isOwner: true, state: 'active', joinedOn: today, shares: [], waived: [] });
  b.set(doc(owner.db, 'invites', code), { subId: S, ownerId: owner.uid, ownerName: 'Owner', name: 'Spotify', emoji: '🎵', totalCents: 1799, currency: 'EUR', cycle: 'monthly' });
  b.set(doc(collection(owner.db, 'subs', S, 'events')), ev(owner, 'created', 'started'));
  await ok('owner creates sub + member + invite + event in one batch', b.commit());
}
await ok('owner lists own subs', getDocs(query(collection(owner.db, 'subs'), where('allIds', 'array-contains', owner.uid))));
await denied('stranger reads sub', getDoc(doc(eve.db, 'subs', S)));
await denied('stranger lists invites', getDocs(collection(eve.db, 'invites')));
await ok('anyone signed in can get an invite by code', getDoc(doc(ana.db, 'invites', code)));
console.log('join');
const joinRef = doc(collection(ana.db, 'subs', S, 'requests'));
await denied('join with wrong code', setDoc(doc(collection(eve.db, 'subs', S, 'requests')), { kind: 'join', userId: eve.uid, userName: 'Eve', state: 'pending', code: 'WRONG1', required: [owner.uid], responses: {}, note: '', createdAt: serverTimestamp() }));
await ok('Ana asks to join with the code', setDoc(joinRef, { kind: 'join', userId: ana.uid, userName: 'Ana', state: 'pending', code, required: [owner.uid], responses: {}, note: 'hi', createdAt: serverTimestamp() }));
await ok('Ana can read her own join request', getDoc(joinRef));
await denied('Ana approves herself', updateDoc(joinRef, { state: 'accepted' }));
await denied('Ana adds herself to memberIds', updateDoc(doc(ana.db, 'subs', S), { memberIds: arrayUnion(ana.uid), allIds: arrayUnion(ana.uid) }));
{
  const b = writeBatch(owner.db);
  b.update(doc(owner.db, 'subs', S, 'requests', joinRef.id), { state: 'accepted', [`responses.${owner.uid}`]: 'accepted', resolvedAt: serverTimestamp(), resolveNote: '' });
  b.set(doc(owner.db, 'subs', S, 'members', ana.uid), { name: 'Ana', isOwner: false, state: 'active', joinedOn: today, shares: [{ from: today, cents: 450 }], waived: [] });
  b.update(doc(owner.db, 'subs', S), { memberIds: arrayUnion(ana.uid), allIds: arrayUnion(ana.uid) });
  b.set(doc(owner.db, 'users', ana.uid), { trusted: true }, { merge: true });
  b.set(doc(collection(owner.db, 'subs', S, 'events')), ev(owner, 'joined', 'Ana joined', [], joinRef.id));
  await ok('owner approves Ana (batch)', b.commit());
}
await ok('Ana now reads the sub, members, payments, events', Promise.all([getDoc(doc(ana.db, 'subs', S)), getDocs(collection(ana.db, 'subs', S, 'members')),
  getDocs(query(collection(ana.db, 'subs', S, 'payments'), orderBy('createdAt', 'desc'))), getDocs(query(collection(ana.db, 'subs', S, 'events'), orderBy('createdAt', 'desc')))]));
await denied('Ana edits the sub price', updateDoc(doc(ana.db, 'subs', S), { totalCents: 1 }));
await denied('Ana changes her own share', updateDoc(doc(ana.db, 'subs', S, 'members', ana.uid), { shares: [] }));
await ok('approved Ana can now share her own sub', mkSub(ana, 'ana' + stamp, 'A' + String(stamp).slice(-5)));
console.log('payments');
const payRef = doc(collection(ana.db, 'subs', S, 'payments'));
{
  const b = writeBatch(ana.db);
  b.set(payRef, { userId: ana.uid, userName: 'Ana', amountCents: 450, method: 'mbway', note: '', state: 'pending', createdBy: ana.uid, createdAt: serverTimestamp(), resolveNote: '' });
  b.set(doc(collection(ana.db, 'subs', S, 'events')), ev(ana, 'payment', 'Ana paid', [owner.uid, ana.uid], payRef.id));
  await ok('Ana reports a payment', b.commit());
}
await denied('Ana marks her payment confirmed', setDoc(doc(collection(ana.db, 'subs', S, 'payments')), { userId: ana.uid, userName: 'Ana', amountCents: 999, method: '', note: '', state: 'confirmed', createdBy: ana.uid, createdAt: serverTimestamp(), resolveNote: '' }));
await denied('Ana confirms her own pending payment', updateDoc(payRef, { state: 'confirmed' }));
await denied('Ana reports a payment for someone else', setDoc(doc(collection(ana.db, 'subs', S, 'payments')), { userId: owner.uid, userName: 'x', amountCents: 1, method: '', note: '', state: 'pending', createdBy: ana.uid, createdAt: serverTimestamp(), resolveNote: '' }));
{
  const b = writeBatch(owner.db);
  b.update(doc(owner.db, 'subs', S, 'payments', payRef.id), { state: 'confirmed', resolvedAt: serverTimestamp(), resolveNote: '' });
  b.set(doc(collection(owner.db, 'subs', S, 'events')), ev(owner, 'payment', 'confirmed', [ana.uid, owner.uid], payRef.id));
  await ok('owner confirms it', b.commit());
}
await ok('owner records a cash payment', setDoc(doc(collection(owner.db, 'subs', S, 'payments')), { userId: ana.uid, userName: 'Ana', amountCents: 100, method: 'cash', note: '', state: 'confirmed', createdBy: owner.uid, createdAt: serverTimestamp(), resolveNote: '' }));
const pay2 = doc(collection(ana.db, 'subs', S, 'payments'));
await ok('Ana reports another', setDoc(pay2, { userId: ana.uid, userName: 'Ana', amountCents: 5, method: '', note: '', state: 'pending', createdBy: ana.uid, createdAt: serverTimestamp(), resolveNote: '' }));
await ok('Ana withdraws it', updateDoc(pay2, { state: 'cancelled' }));
console.log('split + requests');
const splitRef = doc(collection(owner.db, 'subs', S, 'requests'));
await ok('owner proposes a split raising Ana', setDoc(splitRef, { kind: 'split', userId: owner.uid, userName: 'Owner', state: 'pending', totalCents: 1999, shares: { [ana.uid]: 600 }, from: today, required: [ana.uid], responses: {}, note: '', createdAt: serverTimestamp() }));
await denied('Ana answers on behalf of someone else', updateDoc(doc(ana.db, 'subs', S, 'requests', splitRef.id), { [`responses.${owner.uid}`]: 'accepted' }));
await denied('Ana accepts and flips state to accepted', updateDoc(doc(ana.db, 'subs', S, 'requests', splitRef.id), { [`responses.${ana.uid}`]: 'accepted', state: 'accepted' }));
await ok('Ana agrees', updateDoc(doc(ana.db, 'subs', S, 'requests', splitRef.id), { [`responses.${ana.uid}`]: 'accepted' }));
{
  const b = writeBatch(owner.db);
  b.update(doc(owner.db, 'subs', S, 'requests', splitRef.id), { state: 'accepted', resolvedAt: serverTimestamp() });
  b.update(doc(owner.db, 'subs', S), { totalCents: 1999, updatedAt: serverTimestamp() });
  b.update(doc(owner.db, 'subs', S, 'members', ana.uid), { shares: [{ from: today, cents: 600 }] });
  await ok('owner applies the agreed split', b.commit());
}
const shareRef = doc(collection(ana.db, 'subs', S, 'requests'));
await ok('Ana proposes a different share', setDoc(shareRef, { kind: 'share', userId: ana.uid, userName: 'Ana', state: 'pending', cents: 500, required: [owner.uid], responses: {}, note: '', createdAt: serverTimestamp() }));
await denied('Ana proposes a split (owner only)', setDoc(doc(collection(ana.db, 'subs', S, 'requests')), { kind: 'split', userId: ana.uid, userName: 'Ana', state: 'pending', totalCents: 1, shares: {}, from: today, required: [], responses: {}, note: '', createdAt: serverTimestamp() }));
await ok('owner declines share', updateDoc(doc(owner.db, 'subs', S, 'requests', shareRef.id), { state: 'declined' }));
await ok('Ana messages the group', addDoc(collection(ana.db, 'subs', S, 'events'), ev(ana, 'message', 'thanks!')));
await denied('Ana posts as the owner', addDoc(collection(ana.db, 'subs', S, 'events'), { ...ev(ana, 'message', 'fake'), actorId: owner.uid }));
await denied('stranger posts a message', addDoc(collection(eve.db, 'subs', S, 'events'), ev(eve, 'message', 'spam')));
const leaveRef = doc(collection(ana.db, 'subs', S, 'requests'));
await ok('Ana asks to leave', setDoc(leaveRef, { kind: 'leave', userId: ana.uid, userName: 'Ana', state: 'pending', required: [owner.uid], responses: {}, note: '', createdAt: serverTimestamp() }));
{
  const b = writeBatch(owner.db);
  b.update(doc(owner.db, 'subs', S, 'requests', leaveRef.id), { state: 'accepted' });
  b.update(doc(owner.db, 'subs', S, 'members', ana.uid), { state: 'left', leftOn: today });
  b.update(doc(owner.db, 'subs', S), { memberIds: arrayRemove(ana.uid) });
  await ok('owner accepts leave', b.commit());
}
await ok('Ana can still see her history after leaving', getDocs(collection(ana.db, 'subs', S, 'payments')));
await denied('Ana (left) proposes a share', setDoc(doc(collection(ana.db, 'subs', S, 'requests')), { kind: 'share', userId: ana.uid, userName: 'Ana', state: 'pending', cents: 1, required: [owner.uid], responses: {}, note: '', createdAt: serverTimestamp() }));
await ok('Ana can ask to re-join', setDoc(doc(collection(ana.db, 'subs', S, 'requests')), { kind: 'join', userId: ana.uid, userName: 'Ana', state: 'pending', code, required: [owner.uid], responses: {}, note: '', createdAt: serverTimestamp() }));
await denied('stranger edits Ana profile', setDoc(doc(eve.db, 'users', ana.uid), { name: 'pwned' }));
await ok('Ana edits own profile', setDoc(doc(ana.db, 'users', ana.uid), { name: 'Ana', payMethods: [] }, { merge: true }));

console.log(`\n${pass} passed, ${fail} failed`);
// clean up test accounts (their docs stay harmless; delete accounts)
for (const u of [owner, ana, eve]) { try { await deleteUser(u.auth.currentUser); } catch {} await deleteApp(u.app); }
console.log(JSON.stringify({ subs: [S, 'ana' + stamp], code, users: [owner.uid, ana.uid, eve.uid] }));
process.exit(fail ? 1 : 0);
