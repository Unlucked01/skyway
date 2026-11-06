package ru.skyway.app.data.repository

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*
import ru.skyway.app.data.local.*
import ru.skyway.app.data.remote.FlightApi
import ru.skyway.app.model.*
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class FlightRepository(private val db:SkyWayDatabase,private val api:FlightApi,
    private val now:()->Long={Instant.now().epochSecond},private val monotonic:()->Long={System.nanoTime()/1000000}) {
    private val dao=db.dao()
    private val locks=ConcurrentHashMap<String,Mutex>()
    private val lastForce=ConcurrentHashMap<String,Long>()
    fun observeSearch(q:SearchQuery):Flow<SearchSnapshot> = combine(dao.searchFlights(q.key),dao.searchMeta(q.key)) { rows,meta ->
        SearchSnapshot(rows.map { Wire.json.decodeFromString<Flight>(it.json) },meta?.fetchedAt)
    }
    fun observeFlight(id:String)=dao.observeFlight(id).map { it?.let { Wire.json.decodeFromString<Flight>(it.json) } }
    fun observeFavorites()=dao.favorites().map { rows->rows.map { Wire.json.decodeFromString<Flight>(it.json) } }
    suspend fun setFavorite(id:String,enabled:Boolean) { if(enabled) dao.addFavorite(FavoriteRow(id)) else dao.removeFavorite(id) }
    suspend fun refresh(q:SearchQuery,force:Boolean):RefreshResult = locks.getOrPut(q.key){Mutex()}.withLock {
        val cached=dao.getSearch(q.key)
        val age=cached?.let { now()-Instant.parse(it.fetchedAt).epochSecond }
        if(!force && age!=null && age in 0..899) return@withLock RefreshResult.UsedCache
        if(force) {
            val elapsed=lastForce[q.key]?.let { monotonic()-it }
            if(elapsed!=null && elapsed in 0..14999) return@withLock RefreshResult.Failed("Подождите 15 секунд перед обновлением")
            lastForce[q.key]=monotonic()
        }
        try {
            val r=api.search(q.origin,q.destination,q.date,force)
            require(r.searchKey==q.key)
            Instant.parse(r.fetchedAt)
            r.flights.forEach { f -> TripCodec.encode(SavedTrip("00000000-0000-0000-0000-000000000000",f,r.fetchedAt)) }
            dao.applySearch(r)
            RefreshResult.Updated
        } catch(e:CancellationException) { throw e }
        catch(e:Exception) { RefreshResult.Failed(errorText(e)) }
    }
}
fun errorText(e:Exception):String {
    val http=e as? retrofit2.HttpException
    val error=runCatching { http?.response()?.errorBody()?.string()?.let {
        Wire.json.parseToJsonElement(it).jsonObject["error"]?.jsonObject
    } }.getOrNull()
    when(error?.get("code")?.jsonPrimitive?.contentOrNull) {
        "UPSTREAM_AUTH" -> return "Поиск пока не подключён. Проверьте ключ API на сервере"
        "UPSTREAM_UNAVAILABLE" -> return "Источник не ответил вовремя или временно недоступен. Повторите позже"
        "RATE_LIMITED" -> {
            val seconds=error["retryAfterSeconds"]?.jsonPrimitive?.intOrNull
            return if(seconds!=null && seconds>0) "Лимит запросов. Повторите через $seconds сек." else "Лимит запросов. Повторите позже"
        }
        "INVALID_RESPONSE" -> return "Источник вернул неподходящие данные"
    }
    return when(http?.code()) {
    400 -> "Проверьте маршрут и дату"
    429 -> "Лимит запросов. Повторите позже"
    503 -> "Источник недоступен. Проверьте подключение API на сервере"
    502 -> "Источник вернул неподходящие данные"
    else -> "Не удалось обновить. Проверьте подключение; сохранённые данные доступны"
}
}
