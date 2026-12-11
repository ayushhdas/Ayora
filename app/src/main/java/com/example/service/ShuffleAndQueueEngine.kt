package com.example.service

import com.example.data.cleaner.MetadataCleaner
import com.example.data.db.TrackEntity
import kotlin.random.Random

/**
 * Pure, testable queue & shuffle engine supporting:
 * - True Fisher-Yates (Knuth) no-repeat shuffle deck
 * - Shuffle Full Albums mode (albums shuffled, track order within each album preserved)
 * - Linked Tracks ("Join Songs") kept strictly consecutive in exact order even during shuffle
 * - Hard Blacklist filtering (tracks & artists excluded from shuffle picks)
 */
object ShuffleAndQueueEngine {

    /**
     * Groups queue indices into indivisible blocks whenever tracks are linked (A -> B -> C).
     */
    fun buildLinkedBlocks(
        queue: List<TrackEntity>,
        linkedPairs: Map<String, String>
    ): List<List<Int>> {
        if (queue.isEmpty()) return emptyList()
        val idToIndex = HashMap<String, Int>(queue.size)
        queue.forEachIndexed { idx, t -> idToIndex.putIfAbsent(t.id, idx) }

        val visited = BooleanArray(queue.size)
        val blocks = mutableListOf<List<Int>>()

        // Determine tracks that are targets of a link so chains start from their true head
        val secondIds = linkedPairs.values.toHashSet()

        fun collectChain(startIdx: Int): List<Int> {
            val chain = mutableListOf<Int>()
            var curIdx = startIdx
            while (curIdx in queue.indices && !visited[curIdx]) {
                visited[curIdx] = true
                chain.add(curIdx)
                val nextId = linkedPairs[queue[curIdx].id] ?: break
                val nextIdx = idToIndex[nextId] ?: break
                curIdx = nextIdx
            }
            return chain
        }

        // First pass: start chains from unlinked or chain-head tracks
        for (i in queue.indices) {
            if (!visited[i] && queue[i].id !in secondIds) {
                blocks.add(collectChain(i))
            }
        }
        // Second pass: catch any cyclic or orphan linked items
        for (i in queue.indices) {
            if (!visited[i]) {
                blocks.add(collectChain(i))
            }
        }
        return blocks
    }

    /**
     * Builds a true Fisher-Yates (Knuth) no-repeat shuffle order over [queue],
     * starting at [currentIndex] (and its linked chain), excluding hard-blacklisted items
     * unless all items are blacklisted.
     */
    fun buildFisherYatesShuffleOrder(
        queue: List<TrackEntity>,
        currentIndex: Int,
        linkedPairs: Map<String, String> = emptyMap(),
        blacklistedTrackIds: Set<String> = emptySet(),
        blacklistedArtists: Set<String> = emptySet(),
        random: Random = Random.Default
    ): List<Int> {
        if (queue.isEmpty()) return emptyList()
        val blArtistsLower = blacklistedArtists.map { it.lowercase() }.toHashSet()
        val allBlocks = buildLinkedBlocks(queue, linkedPairs)

        val currentBlock = allBlocks.firstOrNull { currentIndex in it }
        val otherBlocks = allBlocks
            .filter { it !== currentBlock }
            .filter { block ->
                block.none { idx ->
                    isBlacklisted(queue[idx], blacklistedTrackIds, blArtistsLower)
                }
            }
            .ifEmpty { allBlocks.filter { it !== currentBlock } }
            .toMutableList()

        // True Fisher-Yates (Knuth) shuffle: O(N), uniform permutation, zero repeats
        for (i in otherBlocks.lastIndex downTo 1) {
            val j = random.nextInt(i + 1)
            val tmp = otherBlocks[i]
            otherBlocks[i] = otherBlocks[j]
            otherBlocks[j] = tmp
        }

        val result = ArrayList<Int>(queue.size)
        if (currentBlock != null) {
            // Keep current index at the front of its block if started mid-chain, otherwise keep full block order
            val posInBlock = currentBlock.indexOf(currentIndex)
            if (posInBlock > 0) {
                result.addAll(currentBlock.subList(posInBlock, currentBlock.size))
                result.addAll(currentBlock.subList(0, posInBlock))
            } else {
                result.addAll(currentBlock)
            }
        }
        for (block in otherBlocks) {
            result.addAll(block)
        }
        return result
    }

    /**
     * Builds a "Shuffle Full Albums" order: groups tracks by album (preserving track order within
     * each album), Fisher-Yates shuffles the albums, and keeps the current album first.
     */
    fun buildAlbumShuffleOrder(
        queue: List<TrackEntity>,
        currentIndex: Int,
        blacklistedTrackIds: Set<String> = emptySet(),
        blacklistedArtists: Set<String> = emptySet(),
        random: Random = Random.Default
    ): List<Int> {
        if (queue.isEmpty()) return emptyList()
        val blArtistsLower = blacklistedArtists.map { it.lowercase() }.toHashSet()

        val albumBuckets = LinkedHashMap<String, MutableList<Int>>()
        queue.forEachIndexed { idx, track ->
            if (idx == currentIndex || !isBlacklisted(track, blacklistedTrackIds, blArtistsLower)) {
                val key = track.album.trim().lowercase().ifBlank { "single_${track.id}" }
                albumBuckets.getOrPut(key) { mutableListOf() }.add(idx)
            }
        }
        val allGroups = albumBuckets.values.toList()
        val currentGroup = allGroups.firstOrNull { currentIndex in it }
        val otherGroups = allGroups.filter { it !== currentGroup }.toMutableList()

        // Fisher-Yates shuffle over album groups
        for (i in otherGroups.lastIndex downTo 1) {
            val j = random.nextInt(i + 1)
            val tmp = otherGroups[i]
            otherGroups[i] = otherGroups[j]
            otherGroups[j] = tmp
        }

        val result = ArrayList<Int>(queue.size)
        if (currentGroup != null) {
            val pos = currentGroup.indexOf(currentIndex).coerceAtLeast(0)
            result.addAll(currentGroup.subList(pos, currentGroup.size))
            if (pos > 0) result.addAll(currentGroup.subList(0, pos))
        }
        for (group in otherGroups) {
            result.addAll(group)
        }
        return result
    }

    fun isBlacklisted(
        track: TrackEntity,
        blacklistedTrackIds: Set<String>,
        blacklistedArtistsLower: Set<String>
    ): Boolean {
        if (track.id in blacklistedTrackIds) return true
        if (blacklistedArtistsLower.isEmpty()) return false
        return MetadataCleaner.splitCollaborators(track.artist)
            .any { it.lowercase() in blacklistedArtistsLower }
    }
}
