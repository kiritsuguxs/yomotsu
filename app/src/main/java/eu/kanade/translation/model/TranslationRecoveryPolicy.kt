package eu.kanade.translation.model

import kotlin.math.abs

/** Final automatic-translation gate; rejected blocks remain manual candidates. */
internal object TranslationRecoveryPolicy {

    private val watermarkRegex = Regex(
        pattern = """(?i)\b(rtmth|scanlations?|(?:realm|flame|asura|void|reaper|luminous|leviatans?|reset|drake|immortal)\s*[-_]?\s*scans?|discord(?:\.gg)?/[a-z0-9_]+|www\.\S+\.(?:com|net|org|io|me|gg)|https?://\S+)\b""",
    )

    private val urlPattern = Regex(
        """(?i)\b(https?://|www\.|discord\.gg/|[a-z0-9_-]+\.(com|net|org|xyz|io|to|me|gg|tv|site|online|top))\b""",
    )

    private val creditRoleLineRegex = Regex(
        pattern = """(?iu)^\s*(?:story(?:\s+by)?|story\s*(?:&|and)\s*art|art(?:ist)?(?:\s+by)?|illustration(?:s)?|illustrator|written\s+by|drawn\s+by|script|author|writer|creator|original\s+work|translator|translation(?:\s+by)?|editor|cleaner(?:\s*(?:&|and|/)\s*typesetter)?|typesetter|proofreader|letterer|redrawer|colorist|quality\s*(?:checker|check|control)|credits?(?:\s+team)?|hist[oó]ria|roteiro|arte|artista|ilustra[cç][aã]o|desenho|desenhado\s+por|escrito\s+por|tradutor(?:a)?|tradu[cç][aã]o|editor(?:a)?|revisor(?:a)?|revis[aã]o|limpeza|equipe\s+de\s+limpeza|verificador(?:a)?\s+de\s+qualidade|autor(?:a)?|criador(?:a)?|obra\s+original|cr[eé]ditos?(?:\s+da\s+equipe)?|글|그림|원작|작가|번역|식자|각색|작화|原作|作画|著者|翻訳|編集)\s*[:：]\s*.+$""",
    )
    private val koreanCreditLineRegex = Regex(
        pattern = """(?iu)^\s*(?:글|그림)\s+[\p{L}\p{N}·._/-]{2,}\s*$""",
    )
    private val creditRoleLabels = listOf(
        "quality checker", "quality control", "quality check", "proofreader", "typesetter",
        "letterer", "cleaner", "redrawer", "redesigner", "colorist", "translator", "translation by",
        "editor", "author", "writer", "artist", "story", "art",
        "tradutor", "tradutora", "tradução", "editor", "editora", "revisor", "revisora",
        "limpeza", "redesenhista", "colorista", "roteiro", "história", "arte", "autor", "autora",
        "verificador de qualidade", "controle de qualidade",
        "번역", "식자", "편집", "각색", "작화", "글", "그림",
        "原作", "作画", "著者", "翻訳", "編集",
    ).distinct()

    private val staffCreditHeaders = setOf(
        "staff credits", "staff credit", "team credits", "team credit", "credits team",
        "staffcredits", "teamcredits",
    )

    private fun normalizeMetadataLine(value: String): String = value.lowercase()
        .replace('’', '\'')
        .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
        .replace(Regex("""\s+"""), " ")
        .trim()

    private fun isCreditRoleRow(normalizedLine: String): Boolean {
        if (normalizedLine.isBlank() || normalizedLine.length > 120) return false
        return creditRoleLabels.any { role ->
            normalizedLine == role ||
                normalizedLine.startsWith("$role ") ||
                normalizedLine.contains(" $role ")
        }
    }

    private fun isCreditHeader(normalizedLines: List<String>): Boolean {
        return normalizedLines.any { line ->
            staffCreditHeaders.any { header -> line == header || line.startsWith("$header ") }
        } ||
            (normalizedLines.any { it == "staff" } && normalizedLines.any { it == "credits" }) ||
            (normalizedLines.any { it == "team" } && normalizedLines.any { it == "credits" })
    }

    fun isCreditsPage(texts: List<String>): Boolean {
        val normalizedLines = texts.map(::normalizeMetadataLine).filter { it.isNotBlank() }
        if (normalizedLines.isEmpty()) return false
        val matchedRoles = creditRoleLabels.filter { role ->
            normalizedLines.any { line ->
                line.length <= 512 &&
                    (line == role || line.startsWith("$role ") || line.contains(" $role "))
            }
        }.toSet()
        return (isCreditHeader(normalizedLines) && matchedRoles.size >= 2) ||
            matchedRoles.size >= 4
    }

    private val promotionalPhrases = setOf(
        "thank you for reading",
        "thanks for reading",
        "thank you for your support",
        "thanks for your support",
        "your support means the world",
        "your support keeps us going",
        "your support keeps us alive",
        "check out our other works",
        "check out our other series",
        "check out our other projects",
        "read our other works",
        "please support the team",
        "support us on ko fi",
        "ko fi",
        "our links discord",
        "our discord links",
        "links discord",
        "links discordia",
        "nossos links discord",
        "nossos links discordia",
        "obrigado por ler",
        "obrigada por ler",
        "obrigado por acompanhar",
        "obrigada por acompanhar",
        "obrigado pelo apoio",
        "obrigada pelo apoio",
        "seu apoio significa o mundo",
        "seu apoio nos mantem",
        "seu apoio nos mantém",
        "confira nossos outros trabalhos",
        "confira nossas outras obras",
        "confira outras obras",
        "confira nossos outros projetos",
        "nota do tradutor",
        "notas do tradutor",
        "nota de tl",
        "notas de tl",
        "읽어주셔서 감사합니다",
        "읽어 주셔서 감사합니다",
        "후원해 주셔서 감사합니다",
        "谢谢阅读",
        "感谢阅读",
        "感谢支持",
        "読んでくれてありがとう",
        "読んでいただきありがとうございます",
    )

    private val scanlatorKeywords = listOf(
        "translated by",
        "translated and edited",
        "proofreader",
        "typesetter",
        "cleaner & typesetter",
        "cleaner and typesetter",
        "cleaner / typesetter",
        "raw provider",
        "scanlation",
        "scanlations",
        "read first on",
        "read first at",
        "join our discord",
        "discord server",
        "to be continued",
        "end of chapter",
        "next chapter",
        "all rights reserved",
        "do not repost",
        "support the author",
        "support the creator",
        "author's note",
        "authors note",
        "credits da equipe",
        "créditos da equipe",
        "quality checker",
        "quality control",
        "verificador de qualidade",
    )

    fun isWatermarkOrCredit(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        if (trimmed.equals("rtmth", ignoreCase = true) || trimmed.contains("rtmth", ignoreCase = true)) return true
        if (watermarkRegex.containsMatchIn(trimmed) || urlPattern.containsMatchIn(trimmed)) return true
        val lines = trimmed.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        if (lines.isNotEmpty() && lines.all { creditRoleLineRegex.matches(it) || koreanCreditLineRegex.matches(it) }) return true
        if (lines.size == 1 && lines.single().lowercase() in setOf("credits", "créditos", "creditos")) return true
        val lower = trimmed.lowercase()
        if (scanlatorKeywords.any { lower.contains(it) }) return true
        return false
    }

    fun isPromotionalMetadata(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        val lines = trimmed.lineSequence().map(::normalizeMetadataLine).filter { it.isNotEmpty() }.toList()
        if (isCreditHeader(lines) && lines.any(::isCreditRoleRow)) return true
        if (lines.size == 1 && (isCreditHeader(lines) || isCreditRoleRow(lines.single()))) return true
        if (lines.isNotEmpty() && lines.all {
            it in staffCreditHeaders || isCreditRoleRow(it) || koreanCreditLineRegex.matches(it)
        }) return true

        val normalized = normalizeMetadataLine(trimmed)
        return promotionalPhrases.any { phrase -> normalized.contains(normalizeMetadataLine(phrase)) }
    }

    fun shouldIgnoreAutomaticTranslationText(text: String, ignorePromotionalMetadata: Boolean): Boolean {
        return isWatermarkOrCredit(text) ||
            (ignorePromotionalMetadata && isPromotionalMetadata(text))
    }

    fun isTranslatable(block: TranslationBlock): Boolean {
        if (isWatermarkOrCredit(block.text)) return false
        val layout = block.layoutRegion ?: block.defaultLayoutRegion()
        val widthToHeight = layout.width / layout.height.coerceAtLeast(1f)
        val compact = block.text.filterNot(Char::isWhitespace)
        val letters = compact.count(Char::isLetter)
        val words = block.text.lowercase().split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() }

        if (words.isEmpty() || words.all { it in soundEffects } ||
            words.any { word -> word.length >= 4 && word.toSet().size <= 2 }
        ) {
            return false
        }

        if (widthToHeight >= 0.38f) {
            if (block.balloonDetected) {
                return letters >= 2
            }
            if (block.backgroundColor != null) {
                return letters >= 4 || words.size >= 2
            }
            return letters >= 2
        }
        return hasStrongNarrowDialogueEvidence(block, layout)
    }

    private fun hasStrongNarrowDialogueEvidence(block: TranslationBlock, layout: TranslationRegion): Boolean {
        if (isWatermarkOrCredit(block.text)) return false
        val compact = block.text.filterNot(Char::isWhitespace)
        val letters = compact.count(Char::isLetter)
        val words = block.text.lowercase().split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() }
        if (letters < 3 || words.isEmpty()) return false
        if (words.all { it in soundEffects } || words.any { word -> word.length >= 4 && word.toSet().size <= 2 }) {
            return false
        }
        if (!block.balloonDetected || block.backgroundColor == null ||
            block.geometryVersion < CURRENT_TRANSLATION_GEOMETRY_VERSION ||
            !block.angle.isFinite() || abs(block.angle) > 12f ||
            !block.width.isFinite() || !block.height.isFinite() || block.width <= 0f || block.height <= 0f ||
            layout.width / layout.height !in 0.25f..0.38f
        ) return false
        val cleanup = block.cleanupRegion ?: return false
        val source = block.sourceRegion()
        // Containment alone accepts giant boxes; IoU also demands a close glyph eraser.
        if (source.overlapFraction(layout) < 0.98f || source.overlapFraction(cleanup) < 0.98f ||
            cleanup.overlapFraction(layout) < 0.98f || source.intersectionOverUnion(cleanup) < 0.55f
        ) return false

        val lines = block.text.lineSequence().filter { it.isNotBlank() }.toList()
        if (lines.isEmpty()) return false
        val lineHeight = block.height / lines.size
        if (!block.symHeight.isFinite() || block.symHeight !in lineHeight * 0.4f..lineHeight * 1.4f ||
            !block.symWidth.isFinite() || block.symWidth <= 0f || block.symWidth > block.width * 0.6f
        ) return false

        return true
    }

    private val soundEffects = setOf(
        "bam", "bang", "boom", "crash", "thud", "thump", "rumble", "whoosh", "swish", "crack",
        "smash", "pow", "bzzz", "buzz", "clang", "clank", "splash", "tap", "ha", "ah",
        "burrak", "burr", "wham", "gasp", "pant", "snort", "sigh",
    )
}
