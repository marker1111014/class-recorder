package com.classrecorder.app.domain

/**
 * Pure-Kotlin LaTeX math formatter that transforms expressions like
 * `\(\dfrac{d}{dx}a^x=a^x\ln a\)` or `\((\text{常數})^{f(x)}\)` into clean
 * [InlineSpan] segments with typographic Unicode operators and native
 * superscript/subscript scripts.
 */
object LatexMathFormatter {

    private val SYMBOL_COMMANDS: Map<String, String> = mapOf(
        // Comparison & relations
        "approx" to "≈",
        "neq" to "≠",
        "ne" to "≠",
        "leq" to "≤",
        "le" to "≤",
        "geq" to "≥",
        "ge" to "≥",
        "equiv" to "≡",
        "sim" to "~",
        "simeq" to "≃",
        "cong" to "≅",
        "propto" to "∝",
        "ll" to "≪",
        "gg" to "≫",
        // Arrows
        "to" to "→",
        "rightarrow" to "→",
        "leftarrow" to "←",
        "leftrightarrow" to "↔",
        "Rightarrow" to "⇒",
        "Leftarrow" to "⇐",
        "Leftrightarrow" to "⇔",
        "iff" to "⇔",
        "implies" to "⇒",
        "mapsto" to "↦",
        // Arithmetic & binary operators
        "cdot" to "·",
        "times" to "×",
        "div" to "÷",
        "pm" to "±",
        "mp" to "∓",
        "circ" to "∘",
        "oplus" to "⊕",
        "otimes" to "⊗",
        "star" to "★",
        // Calculus & misc math symbols
        "infty" to "∞",
        "partial" to "∂",
        "nabla" to "∇",
        "int" to "∫",
        "iint" to "∬",
        "iiint" to "∭",
        "oint" to "∮",
        "sum" to "∑",
        "prod" to "∏",
        "coprod" to "∐",
        "prime" to "′",
        "degree" to "°",
        "angle" to "∠",
        "triangle" to "△",
        "perp" to "⊥",
        "parallel" to "∥",
        // Logic & sets
        "forall" to "∀",
        "exists" to "∃",
        "nexists" to "∄",
        "in" to "∈",
        "notin" to "∉",
        "ni" to "∋",
        "subset" to "⊂",
        "subseteq" to "⊆",
        "supset" to "⊃",
        "supseteq" to "⊇",
        "cup" to "∪",
        "cap" to "∩",
        "emptyset" to "∅",
        "varnothing" to "∅",
        "land" to "∧",
        "lor" to "∨",
        "lnot" to "¬",
        "neg" to "¬",
        "therefore" to "∴",
        "because" to "∵",
        "dots" to "…",
        "ldots" to "…",
        "cdots" to "⋯",
        "vdots" to "⋮",
        // Greek lowercase
        "alpha" to "α",
        "beta" to "β",
        "gamma" to "γ",
        "delta" to "δ",
        "epsilon" to "ε",
        "varepsilon" to "ε",
        "zeta" to "ζ",
        "eta" to "η",
        "theta" to "θ",
        "vartheta" to "θ",
        "iota" to "ι",
        "kappa" to "κ",
        "lambda" to "λ",
        "mu" to "μ",
        "nu" to "ν",
        "xi" to "ξ",
        "pi" to "π",
        "rho" to "ρ",
        "sigma" to "σ",
        "tau" to "τ",
        "upsilon" to "υ",
        "phi" to "φ",
        "varphi" to "φ",
        "chi" to "χ",
        "psi" to "ψ",
        "omega" to "ω",
        // Greek uppercase
        "Gamma" to "Γ",
        "Delta" to "Δ",
        "Theta" to "Θ",
        "Lambda" to "Λ",
        "Xi" to "Ξ",
        "Pi" to "Π",
        "Sigma" to "Σ",
        "Upsilon" to "Υ",
        "Phi" to "Φ",
        "Psi" to "Ψ",
        "Omega" to "Ω"
    )

    private val SPACED_BINARY_SYMBOLS = setOf(
        "=", "≈", "≠", "≤", "≥", "≡", "≃", "≅", "∝", "≪", "≫",
        "→", "←", "↔", "⇒", "⇐", "⇔", "↦",
        "×", "÷", "±", "∓", "·", "∈", "∉", "⊂", "⊆", "⊃", "⊇", "∪", "∩", "∧", "∨"
    )

    private val FUNCTION_NAMES = setOf(
        "sin", "cos", "tan", "cot", "sec", "csc",
        "arcsin", "arccos", "arctan", "sinh", "cosh", "tanh",
        "ln", "log", "exp", "lim", "limsup", "liminf",
        "max", "min", "sup", "inf", "arg", "det", "dim", "deg", "gcd", "mod", "Pr"
    )

    private val UNWRAP_COMMANDS = setOf(
        "text", "textrm", "textbf", "textit", "mathrm", "mathbf", "mathit",
        "mathcal", "mathsf", "boldsymbol", "operatorname", "mbox"
    )

    private val BLACKBOARD_MAP = mapOf(
        "R" to "ℝ",
        "N" to "ℕ",
        "Z" to "ℤ",
        "Q" to "ℚ",
        "C" to "ℂ",
        "E" to "𝔼",
        "P" to "ℙ"
    )

    private val UNICODE_SUPERSCRIPTS = mapOf(
        '0' to '⁰', '1' to '¹', '2' to '²', '3' to '³', '4' to '⁴',
        '5' to '⁵', '6' to '⁶', '7' to '⁷', '8' to '⁸', '9' to '⁹',
        '+' to '⁺', '-' to '⁻', '=' to '⁼', '(' to '⁽', ')' to '⁾',
        'n' to 'ⁿ', 'i' to 'ⁱ', 'x' to 'ˣ', 'y' to 'ʸ'
    )

    private val UNICODE_SUBSCRIPTS = mapOf(
        '0' to '₀', '1' to '₁', '2' to '₂', '3' to '₃', '4' to '₄',
        '5' to '₅', '6' to '₆', '7' to '₇', '8' to '₈', '9' to '₉',
        '+' to '₊', '-' to '₋', '=' to '₌', '(' to '₍', ')' to '₎',
        'a' to 'ₐ', 'e' to 'ₑ', 'i' to 'ᵢ', 'k' to 'ₖ', 'm' to 'ₘ',
        'n' to 'ₙ', 'o' to 'ₒ', 'p' to 'ₚ', 's' to 'ₛ', 't' to 'ₜ',
        'x' to 'ₓ'
    )

    fun formatLatexToSpans(rawMath: String, isBold: Boolean = false): List<InlineSpan> {
        val cleaned = normalizeDelimiters(rawMath)
        if (cleaned.isEmpty()) return emptyList()

        val spans = mutableListOf<InlineSpan>()
        val parser = MathParser(cleaned, spans, isBold)
        parser.parseUntilEnd()
        return mergeAdjacentMathSpans(spans)
    }

    fun formatSpansToReadablePlainText(spans: List<InlineSpan>): String {
        val sb = StringBuilder()
        for (span in spans) {
            when (span.script) {
                ScriptStyle.NONE -> sb.append(span.text)
                ScriptStyle.SUPERSCRIPT -> sb.append(toUnicodeScriptOrFallback(span.text, isSuper = true))
                ScriptStyle.SUBSCRIPT -> sb.append(toUnicodeScriptOrFallback(span.text, isSuper = false))
            }
        }
        return sb.toString()
    }

    fun toUnicodeScriptOrFallback(raw: String, isSuper: Boolean): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val map = if (isSuper) UNICODE_SUPERSCRIPTS else UNICODE_SUBSCRIPTS
        val converted = StringBuilder()
        var allMapped = true
        for (ch in trimmed) {
            if (ch == ' ') continue
            val mapped = map[ch]
            if (mapped != null) {
                converted.append(mapped)
            } else {
                allMapped = false
                break
            }
        }
        if (allMapped && converted.isNotEmpty()) {
            return converted.toString()
        }
        val prefix = if (isSuper) "^" else "_"
        return if (trimmed.length == 1 && trimmed[0].isLetterOrDigit()) {
            "$prefix$trimmed"
        } else {
            "$prefix($trimmed)"
        }
    }

    private fun normalizeDelimiters(raw: String): String {
        return raw.trim()
            .removePrefix("$$").removeSuffix("$$")
            .removePrefix("\\[").removeSuffix("\\]")
            .removePrefix("\\(").removeSuffix("\\)")
            .removePrefix("$").removeSuffix("$")
            .replace("\\left(", "(")
            .replace("\\right)", ")")
            .replace("\\left[", "[")
            .replace("\\right]", "]")
            .replace("\\left\\{", "{")
            .replace("\\right\\}", "}")
            .replace("\\left|", "|")
            .replace("\\right|", "|")
            .replace("\\left.", "")
            .replace("\\right.", "")
            .replace("\\displaystyle", "")
            .replace("\\limits", "")
            .replace("\\nolimits", "")
            .replace("\\,", " ")
            .replace("\\;", " ")
            .replace("\\:", " ")
            .replace("\\!", "")
            .replace("\\qquad", "  ")
            .replace("\\quad", " ")
            .replace("\\\\", "; ")
            .trim()
    }

    private class MathParser(
        private val input: String,
        private val out: MutableList<InlineSpan>,
        private val isBold: Boolean
    ) {
        private var pos = 0
        private val textBuf = StringBuilder()

        fun parseUntilEnd() {
            while (pos < input.length) {
                val ch = input[pos]
                when {
                    ch == '\\' -> handleBackslash()
                    ch == '^' || ch == '_' -> handleScript(isSuper = (ch == '^'))
                    ch == '{' -> {
                        val inner = readGroupOrSingleToken(consumeBrace = true)
                        appendParsedSubexpression(inner)
                    }
                    ch == '}' -> pos++
                    ch.isWhitespace() -> {
                        ensureSingleSpace()
                        pos++
                    }
                    ch == '=' -> {
                        appendSpacedOperator("=")
                        pos++
                    }
                    ch == '+' -> {
                        if (isUnaryContext()) {
                            textBuf.append('+')
                        } else {
                            appendSpacedOperator("+")
                        }
                        pos++
                    }
                    ch == '-' -> {
                        if (isUnaryContext()) {
                            textBuf.append('-')
                        } else {
                            appendSpacedOperator("-")
                        }
                        pos++
                    }
                    ch == ',' || ch == ';' -> {
                        trimTrailingSpaces()
                        textBuf.append(ch).append(' ')
                        pos++
                    }
                    else -> {
                        textBuf.append(ch)
                        pos++
                    }
                }
            }
            flushBuffer()
        }

        private fun handleBackslash() {
            pos++ // skip '\'
            if (pos >= input.length) return

            val next = input[pos]
            if (!next.isLetter()) {
                when (next) {
                    '{', '}', '|', '$', '%', '&', '#', '_' -> textBuf.append(next)
                    ' ' -> ensureSingleSpace()
                }
                pos++
                return
            }

            val start = pos
            while (pos < input.length && input[pos].isLetter()) {
                pos++
            }
            val cmd = input.substring(start, pos)

            when {
                cmd == "frac" || cmd == "dfrac" || cmd == "tfrac" -> {
                    skipWhitespace()
                    val numRaw = readGroupOrSingleToken(consumeBrace = true)
                    skipWhitespace()
                    val denRaw = readGroupOrSingleToken(consumeBrace = true)
                    emitFraction(numRaw, denRaw)
                }
                cmd == "sqrt" -> {
                    skipWhitespace()
                    var rootIndex: String? = null
                    if (pos < input.length && input[pos] == '[') {
                        rootIndex = readBracketGroup()
                        skipWhitespace()
                    }
                    val innerRaw = readGroupOrSingleToken(consumeBrace = true)
                    if (!rootIndex.isNullOrBlank()) {
                        flushBuffer()
                        val idxText = toPlainMath(rootIndex)
                        if (idxText.isNotEmpty()) {
                            out.add(InlineSpan(text = idxText, isBold = isBold, isMath = true, script = ScriptStyle.SUPERSCRIPT))
                        }
                    }
                    textBuf.append('√')
                    val innerSpans = formatLatexToSpans(innerRaw, isBold)
                    val innerFlat = innerSpans.joinToString("") { it.text }
                    val needsParens = innerFlat.length > 1 && !innerFlat.all { it.isLetterOrDigit() }
                    if (needsParens) {
                        textBuf.append('(')
                        flushBuffer()
                        out.addAll(innerSpans)
                        textBuf.append(')')
                    } else {
                        flushBuffer()
                        out.addAll(innerSpans)
                    }
                }
                cmd == "mathbb" -> {
                    skipWhitespace()
                    val arg = readGroupOrSingleToken(consumeBrace = true).trim()
                    textBuf.append(BLACKBOARD_MAP[arg] ?: arg)
                }
                cmd in UNWRAP_COMMANDS -> {
                    skipWhitespace()
                    val inner = readGroupOrSingleToken(consumeBrace = true)
                    appendRawTextPreservingSpacing(inner)
                }
                cmd == "bar" || cmd == "overline" -> {
                    skipWhitespace()
                    val inner = readGroupOrSingleToken(consumeBrace = true)
                    appendParsedSubexpression(inner)
                    if (inner.length == 1) textBuf.append('\u0304')
                }
                cmd == "hat" -> {
                    skipWhitespace()
                    val inner = readGroupOrSingleToken(consumeBrace = true)
                    appendParsedSubexpression(inner)
                    if (inner.length == 1) textBuf.append('\u0302')
                }
                cmd == "vec" -> {
                    skipWhitespace()
                    val inner = readGroupOrSingleToken(consumeBrace = true)
                    appendParsedSubexpression(inner)
                    if (inner.length == 1) textBuf.append('\u20D7')
                }
                cmd in FUNCTION_NAMES -> {
                    val prev = lastEmittedChar()
                    if (prev != null && (prev.isLetterOrDigit() || prev == ')' || prev == ']')) {
                        ensureSingleSpace()
                    }
                    textBuf.append(cmd)
                    skipWhitespace()
                    if (pos < input.length && input[pos].isLetterOrDigit()) {
                        textBuf.append(' ')
                    }
                }
                SYMBOL_COMMANDS.containsKey(cmd) -> {
                    val sym = SYMBOL_COMMANDS.getValue(cmd)
                    if (sym in SPACED_BINARY_SYMBOLS) {
                        appendSpacedOperator(sym)
                    } else {
                        val prev = lastEmittedChar()
                        if (sym.length == 1 && sym[0].isLetter() && prev != null && prev == '/') {
                            // keep tight after /
                        }
                        textBuf.append(sym)
                        skipWhitespace()
                        if (cmd in setOf("int", "iint", "iiint", "oint", "sum", "prod") &&
                            pos < input.length && input[pos] !in charArrayOf('^', '_', '(', ' ')
                        ) {
                            textBuf.append(' ')
                        }
                    }
                }
                else -> {
                    // Fallback: emit command name without ugly backslash
                    textBuf.append(cmd)
                }
            }
        }

        private fun handleScript(isSuper: Boolean) {
            pos++ // skip '^' or '_'
            skipWhitespace()
            val arg = readGroupOrSingleToken(consumeBrace = true)
            val plain = toPlainMath(arg).trim()
            if (plain.isEmpty()) return

            flushBuffer()
            out.add(
                InlineSpan(
                    text = plain,
                    isBold = isBold,
                    isMath = true,
                    script = if (isSuper) ScriptStyle.SUPERSCRIPT else ScriptStyle.SUBSCRIPT
                )
            )
            skipWhitespace()
            if (pos < input.length && (input[pos].isLetterOrDigit() || input[pos] == '\\')) {
                val nextLooksLikeOperatorCmd = if (input[pos] == '\\') {
                    val rest = input.substring(pos + 1).takeWhile { it.isLetter() }
                    rest in FUNCTION_NAMES
                } else {
                    false
                }
                if (nextLooksLikeOperatorCmd) {
                    textBuf.append(' ')
                }
            }
        }

        private fun emitFraction(numRaw: String, denRaw: String) {
            val numSpans = formatLatexToSpans(numRaw, isBold)
            val denSpans = formatLatexToSpans(denRaw, isBold)
            val numPlain = numSpans.joinToString("") { it.text }.trim()
            val denPlain = denSpans.joinToString("") { it.text }.trim()

            val numNeedsParens = needsFractionParens(numPlain)
            val denNeedsParens = needsFractionParens(denPlain)

            val prev = lastEmittedChar()
            if (prev != null && (prev.isLetterOrDigit() || prev == ')')) {
                ensureSingleSpace()
            }

            if (numNeedsParens) textBuf.append('(')
            flushBuffer()
            out.addAll(numSpans)
            if (numNeedsParens) textBuf.append(')')

            textBuf.append('/')

            if (denNeedsParens) textBuf.append('(')
            flushBuffer()
            out.addAll(denSpans)
            if (denNeedsParens) textBuf.append(')')

            skipWhitespace()
            if (pos < input.length) {
                val upcoming = input[pos]
                if (upcoming.isLetterOrDigit() || upcoming == '(' || upcoming == '[' || upcoming == '\\') {
                    textBuf.append(' ')
                }
            }
        }

        private fun appendParsedSubexpression(expr: String) {
            val nestedSpans = formatLatexToSpans(expr, isBold)
            if (nestedSpans.isEmpty()) return
            flushBuffer()
            out.addAll(nestedSpans)
        }

        private fun appendRawTextPreservingSpacing(raw: String) {
            val prev = lastEmittedChar()
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return
            if (prev != null && (prev.isLetterOrDigit() && trimmed[0].isLetterOrDigit())) {
                textBuf.append(' ')
            }
            textBuf.append(trimmed)
        }

        private fun appendSpacedOperator(op: String) {
            val prev = lastEmittedChar()
            if (prev != null && prev != ' ' && prev != '(' && prev != '[' && prev != '{') {
                textBuf.append(' ')
            }
            textBuf.append(op)
            textBuf.append(' ')
            skipWhitespace()
        }

        private fun ensureSingleSpace() {
            val prev = lastEmittedChar()
            if (prev != null && prev != ' ' && prev != '(' && prev != '[' && prev != '{') {
                textBuf.append(' ')
            }
        }

        private fun trimTrailingSpaces() {
            while (textBuf.isNotEmpty() && textBuf[textBuf.length - 1] == ' ') {
                textBuf.setLength(textBuf.length - 1)
            }
        }

        private fun isUnaryContext(): Boolean {
            val prev = lastEmittedNonSpaceChar()
            return prev == null || prev in charArrayOf('(', '[', '{', '=', '+', '-', '×', '÷', ',', ';', ':', '≈', '≤', '≥', '≠', '→')
        }

        private fun lastEmittedChar(): Char? {
            if (textBuf.isNotEmpty()) return textBuf[textBuf.length - 1]
            return out.lastOrNull()?.text?.lastOrNull()
        }

        private fun lastEmittedNonSpaceChar(): Char? {
            for (idx in textBuf.length - 1 downTo 0) {
                if (textBuf[idx] != ' ') return textBuf[idx]
            }
            for (span in out.asReversed()) {
                val t = span.text.trimEnd()
                if (t.isNotEmpty()) return t.last()
            }
            return null
        }

        private fun flushBuffer() {
            if (textBuf.isNotEmpty()) {
                out.add(InlineSpan(text = textBuf.toString(), isBold = isBold, isMath = true))
                textBuf.setLength(0)
            }
        }

        private fun skipWhitespace() {
            while (pos < input.length && input[pos].isWhitespace()) {
                pos++
            }
        }

        private fun readGroupOrSingleToken(consumeBrace: Boolean): String {
            if (pos >= input.length) return ""
            if (input[pos] == '{') {
                var depth = 0
                val start = if (consumeBrace) pos + 1 else pos
                while (pos < input.length) {
                    when (input[pos]) {
                        '{' -> depth++
                        '}' -> {
                            depth--
                            if (depth == 0) {
                                val end = if (consumeBrace) pos else pos + 1
                                pos++
                                return input.substring(start, end)
                            }
                        }
                    }
                    pos++
                }
                return input.substring(start)
            }
            if (input[pos] == '\\') {
                val start = pos
                pos++
                while (pos < input.length && input[pos].isLetter()) pos++
                return input.substring(start, pos)
            }
            return input[pos++].toString()
        }

        private fun readBracketGroup(): String {
            if (pos >= input.length || input[pos] != '[') return ""
            pos++ // skip '['
            val start = pos
            var depth = 1
            while (pos < input.length && depth > 0) {
                if (input[pos] == '[') depth++
                else if (input[pos] == ']') {
                    depth--
                    if (depth == 0) {
                        val content = input.substring(start, pos)
                        pos++
                        return content
                    }
                }
                pos++
            }
            return input.substring(start)
        }
    }

    private fun needsFractionParens(text: String): Boolean {
        if (text.isEmpty()) return false
        var depth = 0
        for (idx in text.indices) {
            val ch = text[idx]
            when (ch) {
                '(', '[', '{' -> depth++
                ')', ']', '}' -> depth = (depth - 1).coerceAtLeast(0)
                '+', '=', ' ', '×', '÷', '±' -> if (depth == 0) return true
                '-' -> if (depth == 0 && idx > 0) return true
            }
        }
        return false
    }

    private fun toPlainMath(rawExpr: String): String {
        val spans = formatLatexToSpans(rawExpr, isBold = false)
        return formatSpansToReadablePlainText(spans)
    }

    private fun mergeAdjacentMathSpans(spans: List<InlineSpan>): List<InlineSpan> {
        if (spans.isEmpty()) return emptyList()
        val merged = mutableListOf<InlineSpan>()
        for (span in spans) {
            if (span.text.isEmpty()) continue
            val prev = merged.lastOrNull()
            if (prev != null &&
                prev.isBold == span.isBold &&
                prev.isCode == span.isCode &&
                prev.isMath == span.isMath &&
                prev.script == span.script
            ) {
                merged[merged.lastIndex] = prev.copy(text = prev.text + span.text)
            } else {
                merged.add(span)
            }
        }
        return merged
    }
}
