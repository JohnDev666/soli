package app.soli.android.data

/**
 * Comparação de versões semântica (SemVer) — base do sistema de compatibilidade.
 *
 * Importante: a comparação é NUMÉRICA. "0.10.0" é maior que "0.9.0",
 * nunca compare versões como texto. Funções puras (sem Android) para
 * poderem ser testadas em unit test comuns.
 */

/** Nível de atualização decidido a partir do manifesto/servidor. */
enum class UpdateLevel {
    /** Nada a fazer: versão instalada >= versão mais recente. */
    UP_TO_DATE,

    /** Há novidades, mas nada urgente (instalada >= recomendada). Não bloqueia. */
    OPTIONAL,

    /** Melhorias importantes (instalada < recomendada, mas >= mínima). Não bloqueia. */
    RECOMMENDED,

    /** Incompatível (instalada < mínima). Bloqueia o uso até atualizar. */
    MANDATORY,
}

/** Endereço público do manifesto central (hospedado no repositório GitHub). */
const val MANIFEST_URL = "https://raw.githubusercontent.com/JohnDev666/soli/main/manifest.json"

object Version {
    private val STRICT = Regex("""^\d+(\.\d+){0,2}$""")

    /** Converte "0.10.2-rc1" em [major, minor, patch]; null se inválida. */
    fun parse(raw: String?): IntArray? {
        if (raw == null) return null
        val base = raw.trim().substringBefore('+').substringBefore('-')
        if (!STRICT.matches(base)) return null
        val parts = base.split('.').map { it.toInt() }
        return intArrayOf(
            parts.getOrElse(0) { 0 },
            parts.getOrElse(1) { 0 },
            parts.getOrElse(2) { 0 },
        )
    }

    /**
     * Compara duas versões: negativo se a < b, 0 se iguais, positivo se a > b.
     * Versão inválida perde de versão válida (inválida == inválida).
     * Ex.: compare("0.9.0", "0.10.0") < 0.
     */
    fun compare(a: String?, b: String?): Int {
        val va = parse(a)
        val vb = parse(b)
        if (va == null && vb == null) return 0
        if (va == null) return -1
        if (vb == null) return 1
        for (i in 0..2) {
            if (va[i] != vb[i]) return va[i] - vb[i]
        }
        return 0
    }

    fun isBelow(a: String?, b: String?): Boolean = compare(a, b) < 0

    /**
     * Classifica a versão instalada diante das regras do manifesto:
     *
     * - abaixo de [minimum] → MANDATORY;
     * - abaixo de [recommended] → RECOMMENDED (padrão: recommended ausente = latest);
     * - abaixo de [latest] → OPTIONAL;
     * - caso contrário → UP_TO_DATE.
     *
     * Regras de segurança: mínimo inválido/nulo é ignorado (fallback aberto,
     * nunca classifique como incompatível por falta de informação) e a
     * comparacão é numérica (0.10.0 > 0.9.0).
     */
    fun resolveUpdateLevel(
        installed: String?,
        latest: String?,
        recommended: String?,
        minimum: String?,
    ): UpdateLevel {
        if (parse(minimum) != null && (installed == null || isBelow(installed, minimum))) {
            return UpdateLevel.MANDATORY
        }
        if (parse(latest) == null || !isBelow(installed, latest)) return UpdateLevel.UP_TO_DATE
        val recommended = if (parse(recommended) != null) recommended else latest
        return if (isBelow(installed, recommended)) UpdateLevel.RECOMMENDED else UpdateLevel.OPTIONAL
    }
}
