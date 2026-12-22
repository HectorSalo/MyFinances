'use strict';

// Verificación de tokens como en producción: sin el modo emulador del SDK, que acepta tokens sin firma.
// Va en su propio archivo (y proceso) porque el SDK fija ese modo al arrancar.
const assert = require('node:assert/strict');
const { generateKeyPairSync, sign } = require('node:crypto');
const { after, before, test } = require('node:test');

const PROYECTO = 'demo-myfinances';
if (!process.env.FIRESTORE_EMULATOR_HOST) throw new Error('Las pruebas solo se ejecutan contra emuladores');
delete process.env.FIREBASE_AUTH_EMULATOR_HOST;
delete process.env.FIREBASE_DEBUG_FEATURES;
process.env.GCLOUD_PROJECT = PROYECTO;
process.env.FIREBASE_CONFIG = JSON.stringify({ projectId: PROYECTO, storageBucket: `${PROYECTO}.appspot.com` });

const express = require('express');
const { getFirestore } = require('firebase-admin/firestore');
const { eliminarCuenta } = require('../index');

const ahora = Math.floor(Date.now() / 1000);
const contenido = {
  iss: `https://securetoken.google.com/${PROYECTO}`, aud: PROYECTO, sub: 'eva', user_id: 'eva',
  auth_time: ahora, iat: ahora, exp: ahora + 3600,
};
const codificar = (objeto) => Buffer.from(JSON.stringify(objeto)).toString('base64url');
let servidor;

async function estado(token) {
  const respuesta = await fetch(`http://127.0.0.1:${servidor.address().port}/`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token}` },
    body: JSON.stringify({ data: { confirmacion: 'ELIMINAR' } }),
  });
  return [respuesta.status, (await respuesta.json()).error?.status];
}

before(async () => {
  servidor = express().use(express.json()).post('/', eliminarCuenta).listen(0, '127.0.0.1');
  await new Promise((listo) => servidor.once('listening', listo));
  await getFirestore().doc('gastos/eva/2027-0/1').set({ monto: 1 });
});

after(() => servidor.close());

test('rechaza tokens sin firma o firmados con otra clave', async () => {
  const sinFirma = `${codificar({ alg: 'none', typ: 'JWT' })}.${codificar(contenido)}.`;
  const { privateKey } = generateKeyPairSync('rsa', { modulusLength: 2048 });
  const cuerpo = `${codificar({ alg: 'RS256', typ: 'JWT', kid: 'falsa' })}.${codificar(contenido)}`;
  const claveAjena = `${cuerpo}.${sign('RSA-SHA256', Buffer.from(cuerpo), privateKey).toString('base64url')}`;

  for (const token of [sinFirma, claveAjena]) assert.deepEqual(await estado(token), [401, 'UNAUTHENTICATED']);
  assert.equal((await getFirestore().doc('gastos/eva/2027-0/1').get()).exists, true);
});
