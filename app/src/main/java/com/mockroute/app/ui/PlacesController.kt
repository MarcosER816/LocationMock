package com.mockroute.app.ui

import com.mockroute.app.data.AppSettings
import com.mockroute.app.data.SettingsRepository
import com.mockroute.app.net.PlaceSearch
import com.mockroute.core.geo.GeoMath
import com.mockroute.core.geo.LatLon
import com.mockroute.core.geo.SavedPlace
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** What the place chosen in the search screen is for. */
enum class SearchFor(val title: String) {
    Show("Search a place"),
    RouteStart("Where does the route start?"),
    RouteEnd("Where to?"),
    RoutePoint("Next point"),
    TripStep("Go to which place?"),
}

sealed interface SearchState {
    data object Idle : SearchState
    data object Searching : SearchState
    data class Found(val query: String, val places: List<SavedPlace>) : SearchState
    /** Couldn't ask anybody. */
    data object Offline : SearchState
}

/** Search by name, and the places the user has saved. */
class PlacesController(
    private val scope: CoroutineScope,
    private val repo: SettingsRepository,
    private val search: PlaceSearch,
    private val settings: () -> AppSettings?,
) {
    private val _purpose = MutableStateFlow(SearchFor.Show)
    val purpose: StateFlow<SearchFor> = _purpose.asStateFlow()

    /** What the search field starts with. */
    var firstQuery: String = ""
        private set

    private val _state = MutableStateFlow<SearchState>(SearchState.Idle)
    val state: StateFlow<SearchState> = _state.asStateFlow()

    /** Middle of the map: results near it come first. */
    @Volatile var near: LatLon? = null
    private var job: Job? = null

    /** Before the search screen opens. With a [query] it is asked at once. */
    fun prepare(purpose: SearchFor, query: String = "") {
        job?.cancel()
        _purpose.value = purpose
        firstQuery = query
        _state.value = SearchState.Idle
        if (query.isNotBlank()) find(query)
    }

    fun find(query: String) {
        job?.cancel()
        if (query.isBlank()) {
            _state.value = SearchState.Idle
            return
        }
        _state.value = SearchState.Searching
        job = scope.launch {
            _state.value = try {
                SearchState.Found(query.trim(), search.search(query, near))
            } catch (e: PlaceSearch.Unavailable) {
                SearchState.Offline
            }
        }
    }

    fun remember(p: SavedPlace) = scope.launch { repo.addRecentPlace(p) }
    fun clearRecent() = scope.launch { repo.clearRecentPlaces() }

    /** The saved place at [p], if there is one. */
    fun savedAt(p: LatLon, places: List<SavedPlace> = settings()?.savedPlaces.orEmpty()): SavedPlace? =
        places.firstOrNull { GeoMath.haversineMeters(it.point, p) < 15 }

    /** Saves [p] as [name]; a place with that name moves there. */
    fun save(name: String, p: LatLon) = scope.launch {
        val now = settings()?.savedPlaces.orEmpty()
        val place = SavedPlace(name.trim(), p.lat, p.lon)
        repo.setSavedPlaces(now.filter { !it.name.equals(place.name, ignoreCase = true) } + place)
    }

    fun restore(places: List<SavedPlace>) = scope.launch { repo.setSavedPlaces(places) }
    fun delete(p: SavedPlace) = scope.launch { repo.setSavedPlaces(settings()?.savedPlaces.orEmpty() - p) }
}
