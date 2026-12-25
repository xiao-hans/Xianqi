package com.xianqi.music.ui

import androidx.compose.ui.window.ComposeUIViewController
import com.xianqi.music.player.PlayerRuntimeRegistry

private object IosPlayerHost

private lateinit var catalog: NativeCatalog

fun catalogEvent(event: String, ticket: String, value: String) = catalog.receive(event, ticket, value)

fun xianqiViewController(send: (String, String, String) -> Unit) = run {
    PlayerRuntimeRegistry.registerOwner(IosPlayerHost)
    if (!::catalog.isInitialized) catalog = NativeCatalog(send, preferProgressiveAudio = true)
    ComposeUIViewController { NativeCatalogHost(catalog) }
}
