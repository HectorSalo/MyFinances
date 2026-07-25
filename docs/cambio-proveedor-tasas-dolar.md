# Cambio de proveedor de tasas del dólar

**Fecha:** 2026-07-24  
**Branch:** develop  
**Alcance:** flujo de consulta y transformación de tasas (oficial + paralelo)

---

## 1. Diagnóstico previo

### Endpoints anteriores

| Tasa | Endpoint | Auth | Campo usado |
|---|---|---|---|
| Oficial (BCV) | `GET https://api.dolarvzla.com/public/exchange-rate` | Header `x-dolarvzla-key` | `current.usd` |
| Paralelo | `GET https://ve.dolarapi.com/v1/dolares/paralelo` | Sin auth | `promedio` |
| Historial | `GET https://api.dolarvzla.com/public/exchange-rate/list` | Header `x-dolarvzla-key` | `rates[].usd` / `rates[].eur` |

> El endpoint de historial **no fue modificado**.

### Flujo anterior

```
HomeFragment.onResume()
  → HomePresenterClass.obtenerCotizacionWeb()
    → HomeInteractorClass.obtenerCotizacionWeb()
      → [1] RetrofitClientDolarVzla.getExchangeRate()   ← dolarvzla.com (con API key)
            extrae: current.usd (BCV), current.eur (Euro)
        → [2] RetrofitClientDolarApiVe.getParalelo()    ← ve.dolarapi.com/v1/dolares/paralelo
              extrae: promedio (paralelo)
      → HomePresenter.valorCotizacionWebOk(bcv, bcvPrev, paralelo, paraleloPrev, euro, euroPrev, fechaBCV, fechaParalelo)
      → SharedPreferencesBD.saveCotizacion(bcv, paralelo, euro)
```

### Archivos involucrados

| Archivo | Rol |
|---|---|
| `homeModule/interactor/ApiResponse.kt` | DTOs de red |
| `homeModule/interactor/ApiService.kt` | Interfaces Retrofit |
| `homeModule/interactor/RetrofitClient.kt` | Clientes OkHttp/Retrofit |
| `homeModule/interactor/HomeInteractorClass.kt` | Lógica de negocio / orquestación |
| `homeModule/presenter/HomePresenterClass.kt` | Intermediario Interactor ↔ View |
| `homeModule/ui/HomeView.kt` | Contrato de la pantalla |
| `homeModule/ui/HomeFragment.java` | Renderizado de tiles |
| `common/model/SharedPreferencesBD.kt` | Almacenamiento local de tasas |

---

## 2. Archivos modificados

### `homeModule/interactor/ApiResponse.kt`

**Cambio:** eliminado `DolarApiParaleloResponse` (endpoint anterior eliminado). Agregado `DollarRateDto`.

```kotlin
// ELIMINADO
data class DolarApiParaleloResponse(
    val fuente: String? = null,
    val nombre: String? = null,
    val compra: Double? = null,
    val venta: Double? = null,
    val promedio: Double,
    val fechaActualizacion: String
)

// AGREGADO
// ve.dolarapi.com/v1/dolares  →  List<DollarRateDto>
data class DollarRateDto(
    val moneda: String?,
    val fuente: String?,
    val nombre: String?,
    val compra: Double?,           // nullable — no se usa como tasa
    val venta: Double?,            // nullable — no se usa como tasa
    val promedio: Double?,         // nullable — se valida antes de usar
    val fechaActualizacion: String?
)
```

**Conservados:** `DolarVzlaExchangeRateResponse`, `DolarVzlaSnapshot`, `DolarVzlaChangePercentage` (aún usados por el endpoint de historial).

---

### `homeModule/interactor/ApiService.kt`

**Cambio:** reemplazado `getParalelo()` por `getDolares()` en `DolarApiVeService`.

```kotlin
// ANTES
interface DolarApiVeService {
    @GET("v1/dolares/paralelo")
    fun getParalelo(): Call<DolarApiParaleloResponse>
}

// DESPUÉS
interface DolarApiVeService {
    @GET("v1/dolares")
    fun getDolares(): Call<List<DollarRateDto>>
}
```

**Conservado:** `DolarVzlaService` completo (historial).

---

### `homeModule/interactor/HomeInteractorClass.kt`

**Cambio:** reescrito `obtenerCotizacionWeb()`. Las dos llamadas paralelas (dolarvzla + ve.dolarapi) se consolidan en una única llamada al nuevo endpoint.

```kotlin
override fun obtenerCotizacionWeb() {
    getStatusNotification()

    val bcvOld      = SharedPreferencesBD.getCotizacion(context)
    val paraleloOld = SharedPreferencesBD.getCotizacionParalelo(context)
    val euroOld     = SharedPreferencesBD.getCotizacionEuro(context)

    RetrofitClientDolarApiVe.service.getDolares()
        .enqueue(object : Callback<List<DollarRateDto>> {

            override fun onResponse(
                call: Call<List<DollarRateDto>>,
                response: Response<List<DollarRateDto>>
            ) {
                Log.i("Rates", "DolarAPI code=${response.code()} ok=${response.isSuccessful}")

                if (!response.isSuccessful) {
                    val err = try { response.errorBody()?.string() } catch (e: Exception) { "errorBody-exception=$e" }
                    Log.e("Rates", "DolarAPI errorBody=$err → fallbackAll")
                    fallbackAll()
                    return
                }

                val rates = response.body()
                if (rates == null) {
                    Log.e("Rates", "DolarAPI body == null → fallbackAll")
                    fallbackAll()
                    return
                }

                Log.i("Rates", "DolarAPI elementos=${rates.size} fuentes=${rates.mapNotNull { it.fuente }}")

                if (rates.isEmpty()) {
                    Log.e("Rates", "DolarAPI lista vacía → fallbackAll")
                    fallbackAll()
                    return
                }

                val officialEntry = rates.firstOrNull {
                    it.moneda?.trim().equals("USD", ignoreCase = true) &&
                        it.fuente?.trim().equals("oficial", ignoreCase = true)
                }

                val parallelEntry = rates.firstOrNull {
                    it.moneda?.trim().equals("USD", ignoreCase = true) &&
                        it.fuente?.trim().equals("paralelo", ignoreCase = true)
                }

                val officialValue = officialEntry?.promedio
                val parallelValue = parallelEntry?.promedio

                Log.i("Rates", "DolarAPI official=$officialValue parallel=$parallelValue")

                fun isValid(v: Double?) = v != null && v > 0 && !v.isNaN() && !v.isInfinite()

                if (!isValid(officialValue) || !isValid(parallelValue)) {
                    Log.e("Rates", "DolarAPI tasa inválida official=$officialValue parallel=$parallelValue → fallbackAll")
                    fallbackAll()
                    return
                }

                val bcvCurrent      = officialValue!!.toFloat()
                val paraleloCurrent = parallelValue!!.toFloat()
                val dateBcv         = officialEntry?.fechaActualizacion ?: ""
                val dateParalelo    = parallelEntry?.fechaActualizacion ?: ""

                homePresenter.valorCotizacionWebOk(
                    bcvCurrent, bcvOld,
                    paraleloCurrent, paraleloOld,
                    euroOld, euroOld,
                    dateBcv,
                    dateParalelo
                )

                homePresenter.guardarCotizacionShared(bcvCurrent, paraleloCurrent, euroOld)
            }

            override fun onFailure(call: Call<List<DollarRateDto>>, t: Throwable) {
                Log.e("Rates", "DolarAPI onFailure", t)
                fallbackAll()
            }
        })
}
```

---

## 3. Nuevo contrato implementado

### Endpoint

```
GET https://ve.dolarapi.com/v1/dolares
Sin headers de autenticación. Sin body. Sin query parameters.
```

### Respuesta esperada

```json
[
  {
    "moneda": "USD",
    "fuente": "oficial",
    "nombre": "Dólar",
    "compra": null,
    "venta": null,
    "promedio": 737.8816,
    "fechaActualizacion": "2026-07-23T00:00:00-04:00"
  },
  {
    "moneda": "USD",
    "fuente": "paralelo",
    "nombre": "Paralelo",
    "compra": null,
    "venta": null,
    "promedio": 854.030473,
    "fechaActualizacion": "2026-07-24T21:01:19.870Z"
  }
]
```

### Cliente Retrofit usado

`RetrofitClientDolarApiVe` — base URL `https://ve.dolarapi.com/` — sin interceptores, sin headers de autenticación.

### Selección de tasas

```kotlin
val officialEntry = rates.firstOrNull {
    it.moneda?.trim().equals("USD", ignoreCase = true) &&
        it.fuente?.trim().equals("oficial", ignoreCase = true)
}

val parallelEntry = rates.firstOrNull {
    it.moneda?.trim().equals("USD", ignoreCase = true) &&
        it.fuente?.trim().equals("paralelo", ignoreCase = true)
}
```

- No se asume orden del arreglo.
- Comparación case-insensitive con `trim()`.
- Si cualquiera es `null`, se ejecuta `fallbackAll()`.

### Validación de tasa

```kotlin
fun isValid(v: Double?) = v != null && v > 0 && !v.isNaN() && !v.isInfinite()
```

### Modelo interno (sin cambios)

```kotlin
homePresenter.valorCotizacionWebOk(
    bcvCurrent,     // Float — oficial desde promedio
    bcvOld,         // Float — último BCV guardado en prefs
    paraleloCurrent,// Float — paralelo desde promedio
    paraleloOld,    // Float — último paralelo guardado en prefs
    euroOld,        // Float — último euro guardado en prefs (sin actualización de red)
    euroOld,        // Float — delta euro = 0 (misma fuente)
    dateBcv,        // String — fechaActualizacion del entry oficial
    dateParalelo    // String — fechaActualizacion del entry paralelo
)
```

> **Nota sobre el euro:** el nuevo endpoint no provee tasa euro. El campo `valorEuro` de `HomeView` recibe el último valor guardado en `SharedPreferences`, idéntico al comportamiento de `fallbackAll()`. El tile de euro mostrará el último valor registrado sin indicador de cambio.

---

## 4. Manejo de errores

| Escenario | Tratamiento |
|---|---|
| HTTP no exitoso (`!response.isSuccessful`) | Log del código HTTP + `fallbackAll()` |
| Body nulo | Log + `fallbackAll()` |
| Lista vacía | Log + `fallbackAll()` |
| `fuente="oficial"` ausente en la lista | `officialValue == null` → `isValid()` falla → `fallbackAll()` |
| `fuente="paralelo"` ausente en la lista | `parallelValue == null` → `isValid()` falla → `fallbackAll()` |
| `promedio` nulo | `isValid(null) == false` → `fallbackAll()` |
| `promedio <= 0` | `isValid()` falla → `fallbackAll()` |
| `promedio` NaN o infinito | `isValid()` falla → `fallbackAll()` |
| Excepción de red / timeout / DNS | `onFailure()` → Log con stacktrace + `fallbackAll()` |
| Error de deserialización | Gson lanza excepción → `onFailure()` → `fallbackAll()` |
| Moneda distinta de USD en la lista | Ignorada por el filtro `moneda == "USD"` |
| Elementos extra en la lista | Ignorados — `firstOrNull` toma solo el primero que coincide |

### `fallbackAll()` — sin cambios

```kotlin
private fun fallbackAll() {
    val bcv = SharedPreferencesBD.getCotizacion(context)
    val paralelo = SharedPreferencesBD.getCotizacionParalelo(context)
    val euro = SharedPreferencesBD.getCotizacionEuro(context)
    homePresenter.valorCotizacionWebError(bcv, paralelo, euro)
}
```

---

## 5. Validaciones manuales

### Caso 1 — Respuesta completa

**Entrada:**
```json
[
  { "moneda": "USD", "fuente": "oficial",  "promedio": 737.8816 },
  { "moneda": "USD", "fuente": "paralelo", "promedio": 854.030473 }
]
```
**Resultado:** oficial = 737.8816 · paralelo = 854.030473 ✅

---

### Caso 2 — Orden invertido

**Entrada:**
```json
[
  { "moneda": "USD", "fuente": "paralelo", "promedio": 854.030473 },
  { "moneda": "USD", "fuente": "oficial",  "promedio": 737.8816 }
]
```
**Resultado:** tasas identificadas correctamente por `fuente`, sin depender del índice ✅

---

### Caso 3 — Lista vacía

**Entrada:** `[]`  
**Resultado:** no crash · se ejecuta `fallbackAll()` ✅

---

### Caso 4 — Falta oficial

**Entrada:** solo entry con `fuente="paralelo"`  
**Resultado:** `officialValue == null` → `isValid()` falla → `fallbackAll()` ✅

---

### Caso 5 — Falta paralelo

**Entrada:** solo entry con `fuente="oficial"`  
**Resultado:** `parallelValue == null` → `isValid()` falla → `fallbackAll()` ✅

---

### Caso 6 — `promedio` nulo

**Entrada:** entry con `"promedio": null`  
**Resultado:** `isValid(null) == false` → `fallbackAll()` · no se guarda `0` ✅

---

### Caso 7 — Error HTTP

**Entrada:** respuesta HTTP 4xx / 5xx  
**Resultado:** log del código + `fallbackAll()` · no se intenta leer el body ✅

---

### Caso 8 — Error de red

**Entrada:** excepción de red (timeout, DNS, sin conexión)  
**Resultado:** `onFailure()` captura la excepción · log con stacktrace · `fallbackAll()` · no crash ✅

---

## 6. Confirmación final

| Criterio | Estado |
|---|---|
| La aplicación consulta `https://ve.dolarapi.com/v1/dolares` | ✅ |
| La tasa oficial se obtiene desde `fuente == "oficial"` | ✅ |
| La tasa paralela se obtiene desde `fuente == "paralelo"` | ✅ |
| El valor utilizado en ambos casos es `promedio` | ✅ |
| La petición no utiliza API key ni `x-dolarvzla-key` | ✅ |
| El proyecto compila correctamente | ✅ `BUILD SUCCESSFUL` |
