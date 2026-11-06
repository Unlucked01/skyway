package ru.skyway.app.data

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import ru.skyway.app.data.repository.errorText

class ErrorTextTest {
    private fun error(code:String,status:Int=503):HttpException = HttpException(Response.error<Any>(status,
        """{"error":{"code":"$code","retryAfterSeconds":31}}""".toResponseBody("application/json".toMediaType())))
    @Test fun providerFailuresHaveDistinctActionableMessages() {
        assertNotEquals(errorText(error("UPSTREAM_AUTH")),errorText(error("UPSTREAM_UNAVAILABLE")))
        assertTrue(errorText(error("RATE_LIMITED",429)).contains("31"))
        assertTrue(errorText(error("INVALID_RESPONSE",502)).contains("данные"))
    }
}
