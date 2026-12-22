'use strict';

const assert = require('node:assert/strict');
const { before, beforeEach, test } = require('node:test');

const PROYECTO = 'demo-myfinances';
for (const variable of ['FIRESTORE_EMULATOR_HOST', 'FIREBASE_AUTH_EMULATOR_HOST', 'FIREBASE_STORAGE_EMULATOR_HOST']) {
  if (!process.env[variable]) throw new Error(`${variable} no definido: las pruebas solo se ejecutan contra emuladores`);
}
process.env.GCLOUD_PROJECT = PROYECTO;
process.env.FIREBASE_CONFIG = JSON.stringify({ projectId: PROYECTO, storageBucket: `${PROYECTO}.appspot.com` });

const { getAuth } = require('firebase-admin/auth');
const { getFirestore } = require('firebase-admin/firestore');
const { getStorage } = require('firebase-admin/storage');
const { eliminarCuenta: funcion } = require('../index');
const { COLECCIONES, eliminarCuenta } = require('../eliminarCuenta');

const UID = 'ana';
// Identificadores que comparten prefijo con los perfiles de Ana
const AJENOS = ['anabel', 'ana_20', 'ana_3', 'otro', 'otro_2'];
let db; let bucket; let auth;

const servicios = () => ({ db, bucket, auth });
const llamar = (uid = UID, extra = {}) => funcion.run({
  auth: { uid, token: { auth_time: Date.now() / 1000, ...extra.token } },
  data: extra.data ?? { confirmacion: 'ELIMINAR' },
});

async function sembrar(perfil) {
  for (const coleccion of ['ingresos', 'ahorros', 'prestamos', 'gastos', 'deudas']) {
    for (const periodo of ['2020-0', '2026-11', '2027-0']) {
      await db.doc(`${coleccion}/${perfil}/${periodo}/1`).set({ monto: 1 });
    }
  }
  await db.doc(`listaGastos/${perfil}/todasListas/lista1`).set({ nombre: 'x' });
  await db.doc(`listaGastos/${perfil}/lista1/item1`).set({ monto: 1 });
  await db.doc(`listaGastos/${perfil}/listaHuerfana/item1`).set({ monto: 1 });
  await db.doc(`bvc_portfolio/${perfil}`).set({ selectedSymbols: ['BNC'] });
  await db.doc(`bvc_portfolio/${perfil}/positions/BNC`).set({ quantity: 1 });
  await bucket.file(`${perfil}/imagenesListas/1000`).save('foto');
}

// Lo que Datos Seguros guarda con el mismo uid, y un archivo del usuario fuera de la carpeta de Finanzas App
const DATOS_SEGUROS = ['contraseñas', 'cuentas', 'notas', 'tarjetas'];

async function sembrarDatosSeguros(uid) {
  for (const sub of DATOS_SEGUROS) await db.doc(`propietarios/${uid}/${sub}/1`).set({ dato: 'cifrado' });
  await bucket.file(`${uid}/otraApp/archivo`).save('ajeno');
}

async function comprobarDatosSeguros(uid) {
  for (const sub of DATOS_SEGUROS) {
    assert.equal((await db.doc(`propietarios/${uid}/${sub}/1`).get()).exists, true, sub);
  }
  assert.equal((await bucket.file(`${uid}/otraApp/archivo`).exists())[0], true);
}

async function contar(perfil) {
  let total = 0;
  for (const coleccion of COLECCIONES) {
    const documento = db.collection(coleccion).doc(perfil);
    if ((await documento.get()).exists) total++;
    for (const sub of await documento.listCollections()) total += (await sub.get()).size;
  }
  const [archivos] = await bucket.getFiles({ prefix: `${perfil}/imagenesListas/` });
  return total + archivos.length;
}

const existe = (uid) => auth.getUser(uid).then(() => true, (e) => {
  if (e.code === 'auth/user-not-found') return false;
  throw e;
});

before(() => { db = getFirestore(); bucket = getStorage().bucket(); auth = getAuth(); });

beforeEach(async () => {
  for (const coleccion of await db.listCollections()) await db.recursiveDelete(coleccion);
  await bucket.deleteFiles({ force: true });
  const { users } = await auth.listUsers();
  if (users.length) await auth.deleteUsers(users.map((u) => u.uid));

  await auth.createUser({ uid: UID });
  await auth.createUser({ uid: 'otro' });
  for (const perfil of [UID, `${UID}_2`, ...AJENOS]) await sembrar(perfil);
  await db.doc('imagenesListas/predefinida').set({ imagen: 'url' });
  await sembrarDatosSeguros(UID);
});

test('elimina ambos perfiles y la cuenta sin tocar a otros usuarios', async () => {
  const esperado = await contar('otro');
  assert.ok(esperado > 15);
  assert.deepEqual(await llamar(), { eliminada: true });

  assert.equal(await contar(UID), 0);
  assert.equal(await contar(`${UID}_2`), 0);
  assert.equal(await existe(UID), false);
  for (const perfil of AJENOS) assert.equal(await contar(perfil), esperado, perfil);
  assert.equal(await existe('otro'), true);
  assert.equal((await db.doc('imagenesListas/predefinida').get()).exists, true);
});

test('conserva los datos de Datos Seguros del mismo usuario', async () => {
  await llamar();
  assert.equal(await existe(UID), false);
  await comprobarDatosSeguros(UID);
});

test('repetir la eliminación es seguro', async () => {
  await llamar();
  assert.deepEqual(await llamar(), { eliminada: true });
});

test('un fallo de Storage conserva la cuenta y el reintento termina', async () => {
  const roto = { deleteFiles: async () => { throw new Error('sin red'); }, getFiles: async () => [[]] };
  await assert.rejects(eliminarCuenta({ ...servicios(), bucket: roto }, UID), /sin red/);
  assert.equal(await existe(UID), true);

  await llamar();
  assert.equal(await contar(UID) + await contar(`${UID}_2`), 0);
  assert.equal(await existe(UID), false);
});

test('no elimina la cuenta si el borrado no fue completo', async () => {
  let borrados = 0;
  const incompleto = { deleteFiles: async () => { borrados++; }, getFiles: (o) => bucket.getFiles(o) };
  await assert.rejects(eliminarCuenta({ ...servicios(), bucket: incompleto }, UID), /Quedaron datos/);
  assert.equal(borrados, 3 * 2);
  assert.equal(await existe(UID), true);
});

test('repite el borrado si otro dispositivo escribe antes de la comprobación', async () => {
  let escrito = false;
  const conEscritura = {
    getFiles: (o) => bucket.getFiles(o),
    deleteFiles: async (o) => {
      await bucket.deleteFiles(o);
      if (!escrito) await db.doc(`gastos/${UID}/2027-1/tardio`).set({ monto: 1 });
      escrito = true;
    },
  };
  await eliminarCuenta({ ...servicios(), bucket: conEscritura }, UID);
  assert.equal(await contar(UID), 0);
  assert.equal(await existe(UID), false);
});

test('un fallo de Authentication se propaga y permite reintentar', async () => {
  const caida = { deleteUser: async () => { throw Object.assign(new Error('caída'), { code: 'auth/internal-error' }); } };
  await assert.rejects(eliminarCuenta({ ...servicios(), auth: caida }, UID), /caída/);
  assert.equal(await existe(UID), true);
  await llamar();
  assert.equal(await existe(UID), false);
});

test('avisa si quedan datos después de eliminar la cuenta', async () => {
  let cuentaEliminada = false;
  const falla = {
    getFiles: (o) => bucket.getFiles(o),
    deleteFiles: async (o) => {
      if (cuentaEliminada) throw new Error('sin red');
      await bucket.deleteFiles(o);
    },
  };
  const authReal = { deleteUser: async (uid) => { await auth.deleteUser(uid); cuentaEliminada = true; } };
  const avisos = [];
  await eliminarCuenta({ db, bucket: falla, auth: authReal }, UID, (e) => avisos.push(e.message));
  assert.deepEqual(avisos, ['sin red']);
});

test('barre lo escrito por otro dispositivo durante el borrado', async () => {
  const authConEscritura = {
    deleteUser: async (uid) => {
      await db.doc(`gastos/${uid}/2027-1/tardio`).set({ monto: 1 });
      return auth.deleteUser(uid);
    },
  };
  await eliminarCuenta({ ...servicios(), auth: authConEscritura }, UID);
  assert.equal(await contar(UID), 0);
});

test('elimina más documentos que un lote', async () => {
  const lote = db.bulkWriter();
  for (let i = 0; i < 1200; i++) lote.set(db.doc(`gastos/${UID}/2026-5/${i}`), { monto: i });
  await lote.close();
  await llamar();
  assert.equal(await contar(UID), 0);
});

test('rechaza llamadas sin sesión, sin confirmación o con sesión antigua', async () => {
  const antes = await contar(UID);
  await assert.rejects(funcion.run({ data: { confirmacion: 'ELIMINAR' } }), { code: 'unauthenticated' });
  await assert.rejects(llamar(UID, { data: { uid: 'otro' } }), { code: 'invalid-argument' });
  await assert.rejects(llamar(UID, { token: { auth_time: Date.now() / 1000 - 3600 } }), { code: 'failed-precondition' });
  for (const invalido of [undefined, null, 'ayer', NaN, Date.now() / 1000 + 3600]) {
    await assert.rejects(llamar(UID, { token: { auth_time: invalido } }), { code: 'failed-precondition' }, String(invalido));
  }
  assert.equal(await contar(UID), antes);
  assert.equal(await existe(UID), true);
});

test('rechaza cuentas deshabilitadas y sesiones revocadas', async () => {
  const antes = await contar(UID);
  await auth.updateUser(UID, { disabled: true });
  await assert.rejects(llamar(), { code: 'unauthenticated' });
  await auth.updateUser(UID, { disabled: false });

  await auth.revokeRefreshTokens(UID);
  await assert.rejects(llamar(UID, { token: { auth_time: Date.now() / 1000 - 60 } }), { code: 'unauthenticated' });
  assert.equal(await contar(UID), antes);
  assert.equal(await existe(UID), true);
});

test('ignora un uid enviado por el cliente', async () => {
  const antes = await contar('otro');
  await llamar(UID, { data: { confirmacion: 'ELIMINAR', uid: 'otro' } });
  assert.equal(await contar('otro'), antes);
  assert.equal(await existe('otro'), true);
});
