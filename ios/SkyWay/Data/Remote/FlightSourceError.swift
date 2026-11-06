import Foundation

enum FlightSourceError: Error, Equatable, Sendable {
    case missingKey
    case unauthorized
    case rateLimited(retryAfterSeconds: Int?)
    case unavailable
    case offline
    case invalidResponse

    var userMessage: String {
        switch self {
        case .missingKey:
            "Ключ SerpApi не задан. Добавьте SERPAPI_API_KEY в ios/Config/Secrets.xcconfig и пересоберите приложение"
        case .unauthorized:
            "SerpApi отклонил ключ. Проверьте SERPAPI_API_KEY"
        case .rateLimited(let seconds):
            if let seconds, seconds > 0 { "Лимит запросов. Повторите через \(seconds) сек." } else { "Лимит запросов SerpApi. Повторите позже" }
        case .unavailable:
            "Источник не ответил вовремя или временно недоступен. Повторите позже"
        case .offline:
            "Не удалось обновить. Проверьте подключение; сохранённые данные доступны"
        case .invalidResponse:
            "Источник вернул неподходящие данные"
        }
    }
}
