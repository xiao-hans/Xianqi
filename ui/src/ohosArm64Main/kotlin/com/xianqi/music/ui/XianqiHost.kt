@file:OptIn(ExperimentalForeignApi::class, ExperimentalNativeApi::class)

package com.xianqi.music.ui

import androidx.compose.ui.window.ComposeArkUIViewController
import com.xianqi.music.player.PlayerRuntimeRegistry
import kotlinx.cinterop.*
import kotlinx.coroutines.initMainHandler
import kotlin.experimental.ExperimentalNativeApi
import platform.ArkTS.ArkTS_Napi_NativeModule.napi_env
import platform.ArkTS.ArkTS_Napi_NativeModule.napi_value

private object OhosPlayerHost
private lateinit var catalog: NativeCatalog
private typealias Send = CPointer<CFunction<(CPointer<ByteVar>?, CPointer<ByteVar>?, CPointer<ByteVar>?) -> Unit>>

@CName("XianqiCatalogEvent")
fun catalogEvent(event: CPointer<ByteVar>?, ticket: CPointer<ByteVar>?, value: CPointer<ByteVar>?) {
    if (::catalog.isInitialized && event != null && ticket != null && value != null) {
        catalog.receive(event.toKString(), ticket.toKString(), value.toKString())
    }
}

@CName("XianqiArkUIViewController")
fun xianqiArkUIViewController(env: napi_env, send: Send): napi_value {
    initMainHandler(env)
    PlayerRuntimeRegistry.registerOwner(OhosPlayerHost)
    if (!::catalog.isInitialized) catalog = NativeCatalog(
        send = { command, ticket, value ->
            memScoped { send(command.cstr.ptr, ticket.cstr.ptr, value.cstr.ptr) }
        },
        preferProgressiveAudio = false,
    )
    return ComposeArkUIViewController(env) { NativeCatalogHost(catalog) }
}
