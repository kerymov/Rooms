package com.kerymov.data_common_speedcubing.scrambler

import com.kerymov.domain_common_speedcubing.models.Event
import com.kerymov.domain_common_speedcubing.models.Scramble
import com.kerymov.domain_common_speedcubing.utils.ScrambleGenerator
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.worldcubeassociation.tnoodle.scrambles.Puzzle
import org.worldcubeassociation.tnoodle.scrambles.PuzzleRegistry
import java.util.concurrent.ConcurrentHashMap

class TNoodleScrambleGenerator(
    private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default
) : ScrambleGenerator {

    private val puzzles = ConcurrentHashMap<Event, Puzzle>()
    private val eventMutexes = ConcurrentHashMap<Event, Mutex>()

    private val svgCacheLock = Any()
    private val svgCache = object : LinkedHashMap<Pair<Event, String>, String>(
        SVG_CACHE_CAPACITY + 1,
        0.75f,
        true
    ) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Pair<Event, String>, String>?): Boolean {
            return size > SVG_CACHE_CAPACITY
        }
    }

    override suspend fun generateScramble(event: Event): Scramble = withContext(defaultDispatcher) {
        val mutex = mutexFor(event)
        mutex.withLock {
            val puzzle = puzzleFor(event)
            val scrambleText = puzzle.generateScramble()
            val svg = puzzle.drawScramble(scrambleText, null).toString()
            putCachedSvg(event, scrambleText, svg)
            Scramble(
                scramble = scrambleText,
                imageSvg = svg
            )
        }
    }

    override suspend fun generateScrambleText(event: Event): String = withContext(defaultDispatcher) {
        val mutex = mutexFor(event)
        mutex.withLock {
            puzzleFor(event).generateScramble()
        }
    }

    override suspend fun renderScrambleSvg(event: Event, scramble: String): String {
        if (scramble.isBlank()) return ""

        getCachedSvg(event, scramble)?.let { return it }

        return withContext(defaultDispatcher) {
            getCachedSvg(event, scramble)?.let { return@withContext it }

            val mutex = mutexFor(event)
            mutex.withLock {
                getCachedSvg(event, scramble)?.let { return@withLock it }
                val svg = puzzleFor(event).drawScramble(scramble, null).toString()
                putCachedSvg(event, scramble, svg)
                svg
            }
        }
    }

    private fun mutexFor(event: Event): Mutex {
        return eventMutexes.computeIfAbsent(event) { Mutex() }
    }

    private fun puzzleFor(event: Event): Puzzle {
        return puzzles.computeIfAbsent(event) {
            event.toPuzzleRegistry().scrambler
        }
    }

    private fun getCachedSvg(event: Event, scramble: String): String? = synchronized(svgCacheLock) {
        svgCache[event to scramble]
    }

    private fun putCachedSvg(event: Event, scramble: String, svg: String) = synchronized(svgCacheLock) {
        svgCache[event to scramble] = svg
    }

    private fun Event.toPuzzleRegistry(): PuzzleRegistry = when (this) {
        Event.TWO_BY_TWO -> PuzzleRegistry.TWO
        Event.THREE_BY_THREE -> PuzzleRegistry.THREE
        Event.FOUR_BY_FOUR -> PuzzleRegistry.FOUR
        Event.FIVE_BY_FIVE -> PuzzleRegistry.FIVE
        Event.SIX_BY_SIX -> PuzzleRegistry.SIX
        Event.SEVEN_BY_SEVEN -> PuzzleRegistry.SEVEN
    }

    private companion object {
        const val SVG_CACHE_CAPACITY = 64
    }
}
