package com.ghostbridge.app.host.media

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import com.ghostbridge.app.data.log.DiagnosticLog
import com.ghostbridge.app.data.model.LbPlayPlaylistPayload
import com.ghostbridge.app.data.model.LbPlaySongPayload
import com.ghostbridge.app.data.model.LbPlaylistItem
import com.ghostbridge.app.data.model.LbPlaylistSongsResultPayload
import com.ghostbridge.app.data.model.LbPlaylistsResultPayload
import com.ghostbridge.app.data.model.LbSongItem
import com.ghostbridge.app.data.model.LbSongsResultPayload
import com.ghostbridge.app.data.model.LbStatusPayload
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

sealed class LiteBeatEvent {
    data class Songs(val reqId: String, val payload: LbSongsResultPayload) : LiteBeatEvent()
    data class Playlists(val reqId: String, val payload: LbPlaylistsResultPayload) : LiteBeatEvent()
    data class PlaylistSongs(val reqId: String, val payload: LbPlaylistSongsResultPayload) : LiteBeatEvent()
    data class Status(val reqId: String, val payload: LbStatusPayload) : LiteBeatEvent()
    data class Error(val reqId: String, val message: String) : LiteBeatEvent()
}

class LiteBeatBridge(private val context: Context) {
    private val tag = "LiteBeatBridge"
    private var registered = false

    private val _events = MutableSharedFlow<LiteBeatEvent>(extraBufferCapacity = 32)
    val events: SharedFlow<LiteBeatEvent> = _events.asSharedFlow()

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action != ACTION_RESPONSE) return
            val reqId = intent.getStringExtra(EXTRA_REQ_ID).orEmpty()
            val raw = intent.getStringExtra(EXTRA_JSON) ?: return
            runCatching {
                val obj = JSONObject(raw)
                when (obj.optString("type")) {
                    "SONGS" -> {
                        val songs = parseSongs(obj.optJSONArray("songs"))
                        _events.tryEmit(
                            LiteBeatEvent.Songs(
                                reqId,
                                LbSongsResultPayload(
                                    query = obj.optString("query"),
                                    total = obj.optInt("total", songs.size),
                                    songs = songs
                                )
                            )
                        )
                    }
                    "PLAYLISTS" -> {
                        val arr = obj.optJSONArray("playlists") ?: JSONArray()
                        val list = ArrayList<LbPlaylistItem>(arr.length())
                        for (i in 0 until arr.length()) {
                            val p = arr.getJSONObject(i)
                            list.add(
                                LbPlaylistItem(
                                    id = p.optLong("id"),
                                    name = p.optString("name"),
                                    songCount = p.optInt("songCount")
                                )
                            )
                        }
                        _events.tryEmit(LiteBeatEvent.Playlists(reqId, LbPlaylistsResultPayload(list)))
                    }
                    "PLAYLIST_SONGS" -> {
                        val songs = parseSongs(obj.optJSONArray("songs"))
                        _events.tryEmit(
                            LiteBeatEvent.PlaylistSongs(
                                reqId,
                                LbPlaylistSongsResultPayload(
                                    playlistId = obj.optLong("playlistId"),
                                    songs = songs
                                )
                            )
                        )
                    }
                    "STATUS" -> {
                        _events.tryEmit(
                            LiteBeatEvent.Status(
                                reqId,
                                LbStatusPayload(
                                    hasSong = obj.optBoolean("hasSong"),
                                    songId = obj.optLong("songId", -1L),
                                    title = obj.optString("title"),
                                    artist = obj.optString("artist"),
                                    isPlaying = obj.optBoolean("isPlaying"),
                                    shuffle = obj.optBoolean("shuffle"),
                                    repeatMode = obj.optString("repeatMode", "OFF"),
                                    isFavorite = obj.optBoolean("isFavorite")
                                )
                            )
                        )
                    }
                    "ERROR" -> {
                        _events.tryEmit(LiteBeatEvent.Error(reqId, obj.optString("message", "LiteBeat error")))
                    }
                    "ACK" -> {
                        if (!obj.optBoolean("ok", true)) {
                            _events.tryEmit(LiteBeatEvent.Error(reqId, obj.optString("message", "LiteBeat rejected command")))
                        }
                    }
                }
            }.onFailure {
                DiagnosticLog.error(tag, "Failed parsing LiteBeat response", it)
            }
        }
    }

    fun register() {
        if (registered) return
        val filter = IntentFilter(ACTION_RESPONSE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            context.registerReceiver(receiver, filter)
        }
        registered = true
    }

    fun unregister() {
        if (!registered) return
        runCatching { context.unregisterReceiver(receiver) }
        registered = false
    }

    fun listSongs(reqId: String, query: String, offset: Int, limit: Int) = send(reqId, "LIST_SONGS") {
        putExtra("query", query)
        putExtra("offset", offset)
        putExtra("limit", limit)
    }

    fun listPlaylists(reqId: String) = send(reqId, "LIST_PLAYLISTS")

    fun listPlaylistSongs(reqId: String, playlistId: Long) = send(reqId, "LIST_PLAYLIST_SONGS") {
        putExtra("playlistId", playlistId)
    }

    fun playSong(reqId: String, payload: LbPlaySongPayload) = send(reqId, "PLAY_SONG") {
        putExtra("songId", payload.songId)
        putExtra("playlistId", payload.playlistId)
        payload.shuffle?.let { putExtra("shuffle", it) }
    }

    fun playPlaylist(reqId: String, payload: LbPlayPlaylistPayload) = send(reqId, "PLAY_PLAYLIST") {
        putExtra("playlistId", payload.playlistId)
        putExtra("shuffle", payload.shuffle)
    }

    fun control(reqId: String, controlCmd: String, positionMs: Long = 0L) = send(reqId, "CONTROL") {
        putExtra("control", controlCmd)
        putExtra("positionMs", positionMs)
    }

    private fun send(reqId: String = UUID.randomUUID().toString(), cmd: String, block: (Intent.() -> Unit)? = null) {
        val intent = Intent(ACTION_BRIDGE_COMMAND).apply {
            setPackage(LITEBEAT_PKG)
            putExtra(EXTRA_CMD, cmd)
            putExtra(EXTRA_REQ_ID, reqId)
            block?.invoke(this)
        }
        runCatching { context.sendBroadcast(intent) }
            .onFailure { DiagnosticLog.error(tag, "Failed sending $cmd to LiteBeat", it) }
    }

    private fun parseSongs(arr: JSONArray?): List<LbSongItem> {
        if (arr == null) return emptyList()
        val list = ArrayList<LbSongItem>(arr.length())
        for (i in 0 until arr.length()) {
            val s = arr.getJSONObject(i)
            list.add(
                LbSongItem(
                    id = s.optLong("id"),
                    title = s.optString("title"),
                    artist = s.optString("artist"),
                    album = s.optString("album"),
                    durationMs = s.optLong("durationMs")
                )
            )
        }
        return list
    }

    companion object {
        const val LITEBEAT_PKG = "com.mohan.litebeat"
        const val ACTION_BRIDGE_COMMAND = "com.mohan.litebeat.action.BRIDGE_COMMAND"
        const val ACTION_RESPONSE = "com.ghostbridge.app.action.LITEBEAT_RESPONSE"
        const val EXTRA_CMD = "cmd"
        const val EXTRA_REQ_ID = "req_id"
        const val EXTRA_JSON = "json"
    }
}
