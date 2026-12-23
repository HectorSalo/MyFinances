'use strict';

// Raíces de Finanzas App con datos por perfil: <coleccion>/<perfil>/... Las subcolecciones tienen nombres dinámicos
// (año-mes, id de lista), por eso el borrado exige el SDK de administración y no puede hacerse desde Android.
// El proyecto es compartido: nunca añadir `propietarios`, donde Datos Seguros guarda los datos de este mismo uid.
const COLECCIONES = ['ingresos', 'ahorros', 'prestamos', 'gastos', 'deudas', 'listaGastos', 'bvc_portfolio'];

const MAX_PASADAS = 3;

// Personal y Empresa
const perfiles = (uid) => [uid, `${uid}_2`];

// Solo la carpeta de Finanzas App: el resto de <perfil>/ podría pertenecer a otra aplicación del proyecto
const prefijoStorage = (perfil) => `${perfil}/imagenesListas/`;

async function borrarDatos({ db, bucket }, uid) {
  for (const perfil of perfiles(uid)) {
    for (const coleccion of COLECCIONES) {
      await db.recursiveDelete(db.collection(coleccion).doc(perfil));
    }
    await bucket.deleteFiles({ prefix: prefijoStorage(perfil) });
  }
}

async function quedanDatos({ db, bucket }, uid) {
  for (const perfil of perfiles(uid)) {
    for (const coleccion of COLECCIONES) {
      const documento = db.collection(coleccion).doc(perfil);
      if ((await documento.get()).exists || (await documento.listCollections()).length) return true;
    }
    const [archivos] = await bucket.getFiles({ prefix: prefijoStorage(perfil), maxResults: 1 });
    if (archivos.length) return true;
  }
  return false;
}

// Repite el borrado si otro dispositivo escribió mientras tanto; no termina hasta comprobar que no queda nada
async function vaciar(servicios, uid) {
  for (let pasada = 1; pasada <= MAX_PASADAS; pasada++) {
    await borrarDatos(servicios, uid);
    if (!await quedanDatos(servicios, uid)) return;
  }
  throw new Error('Quedaron datos sin eliminar');
}

/**
 * Elimina los dos perfiles y, solo si no queda ningún dato, la cuenta de Authentication.
 * Ante cualquier fallo previo lanza el error con la cuenta intacta: repetir la llamada continúa donde quedó.
 * `alQuedarRestos` recibe el fallo del barrido final, cuando la cuenta ya no existe y el usuario no puede reintentar.
 */
async function eliminarCuenta(servicios, uid, alQuedarRestos = () => {}) {
  if (typeof uid !== 'string' || !uid || uid.includes('/')) throw new Error('uid inválido');

  await vaciar(servicios, uid);

  try {
    await servicios.auth.deleteUser(uid);
  } catch (error) {
    // Una solicitud simultánea o un intento anterior ya la eliminó
    if (error.code !== 'auth/user-not-found') throw error;
  }

  // Un token ya emitido sigue siendo válido hasta una hora y pudo escribir tras la comprobación
  try {
    await vaciar(servicios, uid);
  } catch (error) {
    alQuedarRestos(error);
  }
}

module.exports = { COLECCIONES, eliminarCuenta };
