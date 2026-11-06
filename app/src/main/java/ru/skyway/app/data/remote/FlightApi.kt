package ru.skyway.app.data.remote
import retrofit2.http.GET
import retrofit2.http.Query
import ru.skyway.app.model.SearchResponse
interface FlightApi {
    @GET("api/flights") suspend fun search(@Query("origin") origin:String,@Query("destination") destination:String,
        @Query("date") date:String,@Query("force") force:Boolean):SearchResponse
}
