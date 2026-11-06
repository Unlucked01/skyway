package ru.skyway.app.data.remote

sealed interface FlightSourceError {
    data object MissingKey : FlightSourceError
    data object Unauthorized : FlightSourceError
    data class RateLimited(val retryAfterSeconds: Int?) : FlightSourceError
    data object Unavailable : FlightSourceError
    data object Offline : FlightSourceError
    data object InvalidResponse : FlightSourceError
}

class FlightSourceException(val error: FlightSourceError) : Exception(error.toString())

fun FlightSourceError.userMessage(): String = when (this) {
    FlightSourceError.MissingKey ->
        "Ключ SerpApi не задан. Добавьте SERPAPI_API_KEY в local.properties и пересоберите приложение"
    FlightSourceError.Unauthorized -> "SerpApi отклонил ключ. Проверьте SERPAPI_API_KEY"
    is FlightSourceError.RateLimited ->
        if (retryAfterSeconds != null && retryAfterSeconds > 0) {
            "Лимит запросов. Повторите через $retryAfterSeconds сек."
        } else {
            "Лимит запросов SerpApi. Повторите позже"
        }
    FlightSourceError.Unavailable -> "Источник не ответил вовремя или временно недоступен. Повторите позже"
    FlightSourceError.Offline -> "Не удалось обновить. Проверьте подключение; сохранённые данные доступны"
    FlightSourceError.InvalidResponse -> "Источник вернул неподходящие данные"
}
