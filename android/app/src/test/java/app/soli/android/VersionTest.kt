package app.soli.android

import app.soli.android.data.UpdateLevel
import app.soli.android.data.Version
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Testes do sistema de compatibilidade de versões (SemVer + níveis de atualização).
 * São exatamente os cenários exigidos: cliente no mínimo, abaixo do mínimo,
 * na mais recente, opcional, recomendada e obrigatória — além da comparação
 * 0.9.0 x 0.10.0 (nunca texto!).
 */
class VersionTest {

    // ------------------------------ comparação ------------------------------

    @Test
    fun `0_10_0 e maior que 0_9_0`() {
        assertTrue(Version.compare("0.10.0", "0.9.0") > 0)
        assertTrue(Version.compare("0.9.0", "0.10.0") < 0)
        assertTrue(Version.isBelow("0.9.0", "0.10.0"))
    }

    @Test
    fun `versoes iguais em formatos diferentes`() {
        assertEquals(0, Version.compare("0.5.0", "0.5.0"))
        assertEquals(0, Version.compare("0.5.0", "0.5"))
        assertEquals(0, Version.compare("0.8.0-rc1", "0.8.0"))
    }

    @Test
    fun `ordens basicas`() {
        assertTrue(Version.compare("0.5.0", "0.7.0") < 0)
        assertTrue(Version.compare("0.10.1", "0.10.0") > 0)
        assertTrue(Version.compare("1.0.0", "0.99.99") > 0)
        assertTrue(Version.compare("0.5.0", "0.4.9") > 0)
    }

    @Test
    fun `versao invalida perde de valida e empata com invalida`() {
        assertTrue(Version.compare("banana", "0.1.0") < 0)
        assertTrue(Version.compare("0.1.0", "banana") > 0)
        assertEquals(0, Version.compare("banana", "outra"))
        assertNull(Version.parse("v1.2.3"))
        assertNull(Version.parse("1.2.3.4.5"))
        assertNull(Version.parse(null))
    }

    // --------------------------- níveis de atualização ------------------------

    private val latest = "0.8.0"
    private val recommended = "0.8.0"
    private val minimum = "0.5.0"

    @Test
    fun `cliente exatamente na versao minima e aceito (recomendada, nao obrigatoria)`() {
        // A 0.5.0 é mais lenta que a 0.8.0, mas funciona: ninguém é obrigado a atualizar.
        assertEquals(
            UpdateLevel.RECOMMENDED,
            Version.resolveUpdateLevel("0.5.0", latest, recommended, minimum),
        )
    }

    @Test
    fun `cliente abaixo do minimo e obrigado a atualizar`() {
        assertEquals(
            UpdateLevel.MANDATORY,
            Version.resolveUpdateLevel("0.4.9", latest, recommended, minimum),
        )
    }

    @Test
    fun `cliente na versao mais recente esta atualizado`() {
        assertEquals(
            UpdateLevel.UP_TO_DATE,
            Version.resolveUpdateLevel("0.8.0", latest, recommended, minimum),
        )
    }

    @Test
    fun `cliente acima do minimo e abaixo do recomendado recebe recomendada`() {
        assertEquals(
            UpdateLevel.RECOMMENDED,
            Version.resolveUpdateLevel("0.6.1", latest, recommended, minimum),
        )
    }

    @Test
    fun `cliente acima do recomendado mas abaixo do latest recebe opcional`() {
        // Operador definiu recommended 0.7.0 e lancou 0.8.1: quem está na 0.7.x só tem novidades.
        assertEquals(
            UpdateLevel.OPTIONAL,
            Version.resolveUpdateLevel("0.7.0", "0.8.1", "0.7.0", minimum),
        )
    }

    @Test
    fun `minimo invalido ou ausente nunca classifica como incompativel (fallback aberto)`() {
        assertEquals(UpdateLevel.RECOMMENDED, Version.resolveUpdateLevel("0.2.0", latest, recommended, null))
        assertEquals(UpdateLevel.RECOMMENDED, Version.resolveUpdateLevel("0.2.0", latest, recommended, "banana"))
    }

    @Test
    fun `recomendada ausente assume latest`() {
        assertEquals(
            UpdateLevel.RECOMMENDED,
            Version.resolveUpdateLevel("0.6.0", latest, null, minimum),
        )
    }

    @Test
    fun `sem latest nao ha atualizacao`() {
        assertEquals(UpdateLevel.UP_TO_DATE, Version.resolveUpdateLevel("0.1.0", null, null, null))
    }

    @Test
    fun `semver numerico tambem vale no gate`() {
        // latest 0.10.0, recommended 0.9.9, mínimo 0.9.0:
        // quem está na 0.9.9 só tem novidade (opcional), na 0.9.5 recebe recomendada,
        // e 0.8.9 está abaixo do mínimo (obrigatória).
        assertEquals(UpdateLevel.OPTIONAL, Version.resolveUpdateLevel("0.9.9", "0.10.0", "0.9.9", "0.9.0"))
        assertEquals(UpdateLevel.RECOMMENDED, Version.resolveUpdateLevel("0.9.5", "0.10.0", "0.9.9", "0.9.0"))
        assertEquals(UpdateLevel.MANDATORY, Version.resolveUpdateLevel("0.8.9", "0.10.0", "0.9.9", "0.9.0"))
    }
}
