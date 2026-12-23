'use strict';

const { initializeApp } = require('firebase-admin/app');
const { getAuth } = require('firebase-admin/auth');
const { getFirestore } = require('firebase-admin/firestore');
const { getStorage } = require('firebase-admin/storage');
const { logger } = require('firebase-functions');
const { HttpsError, onCall } = require('firebase-functions/v2/https');
const { eliminarCuenta } = require('./eliminarCuenta');

const SEGUNDOS_SESION_RECIENTE = 5 * 60;
const SEGUNDOS_DESFASE_RELOJ = 60;

initializeApp();

// Un auth_time ausente o no numérico se rechaza
function sesionReciente(authTime) {
  const antiguedad = Date.now() / 1000 - authTime;
  return typeof authTime === 'number' && antiguedad >= -SEGUNDOS_DESFASE_RELOJ && antiguedad <= SEGUNDOS_SESION_RECIENTE;
}

// `onCall` verifica firma y caducidad, pero no si la cuenta se deshabilitó o si se revocó la sesión
async function sesionVigente(uid, authTime) {
  try {
    const usuario = await getAuth().getUser(uid);
    return !usuario.disabled && !(authTime * 1000 < Date.parse(usuario.tokensValidAfterTime));
  } catch (error) {
    // Cuenta ya eliminada por otra solicitud: se permite terminar la limpieza de sus datos
    if (error.code === 'auth/user-not-found') return true;
    logger.error('No se pudo comprobar la sesión', { codigo: error.code });
    throw new HttpsError('unavailable', 'No se pudo comprobar la sesión. Intente nuevamente');
  }
}

exports.eliminarCuenta = onCall(
  { region: 'us-central1', timeoutSeconds: 540, memory: '512MiB', maxInstances: 5 },
  async ({ auth, data }) => {
    if (!auth) throw new HttpsError('unauthenticated', 'Debe iniciar sesión');
    if (data?.confirmacion !== 'ELIMINAR') throw new HttpsError('invalid-argument', 'Falta la confirmación');
    if (!sesionReciente(auth.token.auth_time)) {
      throw new HttpsError('failed-precondition', 'Debe volver a autenticarse');
    }

    if (!await sesionVigente(auth.uid, auth.token.auth_time)) {
      throw new HttpsError('unauthenticated', 'La sesión ya no es válida');
    }

    try {
      // El uid sale siempre del token verificado, nunca de los datos enviados
      await eliminarCuenta(
        { db: getFirestore(), bucket: getStorage().bucket(), auth: getAuth() },
        auth.uid,
        // Único registro con uid: sin él no se podrían localizar los restos de una cuenta que ya no existe
        (error) => logger.error('Cuenta eliminada con datos por limpiar manualmente', { uid: auth.uid, codigo: error.code }),
      );
    } catch (error) {
      logger.error('Eliminación de cuenta incompleta', { codigo: error.code });
      throw new HttpsError('internal', 'La eliminación quedó incompleta. Intente nuevamente');
    }
    return { eliminada: true };
  },
);
