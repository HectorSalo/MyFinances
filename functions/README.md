# Eliminación de cuenta

Función invocable `eliminarCuenta`: borra los perfiles Personal (`uid`) y Empresa (`uid_2`) y, solo si no queda
ningún dato, la cuenta de Firebase Authentication.

**Estado: activa en producción desde el 22/12/2026** (`datos-seguros-c80c0`, `us-central1`, Node.js 24). La app la usa en Debug
y en Release: eliminar una cuenta desde cualquiera de las dos versiones borra datos reales.

| Origen | Se elimina |
|---|---|
| Firestore | `ingresos`, `ahorros`, `prestamos`, `gastos`, `deudas`, `listaGastos`, `bvc_portfolio`: documento del perfil y todas sus subcolecciones |
| Storage | `<perfil>/imagenesListas/` |
| Authentication | La cuenta del usuario |

No se tocan `imagenesListas` ni `exchange` (datos comunes), ni `propietarios` (Datos Seguros).

## Datos Seguros

El proyecto `datos-seguros-c80c0` y sus cuentas se comparten con Datos Seguros. Al eliminar la cuenta el usuario también
pierde el acceso a esa app, y lo guardado en `propietarios/<uid>` se conserva sin dueño: una cuenta nueva tendría otro uid.
La app lo advierte antes de confirmar.

## Pruebas locales

Usan solo emuladores y el proyecto ficticio `demo-myfinances`. Requieren Node 24, Java 21+ y `firebase-tools`.
Desde la raíz del repositorio:

```
npm --prefix functions ci
firebase emulators:exec --config firebase.emulador.json --project demo-myfinances "cd functions && npm test"
```

## Pendiente

- Prueba completa en producción con una cuenta de prueba de correo y otra de Google.
- Completar y publicar `web/eliminar-cuenta.html`, y declarar su URL en Play Console.

## Volver a desplegar

Proyecto `datos-seguros-c80c0`, región `us-central1`, Node.js 24, 2.ª generación. Requiere el plan Blaze.

1. Comprobar qué funciones existen: `firebase functions:list --project datos-seguros-c80c0`. `eliminarCuenta` debe pertenecer al
   codebase `eliminacion-cuenta`.
2. Desde la raíz del repositorio:

   ```
   npm --prefix functions ci
   firebase deploy --config firebase.json --only functions:eliminacion-cuenta:eliminarCuenta --project datos-seguros-c80c0
   ```

   Si la CLI propone borrar alguna función, responder que no y detenerse. No usar `--force`. Si falla por
   `Timeout after 10000`, repetir con la variable de entorno `FUNCTIONS_DISCOVERY_TIMEOUT=60`.
3. Probar con una cuenta creada para ello, nunca con una real.

Para ocultar la opción en la app sin retirar la función: `eliminacion_cuenta_habilitada` en `"false"` en `app/build.gradle`.

Para retirarla: `firebase functions:delete eliminarCuenta --region us-central1 --project datos-seguros-c80c0`

## Si aparece "Cuenta eliminada con datos por limpiar manualmente"

La cuenta se eliminó, pero falló el último barrido. El registro incluye el uid: revisar y borrar a mano las rutas de la
tabla para `<uid>` y `<uid>_2`.
