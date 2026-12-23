'use strict';

// Recorre el protocolo real: la función servida por el emulador y tokens de identidad de Authentication
const assert = require('node:assert/strict');
const { before, beforeEach, test } = require('node:test');

const PROYECTO = 'demo-myfinances';
for (const variable of ['FIRESTORE_EMULATOR_HOST', 'FIREBASE_AUTH_EMULATOR_HOST', 'FIREBASE_STORAGE_EMULATOR_HOST']) {
  if (!process.env[variable]) throw new Error(`${variable} no definido: las pruebas solo se ejecutan contra emuladores`);
}

process.env.FIREBASE_CONFIG = JSON.stringify({ projectId: PROYECTO, storageBucket: `${PROYECTO}.appspot.com` });

const { initializeApp } = require('firebase-admin/app');
const { getAuth } = require('firebase-admin/auth');
const { getFirestore } = require('firebase-admin/firestore');

const URL_FUNCION = `http://127.0.0.1:15001/${PROYECTO}/us-central1/eliminarCuenta`;
const app = initializeApp({ projectId: PROYECTO }, 'http');
const db = getFirestore(app);
const auth = getAuth(app);

async function llamar(token, data = { confirmacion: 'ELIMINAR' }, url = URL_FUNCION) {
  const respuesta = await fetch(url, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', ...(token && { Authorization: `Bearer ${token}` }) },
    body: JSON.stringify({ data }),
  });
  const cuerpo = await respuesta.json();
  return { http: respuesta.status, estado: cuerpo.error?.status, resultado: cuerpo.result };
}

async function iniciarSesion(email) {
  const respuesta = await fetch(
    `http://${process.env.FIREBASE_AUTH_EMULATOR_HOST}/identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=demo`,
    { method: 'POST', headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ email, password: 'secreta1', returnSecureToken: true }) },
  );
  return (await respuesta.json()).idToken;
}

// El emulador acepta tokens sin firma: permite variar un solo campo de un token por lo demás correcto
function alterar(token, cambios) {
  const [cabecera, contenido] = token.split('.');
  const datos = { ...JSON.parse(Buffer.from(contenido, 'base64url')), ...cambios };
  return `${cabecera}.${Buffer.from(JSON.stringify(datos)).toString('base64url')}.`;
}

const existe = (uid) => auth.getUser(uid).then(() => true, () => false);
const tieneDatos = async (uid) => (await db.doc(`gastos/${uid}/2027-0/1`).get()).exists;

before(() => assert.match(process.env.GCLOUD_PROJECT ?? PROYECTO, /^demo-/));

beforeEach(async () => {
  const { users } = await auth.listUsers();
  if (users.length) await auth.deleteUsers(users.map((u) => u.uid));
  for (const uid of ['eva', 'leo']) {
    await auth.createUser({ uid, email: `${uid}@demo.test`, password: 'secreta1' });
    await db.doc(`gastos/${uid}/2027-0/1`).set({ monto: 1 });
    await db.doc(`gastos/${uid}_2/2027-0/1`).set({ monto: 1 });
    await db.doc(`propietarios/${uid}/cuentas/1`).set({ dato: 'cifrado' });
  }
});

test('un usuario elimina su cuenta y solo la suya', async () => {
  const respuesta = await llamar(await iniciarSesion('eva@demo.test'), { confirmacion: 'ELIMINAR', uid: 'leo' });
  assert.deepEqual(respuesta, { http: 200, estado: undefined, resultado: { eliminada: true } });

  assert.equal(await existe('eva'), false);
  assert.equal(await tieneDatos('eva') || await tieneDatos('eva_2'), false);
  assert.equal(await existe('leo') && await tieneDatos('leo') && await tieneDatos('leo_2'), true);
  for (const uid of ['eva', 'leo']) assert.equal((await db.doc(`propietarios/${uid}/cuentas/1`).get()).exists, true);
});

// El emulador de Functions omite la verificación de tokens: aquí se sirve la función sin él, como en producción
test('rechaza peticiones sin sesión o con tokens no válidos', async (t) => {
  const express = require('express');
  const servidor = express().use(express.json()).post('/', require('../index').eliminarCuenta).listen(0, '127.0.0.1');
  t.after(() => servidor.close());
  await new Promise((listo) => servidor.once('listening', listo));
  const url = `http://127.0.0.1:${servidor.address().port}/`;

  const token = await iniciarSesion('eva@demo.test');
  const ahora = Math.floor(Date.now() / 1000);
  const casos = {
    'sin token': null,
    'token corrupto': 'no-es-un-token',
    'token caducado': alterar(token, { iat: ahora - 7200, exp: ahora - 3600 }),
    'token de otro proyecto': alterar(token, { aud: 'otro', iss: 'https://securetoken.google.com/otro' }),
  };
  const comprobar = async (caso, valor) => {
    const respuesta = await llamar(valor, undefined, url);
    assert.deepEqual([respuesta.http, respuesta.estado], [401, 'UNAUTHENTICATED'], caso);
  };
  for (const [caso, valor] of Object.entries(casos)) await comprobar(caso, valor);
  assert.equal(await existe('eva') && await tieneDatos('eva'), true);

  // El mismo servidor acepta un token correcto: los rechazos anteriores se deben al token
  assert.deepEqual((await llamar(token, undefined, url)).resultado, { eliminada: true });
});

test('exige reautenticación reciente y confirmación', async () => {
  const token = await iniciarSesion('eva@demo.test');
  const antigua = alterar(token, { auth_time: Math.floor(Date.now() / 1000) - 301 });
  assert.equal((await llamar(antigua)).estado, 'FAILED_PRECONDITION');
  assert.equal((await llamar(alterar(token, { auth_time: undefined }))).estado, 'FAILED_PRECONDITION');
  assert.equal((await llamar(token, {})).estado, 'INVALID_ARGUMENT');
  assert.equal((await llamar(token, null)).estado, 'INVALID_ARGUMENT');
  assert.equal(await existe('eva') && await tieneDatos('eva'), true);
});

test('solicitudes simultáneas terminan bien y no afectan a otros', async () => {
  const lote = db.bulkWriter();
  for (let i = 0; i < 300; i++) lote.set(db.doc(`gastos/eva/2027-1/${i}`), { monto: i });
  await lote.close();

  const token = await iniciarSesion('eva@demo.test');
  const respuestas = await Promise.all(Array.from({ length: 5 }, () => llamar(token)));
  for (const respuesta of respuestas) assert.deepEqual(respuesta.resultado, { eliminada: true });
  assert.equal(await existe('eva'), false);
  assert.equal((await db.doc('gastos/eva').listCollections()).length, 0);
  assert.equal(await existe('leo') && await tieneDatos('leo'), true);
});
