package com.coderGtm.yantra.arcade

import java.util.Locale
import kotlin.random.Random

/**
 * Pure Kotlin 6x5 Wordle engine with exact duplicate-letter scoring and QWERTY state tracking.
 */
class WordleEngine(
    private val wordPicker: (List<String>) -> String = { list -> list[Random.nextInt(list.size)] },
) {
    enum class LetterState(val priority: Int) {
        UNUSED(0),
        PENDING(0),
        ABSENT(1),
        PRESENT(2),
        CORRECT(3),
    }

    sealed class SubmitResult {
        data object TooShort : SubmitResult()
        data object InvalidWord : SubmitResult()
        data class Accepted(
            val rowIndex: Int,
            val states: List<LetterState>,
            val won: Boolean,
            val lost: Boolean,
        ) : SubmitResult()
    }

    val maxRows = 6
    val wordLen = 5

    var targetWord: String = wordPicker(WordleWordList.ANSWERS)
        private set
    val boardLetters: Array<CharArray> = Array(maxRows) { CharArray(wordLen) { ' ' } }
    val boardStates: Array<Array<LetterState>> = Array(maxRows) { Array(wordLen) { LetterState.UNUSED } }
    val keyboardStates: MutableMap<Char, LetterState> = HashMap()

    var currentRow: Int = 0
        private set
    var currentCol: Int = 0
        private set
    var finished: Boolean = false
        private set
    var won: Boolean = false
        private set

    fun reset(fixedWord: String? = null) {
        targetWord = (fixedWord?.uppercase(Locale.ROOT)?.takeIf { it.length == wordLen }
            ?: wordPicker(WordleWordList.ANSWERS))
        for (r in 0 until maxRows) {
            for (c in 0 until wordLen) {
                boardLetters[r][c] = ' '
                boardStates[r][c] = LetterState.UNUSED
            }
        }
        keyboardStates.clear()
        currentRow = 0
        currentCol = 0
        finished = false
        won = false
    }

    fun typeLetter(ch: Char): Boolean {
        if (finished || currentRow >= maxRows || currentCol >= wordLen) return false
        val upper = ch.uppercaseChar()
        if (upper !in 'A'..'Z') return false
        boardLetters[currentRow][currentCol] = upper
        boardStates[currentRow][currentCol] = LetterState.PENDING
        currentCol++
        return true
    }

    fun backspace(): Boolean {
        if (finished || currentCol <= 0) return false
        currentCol--
        boardLetters[currentRow][currentCol] = ' '
        boardStates[currentRow][currentCol] = LetterState.UNUSED
        return true
    }

    fun submitCurrentGuess(requireDictionaryMatch: Boolean = true): SubmitResult {
        if (finished || currentRow >= maxRows) return SubmitResult.InvalidWord
        if (currentCol < wordLen) return SubmitResult.TooShort

        val guess = String(boardLetters[currentRow])
        if (requireDictionaryMatch &&
            guess != targetWord &&
            !WordleWordList.VALID_GUESSES.contains(guess)
        ) {
            return SubmitResult.InvalidWord
        }

        val scored = evaluateGuess(targetWord, guess)
        for (c in 0 until wordLen) {
            boardStates[currentRow][c] = scored[c]
            val ch = guess[c]
            val existing = keyboardStates[ch] ?: LetterState.UNUSED
            if (scored[c].priority > existing.priority) {
                keyboardStates[ch] = scored[c]
            }
        }

        val rowUsed = currentRow
        val isWin = scored.all { it == LetterState.CORRECT }
        if (isWin) {
            won = true
            finished = true
        } else {
            currentRow++
            currentCol = 0
            if (currentRow >= maxRows) {
                finished = true
            }
        }
        return SubmitResult.Accepted(
            rowIndex = rowUsed,
            states = scored,
            won = isWin,
            lost = finished && !isWin,
        )
    }

    companion object {
        fun evaluateGuess(target: String, guess: String): List<LetterState> {
            val t = target.uppercase(Locale.ROOT)
            val g = guess.uppercase(Locale.ROOT)
            require(t.length == 5 && g.length == 5)
            val result = Array(5) { LetterState.ABSENT }
            val remaining = IntArray(26)

            for (i in 0 until 5) {
                if (g[i] == t[i]) {
                    result[i] = LetterState.CORRECT
                } else {
                    val idx = t[i] - 'A'
                    if (idx in 0 until 26) remaining[idx]++
                }
            }
            for (i in 0 until 5) {
                if (result[i] == LetterState.CORRECT) continue
                val idx = g[i] - 'A'
                if (idx in 0 until 26 && remaining[idx] > 0) {
                    result[i] = LetterState.PRESENT
                    remaining[idx]--
                }
            }
            return result.toList()
        }
    }
}
