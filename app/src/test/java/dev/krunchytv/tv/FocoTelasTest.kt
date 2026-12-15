package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.App
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.Fileira
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.PerfisRepositorioFalso
import dev.krunchytv.tv.ui.TECLAS_ABC
import dev.krunchytv.tv.ui.TelaAnime
import dev.krunchytv.tv.ui.TelaBuscar
import dev.krunchytv.tv.ui.TelaEscolherPerfil
import dev.krunchytv.tv.ui.TelaInicio
import dev.krunchytv.tv.ui.TelaMinhaArea
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Mapa de foco (2026-12-11), regras gerais 1 a 4 nas telas fora do player:
 * foco inicial definido, save/restore ao voltar, memória por fileira, pílula só por Up/Voltar,
 * vizinho quando o item some e diálogos que prendem e devolvem o foco.
 * Tudo por tag, com teclas reais. Capturas em build/stills/foco/.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class FocoTelasTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private fun repoFalso(): RepositorioFalso {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }
    }

    /** Uma única Crunchylist conhecida ("minha-lista"), que reflete adicionar/remover/apagar. */
    private fun repoComListaUnica(): Pair<Repositorio, List<Anime>> {
        val base = repoFalso()
        val catalogo = runBlocking { base.fileirasInicio() }.first().animes.take(2)
        val repo = object : Repositorio by base {
            var animes: List<Anime> = catalogo
            var apagada = false
            override suspend fun crunchylistas(): List<Fileira> =
                if (apagada) emptyList() else listOf(Fileira("minha-lista", "Favoritos", animes))

            override suspend fun adicionarNaLista(listaId: String, animeId: String) {
                val anime = catalogo.firstOrNull { it.id == animeId } ?: return
                if (animes.none { it.id == animeId }) animes = animes + anime
            }

            override suspend fun removerDaLista(listaId: String, animeId: String) {
                animes = animes.filterNot { it.id == animeId }
            }

            override suspend fun apagarLista(listaId: String) {
                apagada = true
            }
        }
        return repo to catalogo
    }

    private fun capturar(nome: String) {
        val pasta = File("../../build/stills/foco").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nome.png")
    }

    private fun pressionar(tecla: Key, vezes: Int = 1) {
        repeat(vezes) {
            regra.onRoot().performKeyInput { pressKey(tecla) }
            regra.waitForIdle()
        }
    }

    private fun estaFocado(tag: String): Boolean {
        val no = regra.onAllNodesWithTag(tag).fetchSemanticsNodes().firstOrNull() ?: return false
        return no.config.any { it.key.name == "Focused" && it.value == true }
    }

    private fun esperarFocado(tag: String, timeoutMs: Long = 8_000) {
        regra.waitUntil(timeoutMillis = timeoutMs) {
            regra.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() && estaFocado(tag)
        }
        regra.waitForIdle()
    }

    private fun comporInicio(repo: Repositorio): List<dev.krunchytv.tv.dados.Continuar> {
        val itens = runBlocking { repo.continuar() }.toList()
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
        regra.waitUntil(timeoutMillis = 5_000) {
            regra.onAllNodesWithTag("c:${itens.first().anime.id}").fetchSemanticsNodes().isNotEmpty()
        }
        return itens
    }

    private fun comporMinhaArea(repo: Repositorio) {
        regra.setContent {
            KrunchyTVTheme {
                TelaMinhaArea(
                    repositorio = repo,
                    abaAtiva = Aba.MinhaArea,
                    aoEscolherAba = {},
                    aoAbrirAnime = {},
                    aoAbrirPlayer = { _, _ -> },
                )
            }
        }
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 5_000) {
            regra.onAllNodesWithTag("minhaArea:secao:0").fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun clicar(tag: String) {
        regra.onNodeWithTag(tag).requestFocus()
        regra.waitForIdle()
        regra.onNodeWithTag(tag).performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()
    }

    // ---------------------------------------------------------------- Início

    @Test
    fun inicioFocoInicialNoDestaqueComPilulaFechada() {
        comporInicio(repoFalso())
        esperarFocado("destaque:principal")
        assertTrue(
            "A pílula começa fechada e não recebe o foco inicial",
            regra.onAllNodesWithTag("menu:painel").fetchSemanticsNodes().isEmpty(),
        )
        capturar("inicio_foco_inicial")
    }

    @Test
    fun inicioSubindoDaPrimeiraFileiraPassaPeloDestaqueEPilulaSoNoTopo() {
        val itens = comporInicio(repoFalso())
        esperarFocado("destaque:principal")

        // Desce até o 1º cartão do "Continuar assistindo" e anda um para a direita.
        regra.descerAteFocar("c:${itens.first().anime.id}")
        assertTrue("O Continuar precisa de 2 cartões", itens.size >= 2)
        pressionar(Key.DirectionRight)
        esperarFocado("c:${itens[1].anime.id}")

        // Up na primeira fileira volta ao destaque, nunca direto para a pílula.
        pressionar(Key.DirectionUp)
        assertTrue("Up da primeira fileira deve ir ao destaque", estaFocado("destaque:principal"))
        assertTrue("A pílula não pode receber o foco por baixo", !estaFocado("menu:pilula"))

        // Up no destaque chega à pílula.
        pressionar(Key.DirectionUp)
        esperarFocado("menu:pilula")
        capturar("inicio_pilula_por_up")
    }

    @Test
    fun inicioVoltaNaFileiraParaOMesmoCartao() {
        val itens = comporInicio(repoFalso())
        assertTrue("O Continuar precisa de 2 cartões", itens.size >= 2)
        esperarFocado("destaque:principal")
        regra.descerAteFocar("c:${itens.first().anime.id}")
        pressionar(Key.DirectionRight)
        val segundoTag = "c:${itens[1].anime.id}"
        esperarFocado(segundoTag)

        // Sai da fileira e volta: a memória da fileira devolve o foco ao mesmo cartão.
        pressionar(Key.DirectionDown)
        pressionar(Key.DirectionUp)
        esperarFocado(segundoTag)
        capturar("inicio_memoria_da_fileira")
    }

    @Test
    fun inicioVoltaDaPaginaDoAnimeParaOMesmoCartao() {
        val repo = repoFalso()
        val fileira = runBlocking { repo.fileirasInicio() }.first()
        val anime = fileira.animes.first()
        val tag = "a:${fileira.id}:${anime.id}"

        regra.setContent {
            KrunchyTVTheme {
                App(repositorio = repo, aoSair = {})
            }
        }
        regra.waitForIdle()
        esperarFocado("destaque:principal")
        regra.descerAteFocar(tag)
        esperarFocado(tag)
        capturar("inicio_cartao_focado")

        pressionar(Key.DirectionCenter)
        esperarFocado("botao:principal")

        // Voltar da página do anime: o foco tem de voltar ao mesmo cartão.
        regra.activity.onBackPressedDispatcher.onBackPressed()
        regra.waitForIdle()
        esperarFocado(tag)
        capturar("inicio_volta_ao_cartao")
    }

    // ----------------------------------------------------------- Minha área

    @Test
    fun minhaAreaPainelDeListasDevolveFocoAoBotaoQueAbriu() {
        comporMinhaArea(repoFalso())
        regra.descerAteFocar("acao:minhaArea:acoes:listas", maxPassos = 30)
        clicar("acao:minhaArea:acoes:listas")
        esperarFocado("listas:criar")

        // Voltar fecha o painel e devolve o foco ao botão "Minhas listas".
        regra.activity.onBackPressedDispatcher.onBackPressed()
        regra.waitForIdle()
        assertTrue("O painel deveria fechar", regra.onAllNodesWithTag("listas:painel").fetchSemanticsNodes().isEmpty())
        assertTrue("O menu lateral não deveria abrir", regra.onAllNodesWithTag("menu:painel").fetchSemanticsNodes().isEmpty())
        esperarFocado("acao:minhaArea:acoes:listas")
    }

    @Test
    fun minhaAreaRemoveItemDaListaEFocaOVizinhoDepoisOPrimeiroBotao() {
        val (repo, animes) = repoComListaUnica()
        comporMinhaArea(repo)
        regra.descerAteFocar("acao:minhaArea:acoes:listas", maxPassos = 30)
        clicar("acao:minhaArea:acoes:listas")
        clicar("listas:abrir:minha-lista")
        esperarFocado("listas:item:${animes[0].id}")

        // Direita chega ao "Remover" do 1º item; OK remove e o foco vai ao vizinho.
        pressionar(Key.DirectionRight)
        esperarFocado("listas:remover:${animes[0].id}")
        pressionar(Key.DirectionCenter)
        esperarFocado("listas:remover:${animes[1].id}")
        capturar("minha_area_remover_vizinho")

        // Removendo o último, a lista fica vazia e o foco vai ao 1º botão da fileira.
        pressionar(Key.DirectionCenter)
        esperarFocado("listas:renomear")
    }

    @Test
    fun minhaAreaCancelarApagarListaVoltaAoBotaoApagar() {
        val (repo, animes) = repoComListaUnica()
        comporMinhaArea(repo)
        regra.descerAteFocar("acao:minhaArea:acoes:listas", maxPassos = 30)
        clicar("acao:minhaArea:acoes:listas")
        clicar("listas:abrir:minha-lista")
        esperarFocado("listas:item:${animes[0].id}")

        // Desce até "Apagar lista" e abre a confirmação.
        var passos = 0
        while (!estaFocado("listas:apagarLista") && passos < 10) {
            pressionar(Key.DirectionDown)
            passos++
        }
        esperarFocado("listas:apagarLista")
        pressionar(Key.DirectionCenter)
        esperarFocado("listas:apagar:nao")

        // Cancelar devolve o foco ao botão que abriu a confirmação.
        regra.activity.onBackPressedDispatcher.onBackPressed()
        regra.waitForIdle()
        esperarFocado("listas:apagarLista")
    }

    @Test
    fun minhaAreaCancelarLimparHistoricoVoltaAoBotao() {
        comporMinhaArea(repoFalso())
        regra.descerAteFocar("acao:minhaArea:acoes:limparHistorico", maxPassos = 30)
        clicar("acao:minhaArea:acoes:limparHistorico")
        esperarFocado("historico:cancelar")

        regra.activity.onBackPressedDispatcher.onBackPressed()
        regra.waitForIdle()
        esperarFocado("acao:minhaArea:acoes:limparHistorico")
    }

    // ---------------------------------------------------------------- Buscar

    @Test
    fun buscarFocoInicialNoTecladoEPilulaSoPorUp() {
        regra.setContent {
            KrunchyTVTheme {
                TelaBuscar(
                    repositorio = repoFalso(),
                    abaAtiva = Aba.Buscar,
                    aoEscolherAba = {},
                    aoAbrirAnime = {},
                    aoAbrirGenero = {},
                )
            }
        }
        regra.waitForIdle()
        val primeiraTecla = "tecla:${TECLAS_ABC[0][0]}"
        esperarFocado(primeiraTecla)
        capturar("buscar_foco_inicial")

        pressionar(Key.DirectionUp)
        esperarFocado("teclado:abc")
        pressionar(Key.DirectionUp)
        esperarFocado("menu:pilula")
    }

    // ---------------------------------------------------------------- Perfis

    @Test
    fun perfisFocoInicialNoPerfilAtualDesceGerenciarEVoltaAoTodoPerfil() {
        val perfisRepo = PerfisRepositorioFalso()
        regra.setContent {
            KrunchyTVTheme {
                TelaEscolherPerfil(
                    perfisRepositorio = perfisRepo,
                    telaInicial = true,
                    aoEscolherPerfil = {},
                    aoVoltar = {},
                )
            }
        }
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("perfis:item:perfil1").fetchSemanticsNodes().isNotEmpty()
        }
        esperarFocado("perfis:item:perfil1")
        capturar("perfis_foco_inicial")

        pressionar(Key.DirectionDown)
        esperarFocado("perfis:gerenciar")
        pressionar(Key.DirectionCenter)
        esperarFocado("perfis:gerenciar:item:perfil1")

        // Voltar do modo Gerenciar devolve o foco ao perfil que estava em foco.
        regra.activity.onBackPressedDispatcher.onBackPressed()
        regra.waitForIdle()
        esperarFocado("perfis:item:perfil1")
    }

    // ----------------------------------------------------------- Página do anime

    @Test
    fun animeVoltaAoEpisodioFocadoDepoisDeAbrirEVoltarDoPlayer() {
        val repo = repoFalso()
        val anime = runBlocking { repo.fileirasInicio() }.first().animes.first()
        val eps = runBlocking { repo.episodios(anime.id) }.sortedWith(compareBy({ it.temporada }, { it.numero }))
        assertTrue("O teste precisa de 2 episódios", eps.size >= 2)

        var mostrarAnime by mutableStateOf(true)
        regra.setContent {
            KrunchyTVTheme {
                val estadoTelas = rememberSaveableStateHolder()
                if (mostrarAnime) {
                    estadoTelas.SaveableStateProvider("anime") {
                        TelaAnime(
                            repositorio = repo,
                            animeId = anime.id,
                            aoAbrirPlayer = { _, _ -> mostrarAnime = false },
                        )
                    }
                } else {
                    estadoTelas.SaveableStateProvider("player") {
                        Box(Modifier.fillMaxSize().testTag("player_falso"))
                    }
                }
            }
        }
        esperarFocado("botao:principal")

        // Desce aos episódios e anda um para a direita; OK "abre o player".
        pressionar(Key.DirectionDown)
        val antes = eps.firstOrNull { estaFocado("ep:${it.id}") }
        assertTrue("Baixo deve focar um episódio", antes != null)
        pressionar(Key.DirectionRight)
        val depois = eps.firstOrNull { it.id != antes!!.id && estaFocado("ep:${it.id}") }
        assertTrue("Direita deve focar o episódio seguinte", depois != null)
        val alvo = depois!!.id
        // Abre o "player" (a página do anime sai de composição, como no App).
        regra.runOnIdle { mostrarAnime = false }
        regra.waitUntil(timeoutMillis = 8_000) {
            regra.onAllNodesWithTag("player_falso").fetchSemanticsNodes().isNotEmpty()
        }

        // Volta do player: o foco tem de voltar ao episódio que estava focado.
        regra.runOnIdle { mostrarAnime = true }
        regra.waitUntil(timeoutMillis = 8_000) {
            eps.any { estaFocado("ep:${it.id}") } || estaFocado("botao:principal")
        }
        val focadoDepois = eps.firstOrNull { estaFocado("ep:${it.id}") }?.let { "ep:${it.id}" } ?: "botao:principal"
        org.junit.Assert.assertEquals("Deveria voltar ao episódio focado", "ep:$alvo", focadoDepois)
        capturar("anime_volta_ao_episodio")
    }
}
