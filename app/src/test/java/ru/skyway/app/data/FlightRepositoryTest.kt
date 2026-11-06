package ru.skyway.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.skyway.app.data.local.SkyWayDatabase
import ru.skyway.app.data.remote.FlightApi
import ru.skyway.app.data.repository.*
import ru.skyway.app.model.*
import java.time.Instant
import kotlinx.coroutines.async

@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class FlightRepositoryTest {
    private lateinit var db: SkyWayDatabase
    private val response=Wire.json.decodeFromString<SearchResponse>(javaClass.getResource("/search-valid.json")!!.readText())
    private val query=SearchQuery("CDG","FRA","2026-11-19")
    @Before fun setup() { db=Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(),SkyWayDatabase::class.java).allowMainThreadQueries().build() }
    @After fun close() { db.close() }
    @Test fun ttlEmptyAndOfflinePreservation() = runTest {
        var now=Instant.parse(response.fetchedAt).epochSecond
        var count=0; var fail=false; var next=response
        val api=object: FlightApi {
            override suspend fun search(origin:String,destination:String,date:String,force:Boolean):SearchResponse {
                count++; if(fail) error("offline"); return next.copy(fetchedAt=Instant.ofEpochSecond(now).toString())
            }
        }
        val repo=FlightRepository(db,api,{now},{now*1000})
        repo.refresh(query,false); assertEquals(1,count)
        now+=899; repo.refresh(query,false); assertEquals(1,count)
        now++; repo.refresh(query,false); assertEquals(2,count)
        fail=true; now+=900; assertTrue(repo.refresh(query,false) is RefreshResult.Failed)
        assertEquals(1,repo.observeSearch(query).first().flights.size)
        fail=false; next=response.copy(flights=emptyList()); now+=900; repo.refresh(query,false)
        assertTrue(repo.observeSearch(query).first().flights.isEmpty())
        assertNotNull(repo.observeSearch(query).first().fetchedAt)
    }
    @Test fun savesAreUniqueConflictsDoNotOverwrite() = runTest {
        db.dao().applySearch(response)
        val repo=TripRepository(db)
        val flight=response.flights.first()
        assertTrue(repo.save(flight) is SaveResult.Saved)
        assertTrue(repo.save(flight) is SaveResult.Existing)
        val saved=repo.observeTrips().first().single()
        assertTrue(repo.importTrip(saved) is ImportResult.Duplicate)
        assertTrue(repo.importTrip(saved.copy(flight=flight.copy(priceMinor=1))) is ImportResult.Conflict)
        assertEquals(flight.priceMinor,repo.observeTrips().first().single().flight.priceMinor)
    }
    @Test fun forceCooldownClockRollbackAndChangedSnapshot() = runTest {
        var now=Instant.parse(response.fetchedAt).epochSecond
        var monotonic=0L
        var count=0
        val api=object:FlightApi {override suspend fun search(origin:String,destination:String,date:String,force:Boolean):SearchResponse {count++;return response.copy(fetchedAt=Instant.ofEpochSecond(now).toString())}}
        val repo=FlightRepository(db,api,{now},{monotonic})
        repo.refresh(query,true);monotonic=14000
        assertTrue(repo.refresh(query,true) is RefreshResult.Failed);assertEquals(1,count)
        monotonic=15000;repo.refresh(query,true);assertEquals(2,count)
        now-=100;repo.refresh(query,false);assertEquals(3,count)
        val old=response.flights.first()
        db.dao().applySearch(response.copy(flights=listOf(old.copy(priceMinor=1))))
        assertTrue(TripRepository(db).save(old) is SaveResult.Changed)
    }
    @Test fun concurrentSavesAndIndependentImport() = runTest {
        db.dao().applySearch(response)
        val repository=TripRepository(db)
        val attempts=(1..10).map {async {repository.save(response.flights.first())}}
        assertEquals(1,attempts.map{it.await()}.count{it is SaveResult.Saved})
        val trip=repository.observeTrips().first().single()
        repository.deleteTrip(trip.tripId)
        assertTrue(repository.importTrip(trip) is ImportResult.Saved)
        assertEquals(1,repository.observeTrips().first().size)
    }
}
