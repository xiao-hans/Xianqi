package com.xianqi.music.search

/** Tracks search request generations so late responses cannot overwrite newer searches. */
class SearchSession {
    private var seq: Int = 0
    private var running: Boolean = false
    private var currentKeyword: String = ""
    private var cancelled: Boolean = false

    fun begin(keyword: String): Int {
        seq++
        running = true
        cancelled = false
        currentKeyword = keyword
        return seq
    }

    fun cancel(): Int {
        seq++
        running = false
        cancelled = true
        return seq
    }

    fun current(): Int = seq

    fun isCurrent(token: Int): Boolean = token == seq

    fun finish(token: Int): Boolean {
        if (token != seq) return false
        running = false
        return true
    }

    fun isRunning(): Boolean = running

    fun keyword(): String = currentKeyword

    fun shouldAdopt(token: Int, keyword: String): Boolean =
        token == seq && !cancelled && keyword == currentKeyword
}
