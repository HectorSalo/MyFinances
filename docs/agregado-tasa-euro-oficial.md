# Agregado: tasa euro oficial desde ve.dolarapi.com

**Fecha:** 2026-07-24  
**Branch:** develop  
**Alcance:** flujo de consulta, validación, transformación y almacenamiento de tasas

---

## 1. Análisis de la implementación previa

### Flujo encontrado

```
HomeFragment.onResume()
  → HomePresenterClass.obtenerCotizacionWeb()
    → HomeInteractorClass.obtenerCotizacionWeb()
      → RetrofitClientDolarApiVe.service.getDolares()   [Call.enqueue]
            extrae: oficial USD → promedio
                    paralelo USD → promedio
            euro: NO se actualizaba desde internet
                  se reutilizaba SharedPreferencesBD.getCotizacionEuro()
                  se pasaba como euroOld, euroOld (delta siempre cero)
      → homePresenter.valorCotizacionWebOk(...)
      → homePresenter.guardarCotizacionShared(bcv, paralelo, euroOld)
```

### Archivos implicados

| Archivo | Rol |
|---|---|
| `homeModule/interactor/ApiResponse.kt` | DTOs de red |
| `homeModule/interactor/ApiService.kt` | Interfaces Retrofit |
| `homeModule/interactor/HomeInteractorClass.kt` | Orquestación y lógica de tasas |

### Mecanismo asíncrono existente

La clase `HomeInteractorClass` implementa `CoroutineScope` con `Dispatchers.Main + job` e importa `kotlinx.coroutines.*`. El nuevo flujo aprovecha esto con `launch + supervisorScope + async + withContext(Dispatchers.IO)`.

---

## 2. Archivos modificados

### `homeModule/interactor/ApiResponse.kt`

**Cambio:** `DollarRateDto` renombrado a `CurrencyRateDto`. Los campos son idénticos.

```kotlin
// ANTES
// ve.dolarapi.com/v1/dolares  →  List<DollarRateDto>
data class DollarRateDto(
    val moneda: String?,
    val fuente: String?,
    val nombre: String?,
    val compra: Double?,
    val venta: Double?,
    val promedio: Double?,
    val fechaActualizacion: String?
)

// DESPUÉS
// ve.dolarapi.com — usado para getDolares() y getEuroOficial()
data class CurrencyRateDto(
    val moneda: String?,
    val fuente: String?,
    val nombre: String?,
    val compra: Double?,
    val venta: Double?,
    val promedio: Double?,
    val fechaActualizacion: String?
)
```

**Justificación:** el mismo contrato de campos describe tanto las entradas del arreglo de dólares como el objeto del euro. Crear un segundo DTO idéntico (`EuroRateDto`) sería duplicación innecesaria.

---

### `homeModule/interactor/ApiService.kt`

**Cambio:** tipo actualizado en `getDolares()` y agregado `getEuroOficial()`.

```kotlin
// ANTES
interface DolarApiVeService {
    @GET("v1/dolares")
    fun getDolares(): Call<List<DollarRateDto>>
}

// DESPUÉS
interface DolarApiVeService {
    @GET("v1/dolares")
    fun getDolares(): Call<List<CurrencyRateDto>>

    @GET("v1/euros/oficial")
    fun getEuroOficial(): Call<CurrencyRateDto>
}
```

**Justificación:** ambos métodos comparten `RetrofitClientDolarApiVe` (base URL `https://ve.dolarapi.com/`, sin interceptores, sin autenticación). No se crea ningún cliente Retrofit adicional.

---

### `homeModule/interactor/HomeInteractorClass.kt`

**Cambios:**

1. `obtenerCotizacionWeb()` reescrito con coordinador basado en coroutines.
2. Agregados métodos privados: `fetchDollars()`, `fetchEuro()`, `isValidRate()`.
3. Agregadas al final del archivo las sealed classes privadas `DollarsResult` y `EuroResult`.

#### Sealed classes de resultado

```kotlin
private sealed class DollarsResult {
    data class Ok(
        val bcv: Float,
        val paralelo: Float,
        val dateBcv: String,
        val dateParalelo: String
    ) : DollarsResult()
    object Fail : DollarsResult()
}

private sealed class EuroResult {
    data class Ok(val euro: Float) : EuroResult()
    object Fail : EuroResult()
}
```

#### Validación reutilizable

```kotlin
private fun isValidRate(value: Double?): Boolean =
    value != null && value > 0.0 && !value.isNaN() && !value.isInfinite()
```

Usada para dólar oficial, dólar paralelo y euro oficial.

#### `obtenerCotizacionWeb()` nuevo

```kotlin
override fun obtenerCotizacionWeb() {
    getStatusNotification()

    val bcvOld      = SharedPreferencesBD.getCotizacion(context)
    val paraleloOld = SharedPreferencesBD.getCotizacionParalelo(context)
    val euroOld     = SharedPreferencesBD.getCotizacionEuro(context)

    launch {
        val dollarsResult: DollarsResult
        val euroResult: EuroResult

        supervisorScope {
            val dDeferred = async { fetchDollars() }
            val eDeferred = async { fetchEuro() }
            dollarsResult = dDeferred.await()
            euroResult    = eDeferred.await()
        }

        if (dollarsResult is DollarsResult.Fail && euroResult is EuroResult.Fail) {
            Log.e("Rates", "Rates ambas consultas fallaron → fallbackAll")
            fallbackAll()
            return@launch
        }

        // resolver bcv, paralelo, euro y sus "prev"
        // ...

        Log.i("Rates", "Rates resolved official=$bcvCurrent parallel=$paraleloCurrent euro=$euroCurrent" +
            " | officialSource=$dollarSource parallelSource=$dollarSource euroSource=$euroSource")

        homePresenter.valorCotizacionWebOk(
            bcvCurrent, bcvPrev,
            paraleloCurrent, paraleloPrev,
            euroCurrent, euroPrev,
            dateBcv,
            dateParalelo
        )
        homePresenter.guardarCotizacionShared(bcvCurrent, paraleloCurrent, euroCurrent)
    }
}
```

#### `fetchDollars()` — suspend privado

```kotlin
private suspend fun fetchDollars(): DollarsResult = withContext(Dispatchers.IO) {
    try {
        val response = RetrofitClientDolarApiVe.service.getDolares().execute()
        Log.i("Rates", "DolarAPI dollars code=${response.code()} ok=${response.isSuccessful}")

        if (!response.isSuccessful) { ...; return@withContext DollarsResult.Fail }

        val rates = response.body()
        if (rates.isNullOrEmpty()) { ...; return@withContext DollarsResult.Fail }

        val officialEntry = rates.firstOrNull {
            it.moneda?.trim().equals("USD", ignoreCase = true) &&
                it.fuente?.trim().equals("oficial", ignoreCase = true)
        }
        val parallelEntry = rates.firstOrNull {
            it.moneda?.trim().equals("USD", ignoreCase = true) &&
                it.fuente?.trim().equals("paralelo", ignoreCase = true)
        }

        if (!isValidRate(officialEntry?.promedio) || !isValidRate(parallelEntry?.promedio)) {
            ...; return@withContext DollarsResult.Fail
        }

        DollarsResult.Ok(
            bcv          = officialEntry!!.promedio!!.toFloat(),
            paralelo     = parallelEntry!!.promedio!!.toFloat(),
            dateBcv      = officialEntry.fechaActualizacion ?: "",
            dateParalelo = parallelEntry.fechaActualizacion ?: ""
        )
    } catch (e: Exception) {
        Log.e("Rates", "DolarAPI dollars excepción: ${e.message}")
        DollarsResult.Fail
    }
}
```

#### `fetchEuro()` — suspend privado

```kotlin
private suspend fun fetchEuro(): EuroResult = withContext(Dispatchers.IO) {
    try {
        val response = RetrofitClientDolarApiVe.service.getEuroOficial().execute()
        Log.i("Rates", "DolarAPI euro code=${response.code()} ok=${response.isSuccessful}")

        if (!response.isSuccessful) { ...; return@withContext EuroResult.Fail }

        val entry = response.body() ?: return@withContext EuroResult.Fail

        val isEuroOfficial =
            entry.moneda?.trim().equals("EUR", ignoreCase = true) &&
            entry.fuente?.trim().equals("oficial", ignoreCase = true)

        if (!isEuroOfficial) { ...; return@withContext EuroResult.Fail }
        if (!isValidRate(entry.promedio)) { ...; return@withContext EuroResult.Fail }

        EuroResult.Ok(entry.promedio!!.toFloat())
    } catch (e: Exception) {
        Log.e("Rates", "DolarAPI euro excepción: ${e.message}")
        EuroResult.Fail
    }
}
```

---

## 3. Contrato Retrofit final

### Endpoints

```
GET https://ve.dolarapi.com/v1/dolares          →  List<CurrencyRateDto>
GET https://ve.dolarapi.com/v1/euros/oficial    →  CurrencyRateDto
```

Sin headers de autenticación. Sin body. Sin query parameters. Sin API key.

### DTO genérico

```kotlin
data class CurrencyRateDto(
    val moneda: String?,
    val fuente: String?,
    val nombre: String?,
    val compra: Double?,           // nullable — no se usa como tasa
    val venta: Double?,            // nullable — no se usa como tasa
    val promedio: Double?,         // nullable — se valida antes de usar
    val fechaActualizacion: String?
)
```

### Cliente reutilizado

```kotlin
object RetrofitClientDolarApiVe {
    private val retrofit = Retrofit.Builder()
        .baseUrl("https://ve.dolarapi.com/")
        .addConverterFactory(GsonConverterFactory.create())
        .build()

    val service: DolarApiVeService = retrofit.create(DolarApiVeService::class.java)
}
```

Sin interceptores. Sin modificación de headers.

---

## 4. Orquestación implementada

### Ejecución paralela

```
launch (Dispatchers.Main)
  └── supervisorScope
        ├── async → fetchDollars()   [withContext(Dispatchers.IO) → execute()]
        └── async → fetchEuro()      [withContext(Dispatchers.IO) → execute()]
             ambas corren simultáneamente
  await(dollarsResult)
  await(euroResult)
  → resolución y actualización en hilo Main
```

- Las llamadas de red se ejecutan en `Dispatchers.IO` con `Call.execute()` — no bloquean el hilo principal.
- `supervisorScope` garantiza que si una coroutine falla por excepción inesperada, la otra no se cancela.
- Las funciones `fetchDollars()` y `fetchEuro()` capturan internamente todas las excepciones y devuelven `Fail` en lugar de propagar — el scope nunca cancela sus hijos por error interno.

### Una sola actualización

El presenter se invoca exactamente una vez, después de que ambos `await()` han retornado. No hay rutas de código que llamen a `valorCotizacionWebOk()` desde dentro de los fetch.

### Un solo guardado

`guardarCotizacionShared()` se llama exactamente una vez, en el mismo punto que la llamada al presenter.

### Distinción de estados

| Estado | Tipo | Significado |
|---|---|---|
| `DollarsResult.Ok` | sealed | Oficial y paralelo extraídos y validados |
| `DollarsResult.Fail` | sealed | Cualquier error en la consulta de dólares |
| `EuroResult.Ok` | sealed | Euro extraído y validado |
| `EuroResult.Fail` | sealed | Cualquier error en la consulta del euro |

No se usa `null` para representar pendiente, éxito o error.

---

## 5. Política de fallback

### Reglas de resolución de valores

| Caso | `bcvCurrent` | `paraleloCurrent` | `euroCurrent` | `bcvPrev` | `paraleloPrev` | `euroPrev` | `fallbackAll()` |
|---|---|---|---|---|---|---|---|
| **A** Ambas OK | nuevo | nuevo | nuevo | bcvOld | paraleloOld | euroOld | No |
| **B** Dólares OK / Euro falla | nuevo | nuevo | euroOld | bcvOld | paraleloOld | euroOld | No |
| **C** Dólares falla / Euro OK | bcvOld | paraleloOld | nuevo | bcvOld | paraleloOld | euroOld | No |
| **D** Ambas fallan | — | — | — | — | — | — | **Sí** |

### Regla del delta

Cuando una tasa proviene de caché, su valor actual y anterior son idénticos → delta = 0 → el tile no muestra una variación falsa.

```kotlin
// Si dólares vienen de red → prev muestra diferencia real
val bcvPrev      = if (dollarsResult is DollarsResult.Ok) bcvOld      else bcvCurrent
val paraleloPrev = if (dollarsResult is DollarsResult.Ok) paraleloOld else paraleloCurrent

// Si euro viene de red → prev muestra diferencia real
val euroPrev     = if (euroResult is EuroResult.Ok) euroOld else euroCurrent
```

### `fallbackAll()` — sin cambios

```kotlin
private fun fallbackAll() {
    val bcv      = SharedPreferencesBD.getCotizacion(context)
    val paralelo = SharedPreferencesBD.getCotizacionParalelo(context)
    val euro     = SharedPreferencesBD.getCotizacionEuro(context)
    homePresenter.valorCotizacionWebError(bcv, paralelo, euro)
}
```

Se invoca únicamente en el caso D (ambas consultas fallan). No hay ninguna otra ruta que lo llame durante `obtenerCotizacionWeb()`.

---

## 6. Manejo de errores por endpoint

### Dólares (`getDolares`)

| Escenario | Resultado |
|---|---|
| HTTP no exitoso | Log + `DollarsResult.Fail` |
| Body nulo o lista vacía | Log + `DollarsResult.Fail` |
| `fuente="oficial"` ausente | `isValidRate(null)` falla → `DollarsResult.Fail` |
| `fuente="paralelo"` ausente | `isValidRate(null)` falla → `DollarsResult.Fail` |
| `promedio` nulo / ≤ 0 / NaN / Inf | `isValidRate()` falla → `DollarsResult.Fail` |
| Moneda distinta de USD | `firstOrNull` la ignora |
| Orden invertido en la lista | `firstOrNull` por `fuente`, sin depender de índice |
| Excepción de red / deserialización | `catch(Exception)` → `DollarsResult.Fail` |

La consulta de dólares se considera fallida si falta **cualquiera** de las dos tasas (oficial o paralelo). No se usa una tasa nueva de dólar oficial junto a una paralela vieja.

### Euro (`getEuroOficial`)

| Escenario | Resultado |
|---|---|
| HTTP no exitoso | Log + `EuroResult.Fail` |
| Body nulo | Log + `EuroResult.Fail` |
| `moneda != EUR` | `isEuroOfficial = false` → `EuroResult.Fail` |
| `fuente != oficial` | `isEuroOfficial = false` → `EuroResult.Fail` |
| `promedio` nulo / ≤ 0 / NaN / Inf | `isValidRate()` falla → `EuroResult.Fail` |
| Excepción de red / deserialización | `catch(Exception)` → `EuroResult.Fail` |

---

## 7. Logs

Tag: `Rates`

```
DolarAPI dollars code=200 ok=true
DolarAPI dollars elementos=2 fuentes=[oficial, paralelo]
DolarAPI euro code=200 ok=true
Rates resolved official=737.8816 parallel=854.030473 euro=841.84173 | officialSource=network parallelSource=network euroSource=network
```

En caso de fallo parcial del euro:
```
DolarAPI euro errorBody=... → rama EuroResult.Fail
Rates resolved official=737.8816 parallel=854.030473 euro=<euroOld> | officialSource=network parallelSource=network euroSource=cache
```

En caso de ambas fallas:
```
Rates ambas consultas fallaron → fallbackAll
```

No se registran headers, datos de usuario ni API keys.

---

## 8. Fecha del euro

El campo `fechaActualizacion` está disponible en `CurrencyRateDto` para el euro, pero el contrato de `HomeView.valorCotizacionWebOk()` no incluye un parámetro `fechaEuro`:

```kotlin
fun valorCotizacionWebOk(
    valorBCV: Float, valorBCVPrev: Float,
    valorParalelo: Float, valorParaleloPrev: Float,
    valorEuro: Float, valorEuroPrev: Float,
    fechaBCV: String,
    fechaParalelo: String     // ← no existe fechaEuro
)
```

El dato está disponible en el DTO y no se descarta, pero mostrar la fecha del euro en la UI requeriría ampliar la firma de `HomeView` y `HomePresenter`, lo cual queda como microfase separada.

---

## 9. Endpoint de historial

No modificado. Sigue utilizando `RetrofitClientDolarVzla` apuntando a `api.dolarvzla.com`:

```kotlin
// HomeInteractorClass.obtenerHistorialTasas()
RetrofitClientDolarVzla.service.getExchangeRateHistory(from, to)
```

Los DTOs `DolarVzlaExchangeRateResponse`, `DolarVzlaSnapshot` y `DolarVzlaChangePercentage` permanecen intactos. No forman parte del nuevo flujo de actualización del Home.

---

## 10. Validaciones manuales

| Caso | Resultado esperado | Implementación |
|---|---|---|
| **1. Ambas exitosas** | Tres tasas actualizadas, presenter invocado una vez, un guardado | `DollarsResult.Ok` + `EuroResult.Ok` → rama A |
| **2. Dólares OK / euro con error HTTP** | USD actualizados, euro = euroOld, sin `fallbackAll()` | `!response.isSuccessful` → `EuroResult.Fail` → rama B |
| **3. Dólares OK / euro con `moneda != EUR`** | La respuesta se rechaza, euro = euroOld, dólares actualizados | `isEuroOfficial = false` → `EuroResult.Fail` → rama B |
| **4. Dólares fallan / euro exitoso** | USD = old, euro actualizado, sin `fallbackAll()` | `DollarsResult.Fail` + `EuroResult.Ok` → rama C |
| **5. Ambas fallan** | `fallbackAll()` exactamente una vez, sin guardado nuevo | `Fail && Fail` → `fallbackAll(); return@launch` |
| **6. Euro con `promedio == null`** | `isValidRate(null) = false` → euroOld, sin guardar cero | `isValidRate()` rechaza null |
| **7. Euro con `promedio <= 0`** | `isValidRate()` falla → euroOld | `value > 0.0` en `isValidRate()` |
| **8. Euro con formato de texto variado (`" eur "`, `" OFICIAL "`)** | Tasa aceptada | `trim()` + `equals(..., ignoreCase = true)` |
| **9. Dólares en orden invertido** | Oficial y paralelo identificados por `fuente`, no por índice | `firstOrNull { fuente == "oficial" }` / `{ fuente == "paralelo" }` |
| **10. Compilación** | `BUILD SUCCESSFUL` | Verificado — `BUILD SUCCESSFUL in 3s`, cero errores |

---

## 11. Confirmaciones finales

| Criterio | Estado |
|---|---|
| La aplicación consulta `https://ve.dolarapi.com/v1/dolares` | ✅ |
| La aplicación consulta `https://ve.dolarapi.com/v1/euros/oficial` | ✅ |
| El dólar oficial, el dólar paralelo y el euro utilizan `promedio` | ✅ |
| El euro se valida mediante `moneda == EUR` y `fuente == oficial` | ✅ |
| Las consultas reutilizan `RetrofitClientDolarApiVe` | ✅ No se crea otro cliente Retrofit |
| No se utiliza API key ni `x-dolarvzla-key` | ✅ |
| El presenter y `SharedPreferences` se actualizan una sola vez por ejecución | ✅ |
| Una falla parcial no descarta tasas válidas del otro endpoint | ✅ Solo el caso D activa `fallbackAll()` |
| El endpoint de historial no fue modificado | ✅ `getExchangeRateHistory()` intacto |
| El proyecto compila correctamente | ✅ `BUILD SUCCESSFUL in 3s` |
