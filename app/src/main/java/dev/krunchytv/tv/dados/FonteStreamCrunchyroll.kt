package dev.krunchytv.tv.dados

import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap

/** Teto do BIF baixado (32 MB) e do cache de BIFs por processo. */
private const val MAX_BIF_BYTES = 32 * 1024 * 1024
private const val MAX_BIFS_CACHE = 8
/** Quanto a limpeza das sessões de uma execução anterior pode atrasar o primeiro play. */
private const val PRAZO_PENDENTES_MS = 5_000L

/** Faixa própria de uma dublagem com menos falas que isto pode ser só de letreiros. */
private const val POUCAS_FALAS = 100
/** Sem nada do original para comparar, só abaixo disto a faixa é dada como de letreiros. */
private const val SO_PLACAS = 30
private const val MAX_LEGENDA_BYTES = 2 * 1024 * 1024
/** Teto da espera pela conferência das legendas, somando tudo, antes de liberar o play. */
private const val PRAZO_CONFERENCIA_MS = 2_000L
/** Marca, na contagem de falas, o arquivo que não baixou (diferente de "ainda não respondeu"). */
private const val NAO_BAIXOU = -1
private val FORMATOS_LEGENDA = setOf("ass", "ssa", "vtt", "webvtt", "srt")

/**
 * Texto de uma legenda, direto da CDN (`crunchyrollcdn.com`, que o transporte da API não
 * aceita): só https e sem nenhum cabeçalho de sessão. Null em qualquer falha.
 */
suspend fun baixarTextoDeLegenda(url: String): String? =
    if (url.startsWith("https://", ignoreCase = true)) baixarTexto(url, MAX_LEGENDA_BYTES) else null

/** Sem a exigência de https, para o teste contra um servidor local. */
internal suspend fun baixarTexto(url: String, limite: Int): String? = withContext(Dispatchers.IO) {
    runCatching {
        val conexao = URL(url).openConnection() as HttpURLConnection
        try {
            conexao.connectTimeout = 4_000
            conexao.readTimeout = 4_000
            if (conexao.responseCode != 200) return@runCatching null
            // Conta o que chega: Content-Length pode faltar ou mentir.
            val saida = java.io.ByteArrayOutputStream()
            conexao.inputStream.use { entrada ->
                val pedaco = ByteArray(8 * 1024)
                while (true) {
                    val lidos = entrada.read(pedaco)
                    if (lidos < 0) break
                    if (saida.size() + lidos > limite) return@runCatching null
                    saida.write(pedaco, 0, lidos)
                }
            }
            saida.toString("UTF-8")
        } finally {
            conexao.disconnect()
        }
    }.getOrNull()
}

/** Falas de um arquivo ASS/SSA (`Dialogue:`) ou VTT/SRT (`-->`). */
private fun falasDe(texto: String): Int =
    texto.lineSequence().count { it.startsWith("Dialogue:") || "-->" in it }

/** Marca a limpeza das sessões de uma execução anterior como feita. */
class LimpezaUnica {
    internal val trava = Mutex()
    internal var feita = false

    companion object {
        /**
         * Vale para o processo inteiro: uma Activity recriada faz outra FonteStream, e ela
         * não pode dar DELETE nas sessões vivas que a anterior gravou.
         */
        val DO_PROCESSO = LimpezaUnica()
    }
}

/**
 * FonteStream real da Crunchyroll.
 *
 * Fluxo confirmado na TV pelo protótipo (`Crunchyroll.kt`, código do próprio projeto):
 * - GET `{PLAY}/v3/{episodioId}/tv/android_tv/play` devolve `url`, `token`, `session`,
 *   `drm`, `subtitles`/`captions` e `versions`;
 * - o manifesto recebe `accountid` e `playbackGuid` na URL;
 * - a licença vai por POST no `drmUrl` (ou `/license/v1/license/widevine`), com
 *   `X-Cr-Content-Id` e `X-Cr-Video-Token`;
 * - keepAlive é PATCH em `/v1/token/{episodioId}/{token}/keepAlive?playhead=`;
 * - encerrar é DELETE no mesmo token;
 * - progresso é POST em `/content/v2/{conta}/playheads`.
 *
 * O token e a URL de licença ficam só nesta classe, presos ao id do episódio:
 * não vão para a UI nem para log. O log traz só o resultado (ok ou o código KTV).
 */
class FonteStreamCrunchyroll(
    private val cliente: ClienteCrunchyroll,
    private val sessao: SessaoCrunchyroll,
    private val basePlay: String = "https://cr-play-service.prd.crunchyrollsvc.com",
    private val baseApi: String = "https://www.crunchyroll.com",
    private val plataforma: String = "android_tv",
    /** Teto do arquivo BIF baixado. */
    private val maxBifBytes: Int = MAX_BIF_BYTES,
    /** Só o resultado vai ao log: nunca id, token, conta ou URL. */
    private val logar: (String) -> Unit = { android.util.Log.i("KrunchyTV", it) },
    /** Guarda cifrada das sessões abertas; null (testes) não persiste. */
    private val abertas: SessoesAbertas? = null,
    private val limpeza: LimpezaUnica = LimpezaUnica.DO_PROCESSO,
    /** Confere o conteúdo das legendas antes de listar; null (testes) não confere. */
    private val baixarLegenda: (suspend (String) -> String?)? = null,
    private val publicacaoWatchNext: PublicacaoWatchNext? = null,
) : FonteStream {

    /** O que não pode sair do Backend. */
    private data class SessaoPlay(
        val token: String,
        val urlLicenca: String,
        val usaStreamLimits: Boolean,
        /** Identifica o stream desta sessão: leva o token no `playbackGuid`. */
        val urlManifesto: String,
    ) {
        override fun toString() =
            "SessaoPlay(token=***, urlLicenca=***, usaStreamLimits=$usaStreamLimits, urlManifesto=***)"
    }

    private val sessoes = ConcurrentHashMap<String, SessaoPlay>()

    /** Falas por arquivo de legenda (URL sem a assinatura da query): não baixa de novo. */
    private val falasPorArquivo = ConcurrentHashMap<String, Int>()
    /** Fora do abrirStream: um download que passa do prazo termina e fica no cache. */
    private val downloads = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** URL do BIF de trickplay por episódio, e o arquivo já lido (cache em memória). */
    private val bifUrls = ConcurrentHashMap<String, String>()
    private val bifs = ConcurrentHashMap<String, Bif>()

    /** Um download de BIF por vez: episódios diferentes não baixam o mesmo arquivo duas vezes. */
    private val travaBif = Mutex()

    /** Episódios cujo BIF já falhou: a fila de miniaturas não repete o download. */
    private val bifsComFalha = java.util.Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())

    @Volatile
    private var ultimoEpisodio: String? = null

    override suspend fun abrirStream(episodioId: String): StreamReproducao {
        try {
            sessao.accessToken()
            val conta = sessao.contaId ?: throw ErroDados(CodigoErro.SESSAO)
            encerrarPendentes()
            // Um stream por vez no player: libera o que ficou aberto, inclusive do mesmo episódio.
            // Sem cancelar no meio: a sessão já saiu do mapa, ninguém mais mandaria o DELETE.
            withContext(NonCancellable) {
                for (anterior in sessoes.keys.toList()) {
                    sessoes.remove(anterior)?.let { liberar(anterior, it.token) }
                }
            }
            currentCoroutineContext().ensureActive()
            val json = try {
                // Sem cancelar no meio: a resposta traz o token da sessão que o servidor abriu.
                withContext(NonCancellable) {
                    JSONObject(cliente.get("$basePlay/v3/${episodioId.codificar()}/tv/$plataforma/play"))
                        .also { resposta ->
                            val aberto = resposta.optString("token")
                            if (aberto.isNotBlank()) naGuarda { guardar(episodioId, aberto) }
                        }
                }
            } catch (erro: org.json.JSONException) {
                throw ErroDados(CodigoErro.RESPOSTA_INVALIDA, erro)
            }
            val token = json.optString("token")
            val url = json.optString("url")
            // A resposta pode vir com o limite de telas no corpo, mesmo em HTTP 200.
            val erroApi = json.optString("error").ifBlank { json.optString("code") }
            // Token aberto sem manifesto, ou quem pediu já desistiu: libera para não ficar órfão.
            if (token.isNotBlank() && (url.isBlank() || !currentCoroutineContext().isActive)) {
                withContext(NonCancellable) { liberar(episodioId, token) }
            }
            currentCoroutineContext().ensureActive()
            if (erroApi.contains("TOO_MANY_ACTIVE_STREAMS", ignoreCase = true)) {
                throw ErroDados(CodigoErro.LIMITE_TELAS)
            }
            if (token.isBlank() || url.isBlank()) throw ErroDados(CodigoErro.RESPOSTA_INVALIDA)

            val dadosSessao = json.optJSONObject("session")
            val renovar = (dadosSessao?.optLong("renewSeconds", 60) ?: 60L).toInt().coerceIn(30, 600)
            val usaStreamLimits = dadosSessao?.optBoolean("usesStreamLimits", true) ?: true
            val urlLicenca = json.optJSONObject("drm")?.optString("drmUrl").orEmpty()
                .ifBlank { "$baseApi/license/v1/license/widevine" }

            val urlManifesto = comCredenciais(url, conta, token)
            val minha = SessaoPlay(token, urlLicenca, usaStreamLimits, urlManifesto)
            sessoes[episodioId] = minha
            ultimoEpisodio = episodioId
            // Só depois de abrir: se a troca falhar, o episódio atual mantém as miniaturas.
            bifUrls.keys.retainAll(setOf(episodioId))
            bifs.keys.retainAll(setOf(episodioId))
            bifsComFalha.remove(episodioId)
            val urlBif = urlDeBifs(json)
            if (urlBif == null) {
                // Reabriu sem BIF: não pode continuar servindo o arquivo da sessão anterior.
                bifUrls.remove(episodioId)
                bifs.remove(episodioId)
            } else {
                bifUrls[episodioId] = urlBif
            }
            val versoes = versoesDe(json, episodioId)
            val legendas = try {
                legendasConferidas(json, episodioId).also { currentCoroutineContext().ensureActive() }
            } catch (erro: CancellationException) {
                // Cancelado enquanto buscava: quem chamou não recebe o stream para encerrar.
                withContext(NonCancellable) {
                    if (sessoes.remove(episodioId, minha)) {
                        limparBif(episodioId)
                        liberar(episodioId, token)
                    }
                }
                throw erro
            }
            val stream = StreamReproducao(
                episodioId = episodioId,
                urlManifesto = urlManifesto,
                renovarSeg = renovar,
                legendas = legendas,
                audios = audiosDe(versoes),
                audioPadrao = versoes.firstOrNull { it.emUso }?.nome,
                versoesAudio = versoes,
                legendaEmbutida = legendaEmbutidaDe(json),
                audioLocale = json.optString("audioLocale").ifBlank { json.optString("audio_locale") }.ifBlank { null },
            )
            logar("abrirStream ok")
            return stream
        } catch (erro: CancellationException) {
            throw erro
        } catch (erro: Exception) {
            logar("abrirStream erro(${codigoDe(erro)})")
            throw erro
        }
    }

    override suspend fun obterLicenca(stream: StreamReproducao, challenge: ByteArray): ByteArray {
        try {
            val play = sessoes[stream.episodioId] ?: throw ErroDados(CodigoErro.ERRO_INTERNO)
            val corpo = cliente.postBruto(
                play.urlLicenca,
                challenge,
                "application/octet-stream",
                mapOf(
                    "X-Cr-Content-Id" to stream.episodioId,
                    "X-Cr-Video-Token" to play.token,
                ),
            )
            // O serviço pode devolver a licença pura ou um JSON com ela em base64.
            var saida = corpo
            if (corpo.firstOrNull() == '{'.code.toByte()) {
                val json = try {
                    JSONObject(String(corpo, Charsets.UTF_8))
                } catch (erro: Exception) {
                    throw ErroDados(CodigoErro.RESPOSTA_INVALIDA, erro)
                }
                val licenca = json.optString("license")
                if (licenca.isNotBlank()) {
                    saida = try {
                        Base64.getDecoder().decode(licenca)
                    } catch (erro: IllegalArgumentException) {
                        throw ErroDados(CodigoErro.RESPOSTA_INVALIDA, erro)
                    }
                }
            }
            logar("licenca ok")
            return saida
        } catch (erro: CancellationException) {
            throw erro
        } catch (erro: Exception) {
            logar("licenca erro(${codigoDe(erro)})")
            throw erro
        }
    }

    override fun cabecalhosParaHost(host: String): Map<String, String> {
        // Só hosts da Crunchyroll; a CDN nunca recebe o Bearer.
        if (!TransporteHttpUrlConnection.hostPermitido(host)) return emptyMap()
        val cabecalhos = mutableMapOf("User-Agent" to sessao.userAgent)
        // Lido da sessão agora: o token em memória pode ter sido renovado.
        sessao.accessTokenEmMemoria()?.let { cabecalhos["Authorization"] = "Bearer $it" }
        return cabecalhos
    }

    override suspend fun manterVivo(stream: StreamReproducao, posicaoSeg: Int) {
        val play = sessoes[stream.episodioId] ?: return
        if (!play.usaStreamLimits) return
        // Sinal de vida: a validade de 1 h conta daqui, não da abertura.
        naGuarda { guardar(stream.episodioId, play.token) }
        try {
            val posicao = posicaoSeg.coerceAtLeast(0)
            val fronteira = "krunchytv${sessao.deviceId}"
            val corpo = "--$fronteira\r\n" +
                "Content-Disposition: form-data; name=\"position\"\r\n\r\n" +
                "$posicao\r\n--$fronteira--\r\n"
            cliente.patch(
                "$basePlay/v1/token/${stream.episodioId.codificar()}/${play.token.codificar()}/keepAlive?playhead=$posicao",
                corpo,
                "multipart/form-data; boundary=$fronteira",
            )
            logar("keepAlive ok")
        } catch (erro: CancellationException) {
            throw erro
        } catch (erro: Exception) {
            logar("keepAlive erro(${codigoDe(erro)})")
            throw erro
        }
    }

    override suspend fun miniaturaEm(posicaoMs: Long): ByteArray? {
        val episodioId = ultimoEpisodio ?: return null
        if (bifUrls[episodioId] == null || episodioId in bifsComFalha) return null
        bifs[episodioId]?.let { return it.jpegEm(posicaoMs) }
        travaBif.withLock {
            if (episodioId in bifsComFalha) return null
            bifs[episodioId]?.let { return it.jpegEm(posicaoMs) }
            val url = bifUrls[episodioId] ?: return null
            val bytes = try {
                cliente.getBruto(url, maxBifBytes)
            } catch (erro: CancellationException) {
                throw erro
            } catch (erro: Exception) {
                bifsComFalha += episodioId
                return null
            }
            if (bytes.size > maxBifBytes) {
                bifsComFalha += episodioId
                return null
            }
            val bif = Bif(bytes)
            if (bif.quantidade == 0) {
                bifsComFalha += episodioId
                return null
            }
            // encerrarStream durante o download: não guarda o BIF de uma sessão já encerrada.
            if (bifUrls[episodioId] == null) return null
            // Despejo simples: mantém o cache pequeno (o encerrarStream também limpa).
            if (bifs.size >= MAX_BIFS_CACHE) {
                bifs.keys.firstOrNull { it != episodioId }?.let(bifs::remove)
            }
            bifs[episodioId] = bif
            return bif.jpegEm(posicaoMs)
        }
    }

    /** Primeira URL https do campo `bifs` (string, objeto ou lista). */
    private fun urlDeBifs(json: JSONObject): String? = urlHttpsDe(json.opt("bifs"))

    private fun urlHttpsDe(valor: Any?): String? = when (valor) {
        is String -> valor.takeIf { it.startsWith("https://", ignoreCase = true) }
        is JSONObject -> valor.keys().asSequence()
            .mapNotNull { urlHttpsDe(valor.opt(it as String)) }.firstOrNull()
        is JSONArray -> (0 until valor.length()).mapNotNull { urlHttpsDe(valor.opt(it)) }.firstOrNull()
        else -> null
    }

    override suspend fun encerrarStream(stream: StreamReproducao) {
        val play = sessoes[stream.episodioId]
        // Encerramento atrasado de um stream já substituído: a sessão nova do episódio fica.
        // O remove(chave, valor) é atômico: não apaga uma sessão gravada depois da leitura acima,
        // e duas chamadas ao mesmo tempo liberam o token uma vez só.
        if (play != null &&
            (play.urlManifesto != stream.urlManifesto || !sessoes.remove(stream.episodioId, play))
        ) {
            return
        }
        publicarSaidaWatchNext(stream.episodioId)
        limparBif(stream.episodioId)
        if (play == null) return
        try {
            apagarNoServidor(stream.episodioId, play.token)
            logar("encerrarStream ok")
        } catch (erro: CancellationException) {
            throw erro
        } catch (erro: Exception) {
            logar("encerrarStream erro(${codigoDe(erro)})")
            throw erro
        }
    }

    private fun limparBif(episodioId: String) {
        bifUrls.remove(episodioId)
        bifs.remove(episodioId)
        bifsComFalha.remove(episodioId)
        if (ultimoEpisodio == episodioId) ultimoEpisodio = null
    }

    override suspend fun salvarProgresso(episodioId: String, posicaoSeg: Int) {
        // Troca de identidade de ANTES de esperar o token: se perfil ou conta trocou no meio (a renovação
        // fica atrás da troca), o ponto deste episódio não pode ir para o perfil novo. A 1ª renovação do
        // processo (conta nula -> id) não é troca: o progresso legítimo segue.
        val trocas = sessao.trocasAgora()
        sessao.accessTokenDaTroca(trocas)
        val conta = sessao.contaId ?: throw ErroDados(CodigoErro.SESSAO)
        val chave = sessao.chaveDoProgresso(episodioId)
        if (chave in sessao.progressoNaoLido) {
            // A lista abriu sem saber o progresso: não grava por cima de um ponto mais adiante.
            val salvo = playheadSalvo(conta, episodioId) ?: return
            if (salvo > posicaoSeg) return
            sessao.progressoNaoLido.remove(chave)
        }
        if (sessao.trocasAgora() != trocas) throw ErroDados(CodigoErro.SESSAO) // a leitura acima pode ter atravessado a troca
        val textoResposta = cliente.post(
            "$baseApi/content/v2/$conta/playheads",
            JSONObject()
                .put("content_id", episodioId)
                .put("playhead", posicaoSeg.coerceAtLeast(0))
                .toString(),
        )
        val duracao = sessao.duracaoConhecida[episodioId] ?: 0
        val terminou = (duracao > 0 && posicaoSeg >= duracao) ||
            runCatching { JSONObject(textoResposta).optBoolean("fully_watched", false) }.getOrDefault(false)
        if (terminou) {
            val identidade = "${sessao.contaId ?: "-"}/${sessao.perfilAtual ?: "-"}/${sessao.geracao}"
            val chave = sessao.serieDoEpisodio[episodioId] ?: "ep:$episodioId"
            sessao.seriesAlteradas
                .computeIfAbsent(identidade) { java.util.concurrent.ConcurrentHashMap.newKeySet() }
                .add(chave)
            sessao.versaoSelo.incrementAndGet()
        }
        runCatching { publicacaoWatchNext?.atualizar(episodioId) }
    }

    private suspend fun publicarSaidaWatchNext(episodioId: String) {
        runCatching { publicacaoWatchNext?.aoSairDoPlayer(episodioId) }
    }

    /** Ponto salvo do episódio (0 se nunca visto); null se não deu para ler. */
    private suspend fun playheadSalvo(conta: String, episodioId: String): Int? = try {
        val json = JSONObject(cliente.getPrincipal("/content/v2/$conta/playheads?content_ids=${episodioId.codificar()}"))
        // Mesmas duas formas que a lista aceita; sem nenhuma, conta como não lido.
        val itens = json.optJSONArray("data") ?: json.getJSONArray("items")
        itens.optJSONObject(0)?.optInt("playhead", 0) ?: 0
    } catch (erro: CancellationException) {
        throw erro
    } catch (erro: Exception) {
        logar("salvarProgresso sem leitura(${codigoDe(erro)})")
        null
    }

    /** Acrescenta as credenciais do manifesto sem repetir o que já veio na URL. */
    private fun comCredenciais(url: String, conta: String, token: String): String {
        var saida = url
        for ((chave, valor) in listOf("accountid" to conta, "playbackGuid" to token)) {
            if (!saida.contains("$chave=")) {
                saida += (if ('?' in saida) "&" else "?") + "$chave=${valor.codificar()}"
            }
        }
        return saida
    }

    /** Só esquece a sessão guardada quando o servidor aceita o DELETE. */
    private suspend fun apagarNoServidor(episodioId: String, token: String) {
        cliente.delete("$basePlay/v1/token/${episodioId.codificar()}/${token.codificar()}")
        naGuarda { apagar(token) }
    }

    /**
     * Uma vez por execução, antes do primeiro play: encerra o que uma execução anterior deixou
     * aberto (app morto sem onStop). Só as sessões que este app gravou. O que falhar fica para
     * a próxima execução.
     */
    private suspend fun encerrarPendentes() = limpeza.trava.withLock {
        if (limpeza.feita || abertas == null) return@withLock
        val pendentes = naGuarda { listar() }.orEmpty()
        withTimeoutOrNull(PRAZO_PENDENTES_MS) {
            pendentes.forEach { liberar(it.contentId, it.token) }
        }
        limpeza.feita = true
    }

    /**
     * Cifra e disco fora da main thread. Não cancelável por fora do `IO`, para a volta ao
     * chamador não lançar cancelamento no meio de quem ainda precisa mandar o DELETE.
     */
    private suspend fun <T> naGuarda(acao: SessoesAbertas.() -> T): T? {
        val guarda = abertas ?: return null
        return withContext(NonCancellable) { withContext(Dispatchers.IO) { guarda.acao() } }
    }

    /** DELETE do token sem propagar falha: usado nas sessões que ninguém mais vai encerrar. */
    private suspend fun liberar(episodioId: String, token: String) {
        try {
            apagarNoServidor(episodioId, token)
        } catch (erro: CancellationException) {
            throw erro
        } catch (erro: Exception) {
            logar("liberarSessao erro(${codigoDe(erro)})")
        }
    }

    /**
     * As legendas que de fato mostram falas. Numa dublagem, o play pode não trazer legenda ou
     * trazer só a faixa de letreiros (poucas falas): nos dois casos entram as do original, e a
     * de letreiros continua ao lado, marcada.
     */
    private suspend fun legendasConferidas(json: JSONObject, episodioId: String): List<LegendaStream> {
        val proprias = legendasDe(json)
        val guid = guidOriginalDe(json)?.takeIf { it != episodioId }
            ?: return proprias
        var restanteMs = PRAZO_CONFERENCIA_MS
        suspend fun contar(legendas: List<LegendaStream>): Map<LegendaStream, Int?> {
            val inicio = System.nanoTime()
            return contarFalas(legendas, restanteMs).also {
                restanteMs = (restanteMs - (System.nanoTime() - inicio) / 1_000_000).coerceAtLeast(0)
            }
        }
        val falas = contar(proprias)
        // Faixa que não baixou ou não respondeu a tempo também é conferida: pode ser a de letreiros.
        if (proprias.isNotEmpty() && falas.values.all { it != null && it >= POUCAS_FALAS }) return proprias

        // Sem cancelar no meio: a sessão extra precisa ser encerrada depois de aberta.
        val doOriginal = withContext(NonCancellable) { legendasDoOriginal(guid) }
        currentCoroutineContext().ensureActive()
        val falasOriginal = contar(doOriginal)
        // Do original sai o que falhou ou veio sem falas. O que não respondeu no prazo fica:
        // rede lenta não pode sumir com as legendas.
        val validas = doOriginal.filter { falasOriginal[it] != 0 && falasOriginal[it] != NAO_BAIXOU }
        // Própria vazia sai. Só é letreiro com prova: poucas falas e bem menos que o original (no
        // mesmo idioma, ou em qualquer um). Sem prova, a do original, que é completa, fica no lugar.
        val mantidas = proprias.mapNotNull { propria ->
            val quantas = falas[propria]?.takeIf { it != NAO_BAIXOU }
            if (quantas == 0) return@mapNotNull null
            val doMesmoIdioma = validas.filter { it.idioma == propria.idioma }
            val referencia = doMesmoIdioma.mapNotNull { falasOriginal[it] }.maxOrNull()
                ?: validas.mapNotNull { falasOriginal[it] }.maxOrNull()
            if (quantas == null || (quantas in SO_PLACAS until POUCAS_FALAS && referencia == null)) {
                return@mapNotNull propria.takeIf { doMesmoIdioma.none { it.tipo == propria.tipo } }
            }
            if (quantas < POUCAS_FALAS && (referencia == null || referencia > quantas * 4)) {
                propria.copy(soLetreiros = true, nome = "${propria.nome} (só letreiros)")
            } else {
                propria
            }
        }
        val (letreiros, completas) = mantidas.partition { it.soLetreiros }
        // As completas antes: quem escolhe só pelo idioma pega a primeira.
        return completas + validas.filterNot { original ->
            completas.any { it.idioma == original.idioma && it.tipo == original.tipo }
        } + letreiros
    }

    /**
     * Falas por legenda: [NAO_BAIXOU] se o download falhou, null se não respondeu em [prazoMs].
     * Vazio se não há como conferir.
     */
    private suspend fun contarFalas(legendas: List<LegendaStream>, prazoMs: Long): Map<LegendaStream, Int?> {
        val baixar = baixarLegenda ?: return emptyMap()
        val pedidos = legendas.associateWith { legenda ->
            val arquivo = legenda.url.substringBefore('?')
            falasPorArquivo[arquivo]?.let { CompletableDeferred(it) } ?: downloads.async {
                val texto = runCatching { baixar(legenda.url) }.getOrNull()
                // Só o que baixou vai ao cache: falha é tentada de novo na próxima vez.
                texto?.let(::falasDe)?.also { falasPorArquivo[arquivo] = it } ?: NAO_BAIXOU
            }
        }
        withTimeoutOrNull(prazoMs) { pedidos.values.toList().awaitAll() }
        return pedidos.mapValues { (_, pedido) -> if (pedido.isCompleted) pedido.await() else null }
    }

    private fun guidOriginalDe(json: JSONObject): String? {
        val versoes = json.optJSONArray("versions") ?: return null
        return (0 until versoes.length())
            .mapNotNull { versoes.optJSONObject(it) }
            .firstOrNull { it.optBoolean("original") }
            ?.let { it.optString("guid").ifBlank { it.optString("id") } }
            ?.takeIf { it.isNotBlank() }
    }

    /**
     * Dublagem sem legenda no play: pega as da versão original (`versions[].original`).
     * O play abre outra sessão, que conta no limite de telas e é encerrada em seguida.
     * Qualquer falha devolve lista vazia: o episódio toca sem legenda.
     */
    private suspend fun legendasDoOriginal(guid: String): List<LegendaStream> {
        return try {
            val original = JSONObject(cliente.get("$basePlay/v3/${guid.codificar()}/tv/$plataforma/play"))
            val token = original.optString("token")
            if (token.isNotBlank()) {
                naGuarda { guardar(guid, token) }
                liberar(guid, token)
            }
            legendasDe(original).map { it.copy(doOriginal = true) }.also {
                logar(if (it.isEmpty()) "legendasOriginal vazio" else "legendasOriginal ok")
            }
        } catch (erro: CancellationException) {
            throw erro
        } catch (erro: Exception) {
            logar("legendasOriginal erro(${codigoDe(erro)})")
            emptyList()
        }
    }

    /** Legendas e captions do play, uma por idioma+URL, com o formato e o tipo. */
    private fun legendasDe(json: JSONObject): List<LegendaStream> {
        val saida = LinkedHashMap<String, LegendaStream>()
        for ((chave, tipo) in listOf("subtitles" to "legenda", "captions" to "cc")) {
            for ((idiomaDoMapa, item) in itensDoPlay(json.opt(chave))) {
                val url = item.optString("url")
                if (!url.startsWith("https://", ignoreCase = true)) continue
                val locale = item.optString("language").ifBlank { item.optString("locale") }
                    .ifBlank { idiomaDoMapa }
                val formato = item.optString("format").lowercase()
                    .ifBlank { if (url.endsWith(".ass", ignoreCase = true)) "ass" else "vtt" }
                if (formato !in FORMATOS_LEGENDA) continue
                saida.putIfAbsent(
                    "$locale|$url",
                    LegendaStream(idioma = locale, url = url, formato = formato, tipo = tipo),
                )
            }
        }
        return saida.values.toList()
    }

    /**
     * Itens do play como (idioma do mapa, objeto). `subtitles`, `captions` e `hardSubs` vêm
     * como mapa por idioma (com uma entrada "none" a descartar); listas também são aceitas.
     */
    private fun itensDoPlay(valor: Any?): List<Pair<String, JSONObject>> = when (valor) {
        is JSONObject -> valor.keys().asSequence()
            .filterNot { it.equals("none", ignoreCase = true) }
            .mapNotNull { chave -> (valor.opt(chave) as? JSONObject)?.let { chave to it } }
            .toList()
        is JSONArray -> (0 until valor.length())
            .mapNotNull { valor.optJSONObject(it)?.let { item -> "" to item } }
        else -> emptyList()
    }

    /** Versões do play: cada dublagem é um episódio (guid) próprio, uma delas em uso. */
    private fun versoesDe(json: JSONObject, episodioId: String): List<VersaoAudio> {
        val saida = LinkedHashMap<String, VersaoAudio>()
        val versoes = json.optJSONArray("versions") ?: JSONArray()
        for (indice in 0 until versoes.length()) {
            val versao = versoes.optJSONObject(indice) ?: continue
            val guid = versao.optString("guid").ifBlank { versao.optString("id") }
            if (guid.isBlank()) continue
            // O play usa audio_locale (snake_case) nas versions; audioLocale fica por segurança.
            val locale = versao.optString("audioLocale").ifBlank { versao.optString("audio_locale") }
            saida.putIfAbsent(
                guid,
                VersaoAudio(guid, locale, nomeIdioma(locale), guid == episodioId, versao.optBoolean("original")),
            )
        }
        val localeAtual = json.optString("audioLocale").ifBlank { json.optString("audio_locale") }
        if (saida.isEmpty()) {
            if (localeAtual.isNotBlank()) {
                saida[episodioId] = VersaoAudio(episodioId, localeAtual, nomeIdioma(localeAtual), true)
            }
        } else if (saida.values.none { it.emUso }) {
            val chave = saida.entries.firstOrNull { it.value.idioma == localeAtual }?.key
            if (chave != null) saida[chave] = saida.getValue(chave).copy(emUso = true)
        }
        return saida.values.toList()
    }

    /** Nomes para exibir, com a versão em uso primeiro. */
    private fun audiosDe(versoes: List<VersaoAudio>): List<String> =
        (versoes.filter { it.emUso } + versoes.filterNot { it.emUso }).map { it.nome }.distinct()

    /**
     * Legenda queimada no vídeo: `burnedInLocale` do play v3. Vazio, "none" ou ausente
     * significa sem hardsub. Não muda a URL do manifesto (a escolha da hardSub é da UI).
     */
    private fun legendaEmbutidaDe(json: JSONObject): String? =
        json.optString("burnedInLocale").trim()
            .takeIf { it.isNotBlank() && !it.equals("none", ignoreCase = true) }

    /** Código curto do erro (KTV-*), sem mensagem, id ou URL. */
    private fun codigoDe(erro: Throwable): String =
        (erro as? ErroDados)?.codigo?.id ?: classificar(erro).id

    private fun String.codificar(): String = URLEncoder.encode(this, "UTF-8")
}
