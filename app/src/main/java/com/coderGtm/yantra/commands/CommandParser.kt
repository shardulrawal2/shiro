package com.coderGtm.yantra.commands

import java.util.Locale

/**
 * Tokenizes Shiro CLI commands while preserving quoted arguments, extracting -flag/-key=val flags,
 * and leaving numeric negatives like -5 or -1 intact as positional arguments.
 */
object CommandParser {

    fun parse(rawInput: String, expandedInput: String = rawInput): ParsedCommandAST {
        val trimmedExpanded = expandedInput.trim()
        if (trimmedExpanded.isEmpty()) {
            return ParsedCommandAST(
                rawInput = rawInput,
                expandedInput = expandedInput,
                primaryToken = "",
                flags = emptyMap(),
                positionalArgs = emptyList(),
                rawArgRemainder = "",
            )
        }

        val tokens = tokenize(trimmedExpanded)
        val primary = tokens.first().lowercase(Locale.ROOT)
        val rawRemainder = extractArgRemainder(trimmedExpanded)

        val flags = linkedMapOf<String, String>()
        val positional = mutableListOf<String>()

        for (i in 1 until tokens.size) {
            val token = tokens[i]
            if (isOptionFlag(token)) {
                val stripped = token.removePrefix("--").removePrefix("-")
                val eqIdx = stripped.indexOf('=')
                if (eqIdx > 0) {
                    val key = stripped.substring(0, eqIdx).lowercase(Locale.ROOT)
                    val value = stripped.substring(eqIdx + 1)
                    flags[key] = value
                } else {
                    flags[stripped.lowercase(Locale.ROOT)] = "true"
                }
            } else {
                positional.add(token)
            }
        }

        return ParsedCommandAST(
            rawInput = rawInput,
            expandedInput = trimmedExpanded,
            primaryToken = primary,
            flags = flags,
            positionalArgs = positional,
            rawArgRemainder = rawRemainder,
        )
    }

    internal fun tokenize(input: String): List<String> {
        val tokens = mutableListOf<String>()
        val current = StringBuilder()
        var inSingle = false
        var inDouble = false
        var hasTokenContent = false
        var i = 0

        while (i < input.length) {
            val ch = input[i]
            when {
                ch == '\\' && i + 1 < input.length && (inDouble || !inSingle) -> {
                    current.append(input[i + 1])
                    hasTokenContent = true
                    i += 2
                    continue
                }
                ch == '\'' && !inDouble -> {
                    inSingle = !inSingle
                    hasTokenContent = true
                }
                ch == '"' && !inSingle -> {
                    inDouble = !inDouble
                    hasTokenContent = true
                }
                ch.isWhitespace() && !inSingle && !inDouble -> {
                    if (hasTokenContent) {
                        tokens.add(current.toString())
                        current.setLength(0)
                        hasTokenContent = false
                    }
                }
                else -> {
                    current.append(ch)
                    hasTokenContent = true
                }
            }
            i++
        }

        if (hasTokenContent) {
            tokens.add(current.toString())
        }
        return tokens
    }

    private fun extractArgRemainder(trimmedInput: String): String {
        var inSingle = false
        var inDouble = false
        var i = 0
        while (i < trimmedInput.length) {
            val ch = trimmedInput[i]
            when {
                ch == '\\' && i + 1 < trimmedInput.length -> i++
                ch == '\'' && !inDouble -> inSingle = !inSingle
                ch == '"' && !inSingle -> inDouble = !inDouble
                ch.isWhitespace() && !inSingle && !inDouble -> {
                    return trimmedInput.substring(i).trimStart()
                }
            }
            i++
        }
        return ""
    }

    private fun isOptionFlag(token: String): Boolean {
        if (!token.startsWith("-") || token.length < 2) return false
        val body = if (token.startsWith("--")) token.substring(2) else token.substring(1)
        if (body.isEmpty()) return false
        return body[0].isLetter()
    }
}
