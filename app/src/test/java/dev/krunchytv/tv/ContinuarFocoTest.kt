package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.isFocused
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.Continuar
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.SecaoFileira
import dev.krunchytv.tv.ui.TelaComFileiras
import dev.krunchytv.tv.ui.TelaInicio
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Regressão 0.9.8: foco do Continuar (pílula e seleção falsa). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class ContinuarFocoTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private fun repoFalso(): RepositorioFalso {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }
    }

    private fun repoComContinuarLongo(n: Int): Pair<Repositorio, List<Continuar>> {
        val base = repoFalso()
        val modelo = runBlocking { base.continuar() }
        val longos = (0 until n).map { i ->
            val c = modelo[i % modelo.size]
            Continuar(c.anime.copy(id = "v$i"), c.episodio.copy(id = "ve$i"))
        }
        return object : Repositorio by base {
            override suspend fun continuar(): List<Continuar> = longos
        } to longos
    }

    private fun comporInicio(repo: Repositorio, primeiroTag: String) {
        regra.setContent {
            KrunchyTVTheme {
                TelaInicio(
                    repositorio = repo,
                    abaAtiva = Aba.Inicio,
                    aoEscolherAba = {},
                    aoAbrirAnime = {},
                    aoAbrirGenero = {},
                    aoAbrirPlayer = { _, _ -> },
                )
            }
        }
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 8_000) {
            regra.onAllNodesWithTag(primeiroTag).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun pressionar(tecla: Key, vezes: Int = 1) {
        repeat(vezes) {
            regra.onRoot().performKeyInput { pressKey(tecla) }
            regra.waitForIdle()
        }
    }

    private fun estaFocado(tag: String): Boolean {
        val nos = regra.onAllNodesWithTag(tag).fetchSemanticsNodes()
        return nos.any { no -> no.config.any { it.key.name == "Focused" && it.value == true } }
    }

    private fun esperarFocado(tag: String, timeoutMs: Long = 8_000) {
        regra.waitUntil(timeoutMillis = timeoutMs) { estaFocado(tag) }
        regra.waitForIdle()
    }

    private fun tagFocada(): String? =
        regra.onAllNodes(isFocused()).fetchSemanticsNodes().firstOrNull()?.config?.let { c ->
            if (SemanticsProperties.TestTag in c) c[SemanticsProperties.TestTag] else "(sem tag)"
        }

    private fun tagsFocadas(): List<String> =
        regra.onAllNodes(isFocused()).fetchSemanticsNodes().mapNotNull { n ->
            if (SemanticsProperties.TestTag in n.config) n.config[SemanticsProperties.TestTag] else null
        }

    private fun avançar(ms: Long) {
        regra.mainClock.advanceTimeBy(ms)
        regra.waitForIdle()
    }

    // ---------------------------------------------------------------- (a) pílula Início, Baixo não seleciona Continuar

    @Test
    fun pilulaInicio_okNaAbaAtivaDepoisBaixoSelecionaContinuar() {
        val (repo, itens) = repoComContinuarLongo(8)
        comporInicio(repo, "c:${itens.first().anime.id}")
        esperarFocado("destaque:principal")
        // Vai até o fim da fileira Continuar (último cartão), depois sobe até a pílula.
        regra.descerAteFocar("c:${itens.first().anime.id}")
        pressionar(Key.DirectionRight, itens.size - 1)
        val ultimo = "c:${itens.last().anime.id}"
        esperarFocado(ultimo)
        pressionar(Key.DirectionUp)
        esperarFocado("destaque:principal")
        pressionar(Key.DirectionUp)
        esperarFocado("menu:pilula")
        // OK na pílula abre o menu (foco na aba Início); OK de novo na aba ativa volta ao topo.
        pressionar(Key.DirectionCenter)
        esperarFocado("menu:${Aba.Inicio.name}")
        pressionar(Key.DirectionCenter)
        avançar(1_200)
        // Agora Baixo, da pílula/Início, tem que selecionar um cartão do Continuar assistindo.
        pressionar(Key.DirectionDown)
        avançar(1_200)
        assertTrue(
            "Baixo depois da pílula Início devia focar um cartão do Continuar; foco real em ${tagsFocadas()}",
            tagsFocadas().any { it.startsWith("c:") },
        )
    }

    @Test
    fun menuInicio_voltarDepoisOkNaAbaAtivaDepoisBaixoSelecionaContinuar() {
        val (repo, itens) = repoComContinuarLongo(8)
        comporInicio(repo, "c:${itens.first().anime.id}")
        esperarFocado("destaque:principal")
        regra.descerAteFocar("c:${itens.first().anime.id}")
        pressionar(Key.DirectionRight, itens.size - 1)
        esperarFocado("c:${itens.last().anime.id}")
        // Voltar no conteúdo abre o menu; OK na aba Início já ativa volta ao topo.
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()
        esperarFocado("menu:${Aba.Inicio.name}")
        pressionar(Key.DirectionCenter)
        avançar(1_200)
        pressionar(Key.DirectionDown)
        avançar(1_200)
        assertTrue(
            "Baixo depois de voltar ao topo pela aba Início devia focar o Continuar; foco real em ${tagsFocadas()}",
            tagsFocadas().any { it.startsWith("c:") },
        )
    }

    @Test
    fun pilula_naoPerdeFocoQuandoAListaRecarrega() {
        val (repo, itens) = repoComContinuarLongo(8)
        val lista1 = itens
        var secoes by mutableStateOf(listOf<SecaoFileira>(SecaoFileira.Continuar(lista1)))
        regra.setContent {
            KrunchyTVTheme {
                TelaComFileiras(
                    ativa = true,
                    abaAtiva = Aba.Inicio,
                    aoEscolherAba = {},
                    carregando = false,
                    erro = null,
                    aoTentar = {},
                    secoes = secoes,
                    nomesGeneros = emptyMap(),
                    mensagemVazia = "",
                    aoAbrirAnime = {},
                    aoAbrirGenero = {},
                    aoAbrirPlayer = { _, _ -> },
                )
            }
        }
        regra.waitForIdle()
        val primeiro = "c:${itens.first().anime.id}"
        esperarFocado(primeiro)
        pressionar(Key.DirectionRight, 2)
        pressionar(Key.DirectionUp)
        esperarFocado("menu:pilula")
        // Recarga da lista (ex.: volta do player e os dados chegam atualizados).
        regra.runOnIdle {
            secoes = listOf<SecaoFileira>(
                SecaoFileira.Continuar(lista1.map { it.copy(episodio = it.episodio.copy(progressoSeg = it.episodio.progressoSeg + 1)) }),
            )
        }
        regra.waitForIdle()
        avançar(600)
        assertTrue(
            "A recarga roubou o foco da pílula; foco real em ${tagsFocadas()}",
            estaFocado("menu:pilula"),
        )
    }

    // ---------------------------------------------------------------- (b) fim da fileira, descer e subir

    @Test
    fun teclasRapidas_ateOFimDescerESubirMantemFocoRealNoUltimo() {
        val (repo, itens) = repoComContinuarLongo(8)
        comporInicio(repo, "c:${itens.first().anime.id}")
        esperarFocado("destaque:principal")
        regra.descerAteFocar("c:${itens.first().anime.id}")
        val ultimo = "c:${itens.last().anime.id}"
        // Sete Direitas sem esperar a animação entre elas (controle remoto repetindo).
        regra.onRoot().performKeyInput {
            repeat(itens.size - 1) {
                pressKey(Key.DirectionRight)
            }
        }
        regra.waitForIdle()
        avançar(1_200)
        // Se o foco chegou ao último, desce e sobe rápido; senão ainda registra onde parou.
        println("RAPIDO foco depois das direitas: ${tagsFocadas()}")
        assertTrue("As Direitas rápidas deviam focar o último cartão ($ultimo); foco em ${tagsFocadas()}", estaFocado(ultimo))

        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.mainClock.advanceTimeBy(120)
        regra.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        regra.waitForIdle()
        avançar(1_500)
        assertTrue(
            "Subir depois de descer do fim devia devolver foco real ao último cartão; foco em ${tagsFocadas()}",
            estaFocado(ultimo) && tagsFocadas().size == 1,
        )
    }

    @Test
    fun continuar_cartaoComMesmoAnimeDuasVezesTemFocoUnico() {
        val base = repoFalso()
        val modelo = runBlocking { base.continuar() }.first()
        val duplicado = listOf(
            Continuar(modelo.anime.copy(id = "a"), modelo.episodio.copy(id = "e1")),
            Continuar(modelo.anime.copy(id = "a"), modelo.episodio.copy(id = "e2")),
            Continuar(modelo.anime.copy(id = "b"), modelo.episodio.copy(id = "e3")),
        )
        val repo = object : Repositorio by base {
            override suspend fun continuar(): List<Continuar> = duplicado
        }
        comporInicio(repo, "c:a")
        esperarFocado("destaque:principal")
        // Um único Baixo do destaque para a fileira Continuar.
        pressionar(Key.DirectionDown)
        avançar(1_200)
        val focados = tagsFocadas()
        println("DUPLICADO foco depois de Baixo: $focados")
        assertTrue("Um único foco real com chave repetida; foco em $focados", focados.size == 1)
        assertTrue("O foco fica num cartão do Continuar; foco em $focados", focados.single().startsWith("c:"))
        pressionar(Key.DirectionRight)
        avançar(800)
        val depois = tagsFocadas()
        println("DUPLICADO depois de Direita: $depois")
        assertTrue("Direita do primeiro cartão vai ao próximo (c:b); foco em $depois", depois == listOf("c:b"))
    }

    @Test
    fun continuar_quatroCartoesUltimoParcialDescerESubir() {
        descerESubirNoUltimo(4)
    }

    @Test
    fun continuar_cincoCartoesUltimoParcialDescerESubir() {
        descerESubirNoUltimo(5)
    }

    @Test
    fun continuar_seisCartoesUltimoDescerESubir() {
        descerESubirNoUltimo(6)
    }

    @Test
    fun continuar_seteCartoesUltimoDescerESubir() {
        descerESubirNoUltimo(7)
    }

    private fun descerESubirNoUltimo(n: Int) {
        val (repo, itens) = repoComContinuarLongo(n)
        comporInicio(repo, "c:${itens.first().anime.id}")
        esperarFocado("destaque:principal")
        regra.descerAteFocar("c:${itens.first().anime.id}")
        val ultimo = "c:${itens.last().anime.id}"
        pressionar(Key.DirectionRight, n - 1)
        esperarFocado(ultimo)
        println("N=$n foco no ultimo: ${tagsFocadas()}")
        pressionar(Key.DirectionDown)
        avançar(900)
        println("N=$n foco depois de Baixo: ${tagsFocadas()}")
        pressionar(Key.DirectionUp)
        avançar(1_200)
        println("N=$n foco depois de Cima: ${tagsFocadas()}")
        assertTrue(
            "N=$n: Cima devia devolver um único foco real ao último cartão $ultimo; foco em ${tagsFocadas()}",
            tagsFocadas() == listOf(ultimo),
        )
    }

    @Test
    fun descerESubirComAnimacaoEmCurso() {
        regra.mainClock.autoAdvance = false
        val (repo, itens) = repoComContinuarLongo(8)
        regra.setContent {
            KrunchyTVTheme {
                TelaInicio(
                    repositorio = repo,
                    abaAtiva = Aba.Inicio,
                    aoEscolherAba = {},
                    aoAbrirAnime = {},
                    aoAbrirGenero = {},
                    aoAbrirPlayer = { _, _ -> },
                )
            }
        }
        // Bombeia quadros até abrir no destaque.
        "c:v0".let { primeiro ->
            var passos = 0
            while (!estaFocado("destaque:principal") && passos < 120) {
                regra.mainClock.advanceTimeBy(50)
                regra.waitForIdle()
                passos++
            }
            assertTrue("não chegou ao destaque", estaFocado("destaque:principal"))
        }
        fun tecla(k: Key) {
            regra.onRoot().performKeyInput { pressKey(k) }
            regra.waitForIdle()
        }
        fun quadros(n: Int) {
            repeat(n) {
                regra.mainClock.advanceTimeByFrame()
                regra.waitForIdle()
            }
        }
        tecla(Key.DirectionDown)
        quadros(40)
        val primeiro = "c:${itens.first().anime.id}"
        assertTrue("Baixo ao primeiro cartão; foco ${tagsFocadas()}", estaFocado(primeiro))
        // Direitas com 400 ms de intervalo (rolagem de 400 ms termina entre elas).
        repeat(itens.size - 1) {
            tecla(Key.DirectionRight)
            quadros(30)
        }
        val ultimo = "c:${itens.last().anime.id}"
        assertTrue("Direitas ao último cartão; foco ${tagsFocadas()}", estaFocado(ultimo))
        // Para cada atraso, volta ao último, desce e sobe durante a animação de 650 ms.
        for (atrasoQuadros in listOf(1, 3, 6, 10, 16, 24, 32)) {
            regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
            regra.waitForIdle()
            quadros(atrasoQuadros)
            regra.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
            regra.waitForIdle()
            quadros(80)
            println("ATRASO=$atrasoQuadros foco=${tagsFocadas()}")
            assertTrue(
                "Atraso $atrasoQuadros quadros: foco devia voltar a $ultimo; foco em ${tagsFocadas()}",
                tagsFocadas() == listOf(ultimo),
            )
        }
    }

    @Test
    fun voltarDoPlayer_continuarReordenadoFocoNoMesmoAnime() {
        val base = repoFalso()
        val modelo = runBlocking { base.continuar() }
        val longos = (0 until 8).map { i ->
            Continuar(modelo[i % modelo.size].anime.copy(id = "v$i"), modelo[i % modelo.size].episodio.copy(id = "ve$i"))
        }
        var modo by mutableStateOf(0)
        val repo = object : Repositorio by base {
            override suspend fun continuar(): List<Continuar> = when (modo) {
                0 -> longos
                1 -> listOf(longos.last()) + longos.dropLast(1) // o assistido vai para o começo
                else -> longos.dropLast(1) // o assistido saiu do Continuar
            }
        }
        var fora by mutableStateOf(false)
        regra.setContent {
            KrunchyTVTheme {
                val estado = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
                if (!fora) {
                    estado.SaveableStateProvider("inicio") {
                        TelaInicio(
                            repositorio = repo,
                            abaAtiva = Aba.Inicio,
                            aoEscolherAba = {},
                            aoAbrirAnime = {},
                            aoAbrirGenero = {},
                            aoAbrirPlayer = { _, _ -> fora = true },
                        )
                    }
                } else {
                    estado.SaveableStateProvider("outro") {
                        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.testTag("fora"))
                    }
                }
            }
        }
        regra.waitForIdle()
        esperarFocado("destaque:principal")
        regra.descerAteFocar("c:v0")
        pressionar(Key.DirectionRight, 7)
        esperarFocado("c:v7")
        // Abre o player no último cartão.
        pressionar(Key.DirectionCenter)
        regra.waitUntil(8_000) { regra.onAllNodesWithTag("fora").fetchSemanticsNodes().isNotEmpty() }
        regra.runOnIdle { modo = 1 }
        regra.runOnIdle { fora = false }
        regra.waitForIdle()
        avançar(2_000)
        println("REORDENADO foco depois de voltar: ${tagsFocadas()}")
        assertTrue("Voltou do player: foco real no mesmo anime v7; foco em ${tagsFocadas()}", tagsFocadas() == listOf("c:v7"))

        // Agora some do Continuar (episódio concluído): desce/sobe pelo vizinho.
        regra.runOnIdle { fora = true }
        regra.waitForIdle()
        regra.runOnIdle { modo = 2 }
        regra.runOnIdle { fora = false }
        regra.waitForIdle()
        avançar(2_500)
        println("REMOVIDO foco depois de voltar: ${tagsFocadas()}")
        assertTrue(
            "Sem o cartão, o foco devia ir ao vizinho do Continuar (c:v6); foco em ${tagsFocadas()}",
            tagsFocadas() == listOf("c:v6"),
        )
    }

    // ---------------------------------------------------------------- refresh real depois do cache

    private fun repoComRefresh(
        antes: List<Continuar>,
        depois: List<Continuar>,
        liberar: kotlinx.coroutines.CompletableDeferred<Unit>,
    ): Repositorio {
        val base = repoFalso()
        var chamadas = 0
        val repo = object : Repositorio by base {
            override suspend fun continuar(): List<Continuar> {
                if (++chamadas == 1) return antes
                liberar.await()
                return depois
            }
        }
        dev.krunchytv.tv.ui.CacheTelas.limpar()
        dev.krunchytv.tv.ui.CacheTelas.salvarInicio(
            repo,
            dev.krunchytv.tv.ui.CacheTelas.Inicio(
                continuar = antes,
                recomendados = runBlocking { base.recomendacoes() },
                fileiras = runBlocking { base.fileirasInicio() },
                generos = emptyList(),
                nomesGeneros = emptyMap(),
                idsMinhaLista = emptySet(),
            ),
        )
        return repo
    }

    private fun comoDepoisDeAssistir(antes: List<Continuar>, k: Int): List<Continuar> {
        val c = antes[k]
        val novo = Continuar(c.anime, c.episodio.copy(id = "novo$k", progressoSeg = c.episodio.progressoSeg + 60))
        return listOf(novo) + antes.filterIndexed { i, _ -> i != k }
    }

    /** Mesmo molde do App: a tela do Início sai da composição (abre player) e volta com o estado salvo. */
    private fun comporInicioComIdaEVolta(repo: Repositorio, primeiroTag: String): (() -> Unit) {
        var fora by mutableStateOf(false)
        regra.setContent {
            KrunchyTVTheme {
                val estado = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
                if (!fora) {
                    estado.SaveableStateProvider("inicio") {
                        TelaInicio(
                            repositorio = repo,
                            abaAtiva = Aba.Inicio,
                            aoEscolherAba = {},
                            aoAbrirAnime = {},
                            aoAbrirGenero = {},
                            aoAbrirPlayer = { _, _ -> fora = true },
                        )
                    }
                } else {
                    estado.SaveableStateProvider("outro") {
                        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.testTag("fora"))
                    }
                }
            }
        }
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 8_000) {
            regra.onAllNodesWithTag(primeiroTag).fetchSemanticsNodes().isNotEmpty()
        }
        return { fora = false }
    }

    @Test
    fun refreshDepoisDoPlayer_comFocoNaPilulaNaoRoubaOFocoEBaixoSelecionaContinuar() {
        val antes = repoComContinuarLongo(8).second
        val liberar = kotlinx.coroutines.CompletableDeferred<Unit>()
        val repo = repoComRefresh(antes, comoDepoisDeAssistir(antes, 3), liberar)
        val voltar = comporInicioComIdaEVolta(repo, "c:v0")
        regra.waitForIdle()
        esperarFocado("destaque:principal")
        regra.descerAteFocar("c:v0")
        pressionar(Key.DirectionRight, 3)
        esperarFocado("c:v3")
        // Abre o player (dispose) e volta: o cache aparece e a 2ª chamada de continuar() fica presa em liberar.
        pressionar(Key.DirectionCenter)
        regra.waitUntil(8_000) { regra.onAllNodesWithTag("fora").fetchSemanticsNodes().isNotEmpty() }
        regra.runOnIdle(voltar)
        regra.waitForIdle()
        avançar(1_200)
        esperarFocado("c:v3")
        // Sobe até a pílula com o refresh ainda pendente.
        pressionar(Key.DirectionUp)
        esperarFocado("destaque:principal")
        pressionar(Key.DirectionUp)
        esperarFocado("menu:pilula")
        // O refresh chega agora (animes reordenados, progresso novo).
        regra.runOnIdle { liberar.complete(Unit) }
        regra.waitForIdle()
        avançar(1_500)
        assertTrue(
            "O refresh roubou o foco da pílula; foco real em ${tagsFocadas()}",
            tagsFocadas() == listOf("menu:pilula"),
        )
        // Baixo, Baixo da pílula têm de selecionar um cartão do Continuar.
        pressionar(Key.DirectionDown)
        avançar(700)
        pressionar(Key.DirectionDown)
        avançar(1_200)
        assertTrue(
            "Baixo, Baixo da pílula devia focar um cartão do Continuar; foco em ${tagsFocadas()}",
            tagsFocadas().size == 1 && tagsFocadas().single().startsWith("c:"),
        )
    }

    @Test
    fun refreshDepoisDoPlayer_chegaDescerESubirDoFimDoContinuar() {
        val antes = repoComContinuarLongo(8).second
        val liberar = kotlinx.coroutines.CompletableDeferred<Unit>()
        val repo = repoComRefresh(antes, comoDepoisDeAssistir(antes, 7), liberar)
        val voltar = comporInicioComIdaEVolta(repo, "c:v0")
        regra.waitForIdle()
        esperarFocado("destaque:principal")
        regra.descerAteFocar("c:v0")
        pressionar(Key.DirectionRight, 7)
        esperarFocado("c:v7")
        // Abre o player no último cartão e volta; cache mostra a ordem antiga e o refresh fica pendente.
        pressionar(Key.DirectionCenter)
        regra.waitUntil(8_000) { regra.onAllNodesWithTag("fora").fetchSemanticsNodes().isNotEmpty() }
        regra.runOnIdle(voltar)
        regra.waitForIdle()
        avançar(1_200)
        esperarFocado("c:v7")
        // Desce para a próxima fileira antes de o refresh chegar.
        pressionar(Key.DirectionDown)
        avançar(700)
        println("REFRESH foco depois de Baixo: ${tagsFocadas()}")
        // O refresh chega: o assistido (v7) vai para a frente com episódio novo.
        regra.runOnIdle { liberar.complete(Unit) }
        regra.waitForIdle()
        avançar(1_500)
        println("REFRESH foco depois do refresh: ${tagsFocadas()}")
        // Sobe de volta: tem de devolver foco real ao último cartão usado (v7, agora no começo da fileira).
        pressionar(Key.DirectionUp)
        avançar(1_500)
        println("REFRESH foco depois de Cima: ${tagsFocadas()}")
        assertTrue(
            "Cima devia devolver foco real a c:v7; foco em ${tagsFocadas()}",
            tagsFocadas() == listOf("c:v7"),
        )
    }

    @Test
    fun refreshComFocoNoUltimoCard_mantemFocoRealParaBaixoECima() {
        val antes = repoComContinuarLongo(8).second
        val liberar = kotlinx.coroutines.CompletableDeferred<Unit>()
        val repo = repoComRefresh(antes, comoDepoisDeAssistir(antes, 3), liberar)
        val voltar = comporInicioComIdaEVolta(repo, "c:v0")
        regra.waitForIdle()
        esperarFocado("destaque:principal")
        regra.descerAteFocar("c:v0")
        pressionar(Key.DirectionRight, 7)
        esperarFocado("c:v7")
        pressionar(Key.DirectionCenter)
        regra.waitUntil(8_000) { regra.onAllNodesWithTag("fora").fetchSemanticsNodes().isNotEmpty() }
        regra.runOnIdle(voltar)
        regra.waitForIdle()
        avançar(1_200)
        esperarFocado("c:v7")
        regra.runOnIdle { liberar.complete(Unit) }
        regra.waitForIdle()
        avançar(1_500)
        println("REFRESH_V7 foco depois do refresh: ${tagsFocadas()}")
        assertTrue("Refresh não muda o foco real; foco em ${tagsFocadas()}", tagsFocadas() == listOf("c:v7"))
        pressionar(Key.DirectionDown)
        avançar(700)
        println("REFRESH_V7 foco depois de Baixo: ${tagsFocadas()}")
        assertTrue("Baixo sai do Continuar; foco em ${tagsFocadas()}", tagsFocadas().none { it.startsWith("c:") })
        pressionar(Key.DirectionUp)
        avançar(1_500)
        println("REFRESH_V7 foco depois de Cima: ${tagsFocadas()}")
        assertTrue("Cima devolve o foco real a c:v7; foco em ${tagsFocadas()}", tagsFocadas() == listOf("c:v7"))
    }

    @Test
    fun continuar_listaDiminuiComFocoNaFileiraNaoVoltaAoIndiceGuardado() {
        val base = repoFalso()
        val modelo = runBlocking { base.continuar() }
        val tres = (0 until 3).map { i ->
            Continuar(modelo[i % modelo.size].anime.copy(id = "v$i"), modelo[i % modelo.size].episodio.copy(id = "ve$i"))
        }
        val fileira = dev.krunchytv.tv.dados.Fileira(
            id = "rec", titulo = "Recomendados",
            animes = runBlocking { base.recomendacoes() }.take(3),
        )
        var lista by mutableStateOf(tres)
        regra.setContent {
            KrunchyTVTheme {
                TelaComFileiras(
                    ativa = true, abaAtiva = Aba.Inicio, aoEscolherAba = {},
                    carregando = false, erro = null, aoTentar = {},
                    secoes = listOf<SecaoFileira>(SecaoFileira.Continuar(lista), SecaoFileira.Animes(fileira)),
                    nomesGeneros = emptyMap(), mensagemVazia = "",
                    aoAbrirAnime = {}, aoAbrirGenero = {}, aoAbrirPlayer = { _, _ -> },
                )
            }
        }
        regra.waitForIdle()
        esperarFocado("c:v0")
        // Entra na fileira por tecla (fixa pedido=índice lembrado 0 no EfeitoDeAjuste).
        pressionar(Key.DirectionDown)
        pressionar(Key.DirectionUp)
        esperarFocado("c:v0")
        pressionar(Key.DirectionRight)
        esperarFocado("c:v1")
        // Lista encolhe: o meio (v1) sai; o foco deve ir ao vizinho c:v2, não ao índice guardado 0.
        regra.runOnIdle { lista = listOf(tres[0], tres[2]) }
        regra.waitForIdle()
        avançar(1_000)
        println("EFEITO_AJUSTE foco depois de encolher: ${tagsFocadas()}")
        assertTrue(
            "O foco devia ir ao vizinho c:v2, não ao índice guardado; foco em ${tagsFocadas()}",
            tagsFocadas() == listOf("c:v2"),
        )
    }

    @Test
    fun continuar_cartaoDescartadoAoLadoAindaRecebeFocoReal() {
        // Foca o último cartão, rola a fileira para o começo pelo Voltar de outra tela? Aqui:
        // foco no primeiro, anda até o último e confere que existe exatamente um foco real visível.
        val (repo, itens) = repoComContinuarLongo(8)
        comporInicio(repo, "c:${itens.first().anime.id}")
        esperarFocado("destaque:principal")
        regra.descerAteFocar("c:${itens.first().anime.id}")
        val ultimo = "c:${itens.last().anime.id}"
        pressionar(Key.DirectionRight, itens.size - 1)
        esperarFocado(ultimo)
        val bounds = regra.onNodeWithTag(ultimo).fetchSemanticsNode().boundsInRoot
        println("DESCARTE bounds ultimo=$bounds foco=${tagsFocadas()}")
        assertTrue("foco real único em $ultimo", tagsFocadas() == listOf(ultimo))
        assertTrue("último cartão dentro da tela: $bounds", bounds.right <= 960f * regra.density.density + 1f)
    }
}
