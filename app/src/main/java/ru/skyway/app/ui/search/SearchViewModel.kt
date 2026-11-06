package ru.skyway.app.ui.search

import androidx.lifecycle.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import ru.skyway.app.data.repository.FlightRepository
import ru.skyway.app.model.*
import java.time.LocalDate
import java.time.ZoneId

data class SearchUiState(val origin:String="CDG",val destination:String="FRA",val date:String=LocalDate.now().plusDays(14).toString(),
    val snapshot:SearchSnapshot=SearchSnapshot(),val loading:Boolean=false,val error:String?=null,val sort:String="PRICE",val searched:Boolean=false)
data class UiMessage(val id:Long,val text:String)
class SearchViewModel(private val repo:FlightRepository,val airports:List<Airport>,private val saved:SavedStateHandle):ViewModel() {
    private val _state=MutableStateFlow(SearchUiState(origin=saved["origin"]?:"CDG",destination=saved["destination"]?:"FRA",date=saved["date"]?:LocalDate.now().plusDays(14).toString()))
    val state=_state.asStateFlow()
    private var observation:Job?=null
    private var refreshJob:Job?=null
    private val _message=MutableStateFlow<UiMessage?>(null)
    val message=_message.asStateFlow()
    private var sequence=0L
    init { if(saved.get<Boolean>("searched")==true) observe() }
    fun notify(text:String) { _message.value=UiMessage(++sequence,text) }
    fun acknowledge(id:Long) { if(_message.value?.id==id) _message.value=null }
    private fun change(origin:String=state.value.origin,destination:String=state.value.destination,date:String=state.value.date) {
        observation?.cancel();refreshJob?.cancel()
        saved["origin"]=origin;saved["destination"]=destination;saved["date"]=date;saved["searched"]=false
        _state.value=state.value.copy(origin=origin,destination=destination,date=date,snapshot=SearchSnapshot(),searched=false,loading=false,error=null)
    }
    fun setOrigin(v:String)=change(origin=v)
    fun setDestination(v:String)=change(destination=v)
    fun setDate(v:String)=change(date=v)
    fun swap()=change(origin=state.value.destination,destination=state.value.origin)
    fun sort(v:String) { _state.update { it.copy(sort=v) } }
    fun validate():Boolean {
        val s=state.value
        val error=when {
            s.origin==s.destination->"Выберите разные аэропорты"
            airports.none { it.iata==s.origin } || airports.none { it.iata==s.destination }->"Выберите аэропорт из списка"
            runCatching { LocalDate.parse(s.date)<LocalDate.now(ZoneId.of(airports.first { it.iata==s.origin }.timezone)) }.getOrDefault(true)->"Выберите сегодняшнюю или будущую дату"
            else->null
        }
        _state.update { it.copy(error=error) };return error==null
    }
    private fun observe():SearchQuery {
        val q=state.value.let { SearchQuery(it.origin,it.destination,it.date) }
        observation?.cancel()
        observation=viewModelScope.launch { repo.observeSearch(q).collect { snapshot->_state.update { it.copy(snapshot=snapshot,searched=true) } } }
        return q
    }
    fun search(force:Boolean=false) {
        if(!validate() || state.value.loading) return
        saved["searched"]=true
        val q=observe()
        _state.update { it.copy(loading=true,error=null,searched=true) }
        refreshJob=viewModelScope.launch {
            val result=repo.refresh(q,force)
            _state.update { it.copy(loading=false,error=(result as? RefreshResult.Failed)?.message) }
            if(result is RefreshResult.Failed) notify(result.message)
            else if(force) notify("Данные обновлены")
        }
    }
}
