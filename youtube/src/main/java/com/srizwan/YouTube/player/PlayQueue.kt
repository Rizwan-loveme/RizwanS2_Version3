package com.srizwan.YouTube.player

import com.srizwan.YouTube.data.YtItem
import com.srizwan.YouTube.data.YtRepository
import org.schabi.newpipe.extractor.Page

/**
 * The open playlist in its own order (1, 2, 3 ...), used by the Prev / Next buttons of the player screen and the
 * popup. Held in memory only. Main thread only.
 */
object PlayQueue {
    private val urls = ArrayList<String>()
    private var index = -1
    private var listUrl = ""
    private var next: Page? = null
    private var loading = false
    private var generation = 0

    val current: String? get() = urls.getOrNull(index)
    val hasPrev: Boolean get() = index > 0
    val hasNext: Boolean get() = index >= 0 && (index < urls.size - 1 || next != null)

    fun set(playlistUrl: String, videos: List<String>, start: String, nextPage: Page?) {
        clear()
        listUrl = playlistUrl
        urls.addAll(videos)
        next = nextPage
        index = urls.indexOf(start)
    }

    fun clear() {
        generation++
        urls.clear()
        index = -1
        next = null
        loading = false
    }

    /** The player shows [url]: follow it. A video outside the list hides the buttons. */
    fun sync(url: String) {
        index = urls.indexOf(url)
    }

    /** Goes [delta] videos on and gives the new url; loads the next part of a long playlist when needed. */
    fun move(delta: Int, onVideo: (String) -> Unit, onFail: () -> Unit) {
        if (index < 0 || loading) return
        val target = index + delta
        if (target in urls.indices) {
            index = target
            onVideo(urls[target])
            return
        }
        val page = next ?: return
        if (target < 0) return
        loading = true
        val g = generation
        val from = index
        YtRepository.async({ YtRepository.playlistMore(listUrl, page) }) { result ->
            if (g != generation) return@async
            loading = false
            result.onSuccess { more ->
                urls.addAll(more.items.filterIsInstance<YtItem.Video>().map { it.url }.filter { it !in urls })
                next = more.next
                if (index == from) move(delta, onVideo, onFail)
            }.onFailure { onFail() }
        }
    }
}
