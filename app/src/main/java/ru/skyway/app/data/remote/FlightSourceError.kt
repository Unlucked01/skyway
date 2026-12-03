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
        "Токен Travelpayouts не задан. Добавьте TRAVELPAYOUTS_API_TOKEN в local.properties и пересоберите приложение"
    FlightSourceError.Unauthorized -> "Travelpayouts отклонил токен. Проверьте TRAVELPAYOUTS_API_TOKEN"
    is FlightSourceError.RateLimited ->
        if (retryAfterSeconds != null && retryAfterSeconds > 0) {
            "Лимит запросов. Повторите через $retryAfterSeconds сек."
        } else {
            "Лимит запросов Travelpayouts. Повторите позже"
        }
    FlightSourceError.Unavailable -> "Источник не ответил вовремя или временно недоступен. Повторите позже"
    FlightSourceError.Offline -> "Не удалось обновить. Проверьте подключение; сохранённые данные доступны"
    FlightSourceError.InvalidResponse -> "Источник вернул неподходящие данные"
}
