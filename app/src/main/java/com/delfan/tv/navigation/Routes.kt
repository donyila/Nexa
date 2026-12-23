package com.delfan.tv.navigation

import android.net.Uri

object Routes {
    const val HOME = "home"
    const val MOVIES = "movies"
    const val SERIES = "series"
    const val GENRES = "genres"
    const val COLLECTIONS = "collections"
    const val SEARCH = "search"
    const val ACCOUNT = "account"
    const val FAVORITES = "favorites"
    const val SETTINGS = "settings"
    const val SERVERS = "servers"
    const val SUPPORT = "support"
    const val LAST_VIEWED = "last_viewed"
    const val LOGIN = "login"

    const val DETAILS_PATTERN = "details/{id}"
    const val COLLECTION_PATTERN = "collection/{id}"
    const val CAST_PATTERN = "cast/{id}?name={name}"
    const val GENRE_PATTERN = "genre/{id}"
    const val PLAYER_PATTERN = "player/{id}?episodeId={episodeId}&trailerUrl={trailerUrl}&qualityId={qualityId}"

    fun details(id: String) = "details/$id"
    fun collection(id: String) = "collection/$id"
    fun cast(id: String, name: String? = null): String =
        if (name.isNullOrBlank()) "cast/$id" else "cast/$id?name=${Uri.encode(name)}"
    fun genre(id: String) = "genre/$id"
    fun player(id: String, episodeId: String? = null, trailerUrl: String? = null, qualityId: String? = null): String {
        val params = buildList {
            episodeId?.let { add("episodeId=${Uri.encode(it)}") }
            trailerUrl?.let { add("trailerUrl=${Uri.encode(it)}") }
            qualityId?.let { add("qualityId=${Uri.encode(it)}") }
        }
        return if (params.isEmpty()) "player/$id" else "player/$id?${params.joinToString("&")}"
    }

    val topLevel = setOf(HOME, MOVIES, SERIES, GENRES, COLLECTIONS, SEARCH, ACCOUNT, FAVORITES, SETTINGS, SERVERS, SUPPORT, LAST_VIEWED)
}
