package dev.krunchytv.tv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.krunchytv.tv.dados.CodigoErro
import dev.krunchytv.tv.dados.ErroDados
import kotlinx.coroutines.TimeoutCancellationException
import org.json.JSONException
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * R21 D1: Modelo imutável de erro do catálogo com ID estável.
 * Nenhuma mensagem técnica bruta, token ou dado pessoal entra nos textos exibidos ao usuário.
 */
data class ErroCatalogo(
    val id: String,
    val titulo: String,
    val oQueAconteceu: String,
    val causas: List<String>,
    val detalhe: String? = null,
)

/**
 * Exceção tipada para respostas HTTP da Crunchyroll (usada pelo Backend e em testes).
 */
class ErroHttpCrunchyroll(
    val codigoHttp: Int,
    mensagemTecnica: String = "HTTP $codigoHttp",
) : IOException(mensagemTecnica)

object CatalogoErros {
    val SemInternet = ErroCatalogo(
        id = "KTV-NET-001",
        titulo = "Sem conexão com a internet",
        oQueAconteceu = "Não foi possível alcançar o serviço para carregar o catálogo.",
        causas = listOf(
            "A TV está desconectada do Wi-Fi ou do cabo de rede.",
            "O roteador ou provedor de internet está temporariamente sem sinal.",
            "Um DNS ou bloqueio local impediu a conexão.",
        ),
    )

    val TempoEsgotado = ErroCatalogo(
        id = "KTV-NET-002",
        titulo = "Tempo limite esgotado",
        oQueAconteceu = "A solicitação demorou mais do que o esperado e foi interrompida.",
        causas = listOf(
            "A conexão de internet está lenta ou instável no momento.",
            "Os servidores da Crunchyroll estão demorando para responder.",
            "Muitos downloads ou vídeos em uso simultâneo na mesma rede.",
        ),
    )

    val ServidorCrunchyroll = ErroCatalogo(
        id = "KTV-CR-5xx",
        titulo = "Servidor da Crunchyroll indisponível",
        oQueAconteceu = "O serviço da Crunchyroll retornou um erro interno ao responder.",
        causas = listOf(
            "Instabilidade temporária ou manutenção nos servidores da Crunchyroll.",
            "Sobrecarga momentânea durante lançamento de episódio popular.",
        ),
    )

    val SessaoExpirada = ErroCatalogo(
        id = "KTV-CR-401",
        titulo = "Sessão expirada",
        oQueAconteceu = "Sua autenticação não é mais válida para acessar este conteúdo.",
        causas = listOf(
            "O login da conta expirou ou foi encerrado em outro dispositivo.",
            "A senha da conta Crunchyroll foi alterada recentemente.",
        ),
    )

    val PerfilRecusado = ErroCatalogo(
        id = "KTV-CR-09",
        titulo = "Não foi possível apagar o perfil",
        oQueAconteceu = "A Crunchyroll recusou o pedido. Você ainda pode apagar este perfil pelo app da Crunchyroll.",
        causas = listOf(
            "A Crunchyroll não aceitou o pedido de exclusão do perfil.",
            "Você pode tentar apagar este perfil pelo app da Crunchyroll.",
        ),
    )

    val RegiaoOuAssinatura = ErroCatalogo(
        id = "KTV-CR-403",
        titulo = "Acesso indisponível",
        oQueAconteceu = "A Crunchyroll recusou o acesso a este conteúdo na sua conta atual.",
        causas = listOf(
            "O anime ou episódio não está liberado para a sua região.",
            "O conteúdo exige assinatura ativa ou plano compatível.",
            "Uma VPN ou proxy ativo pode estar bloqueando a requisição.",
        ),
    )

    val DadosInvalidos = ErroCatalogo(
        id = "KTV-APP-002",
        titulo = "Dados inválidos recebidos",
        oQueAconteceu = "Não foi possível ler as informações retornadas para esta tela.",
        causas = listOf(
            "A resposta veio incompleta ou em formato inesperado.",
            "Os dados locais do catálogo estão desatualizados ou corrompidos.",
        ),
    )

    val ErroInterno = ErroCatalogo(
        id = "KTV-APP-001",
        titulo = "Erro interno do aplicativo",
        oQueAconteceu = "Ocorreu uma falha inesperada ao processar esta ação.",
        causas = listOf(
            "Uma condição inesperada impediu concluir o carregamento.",
            "Tentar novamente costuma resolver falhas pontuais.",
        ),
    )

    val PerfilTravado = ErroCatalogo(
        id = CodigoErro.PERFIL_TRAVADO.id,
        titulo = "Versão de testes",
        oQueAconteceu = "Esta é uma versão de testes: só o perfil Teste pode ser editado. Nada foi alterado.",
        causas = listOf(
            "Para editar o perfil Teste, entre nele antes.",
            "Os outros perfis ficam bloqueados até a versão normal do app.",
        ),
    )

    val CredenciaisInvalidas = ErroCatalogo(
        id = "KTV-AUTH-001",
        titulo = "E-mail ou senha incorretos",
        oQueAconteceu = "Não foi possível entrar com as credenciais informadas.",
        causas = listOf(
            "O e-mail ou a senha foram digitados incorretamente.",
            "A senha da sua conta Crunchyroll foi alterada recentemente.",
            "Confira se a conta está ativa e tente novamente.",
        ),
    )

    val CodigoExpirado = ErroCatalogo(
        id = "KTV-AUTH-002",
        titulo = "Código expirado",
        oQueAconteceu = "O tempo para confirmar o acesso pelo celular terminou.",
        causas = listOf(
            "Cada código tem validade limitada por segurança.",
            "Gere um novo código e confirme novamente no navegador.",
        ),
    )

    val FalhaAutenticacao = ErroCatalogo(
        id = "KTV-AUTH-003",
        titulo = "Não foi possível entrar",
        oQueAconteceu = "Não foi possível concluir a autenticação com a Crunchyroll.",
        causas = listOf(
            "Instabilidade temporária nos servidores da Crunchyroll.",
            "Verifique a conexão de internet da TV e tente de novo.",
        ),
    )
}

/**
 * R24: Mapeia códigos de erro de autenticação (`KTV-AUTH-*` ou `KTV-*` do Backend)
 * para um [ErroCatalogo] seguro, sem jamais repetir senha ou dados sensíveis.
 */
fun mapearCodigoErroAutenticacao(codigo: String): ErroCatalogo = when (codigo) {
    CatalogoErros.CredenciaisInvalidas.id, "KTV-CR-06" -> CatalogoErros.CredenciaisInvalidas
    CatalogoErros.CodigoExpirado.id, "KTV-NET-02" -> CatalogoErros.CodigoExpirado
    CatalogoErros.SemInternet.id, "KTV-NET-01", "KTV-NET-03" -> CatalogoErros.SemInternet
    CatalogoErros.TempoEsgotado.id -> CatalogoErros.TempoEsgotado
    CatalogoErros.ServidorCrunchyroll.id, "KTV-CR-04", "KTV-CR-03", "KTV-CR-05" -> CatalogoErros.ServidorCrunchyroll
    CatalogoErros.SessaoExpirada.id, "KTV-CR-01" -> CatalogoErros.SessaoExpirada
    CatalogoErros.RegiaoOuAssinatura.id, "KTV-CR-02" -> CatalogoErros.RegiaoOuAssinatura
    "KTV-CR-07" -> CatalogoErros.FalhaAutenticacao
    else -> CatalogoErros.FalhaAutenticacao
}

/**
 * R21 D1: Mapeia qualquer [Throwable] para um [ErroCatalogo] com ID estável,
 * sem nunca expor tokens, cabeçalhos ou dados pessoais no texto final.
 */
fun mapearErroParaCatalogo(erro: Throwable): ErroCatalogo {
    // Percorre a cadeia de causas para achar a exceção mais específica.
    val cadeia = generateSequence(erro) { it.cause }.take(6).toList()

    for (e in cadeia) {
        if (e is ErroDados) return erroDadosParaCatalogo(e)
        when (e) {
            is TimeoutCancellationException,
            is SocketTimeoutException,
            -> return CatalogoErros.TempoEsgotado

            is UnknownHostException,
            is ConnectException,
            is NoRouteToHostException,
            -> return CatalogoErros.SemInternet

            is ErroHttpCrunchyroll -> return when (e.codigoHttp) {
                401 -> CatalogoErros.SessaoExpirada
                403 -> CatalogoErros.RegiaoOuAssinatura
                in 500..599 -> CatalogoErros.ServidorCrunchyroll
                else -> CatalogoErros.ErroInterno
            }

            is JSONException,
            is IllegalArgumentException,
            is NumberFormatException,
            -> return CatalogoErros.DadosInvalidos
        }
    }

    // Inspeciona apenas códigos HTTP conhecidos em exceções genéricas (nunca copia o texto).
    val msg = cadeia.mapNotNull { it.message }.joinToString(" ")
    return when {
        Regex("\\b401\\b").containsMatchIn(msg) -> CatalogoErros.SessaoExpirada
        Regex("\\b403\\b").containsMatchIn(msg) -> CatalogoErros.RegiaoOuAssinatura
        Regex("\\b5\\d{2}\\b").containsMatchIn(msg) -> CatalogoErros.ServidorCrunchyroll
        cadeia.any { it is IOException } -> CatalogoErros.SemInternet
        else -> CatalogoErros.ErroInterno
    }
}

private fun erroDadosParaCatalogo(erro: ErroDados): ErroCatalogo = when (erro.codigo) {
    CodigoErro.PERFIL_RECUSADO -> CatalogoErros.PerfilRecusado
    CodigoErro.PERFIL_TRAVADO -> CatalogoErros.PerfilTravado
    CodigoErro.LOGIN_INVALIDO -> CatalogoErros.CredenciaisInvalidas
    CodigoErro.CODIGO_EXPIRADO -> CatalogoErros.CodigoExpirado
    else -> {
        val statusTexto = erro.status?.let { " (HTTP $it)" }.orEmpty()
        ErroCatalogo(
            id = erro.codigo.id,
            titulo = tituloDeCodigoErro(erro.codigo, erro.status),
            oQueAconteceu = "${erro.codigo.mensagem}$statusTexto",
            causas = causasDeCodigoErro(erro.codigo, erro.status),
        )
    }
}

private fun tituloDeCodigoErro(codigo: CodigoErro, status: Int?): String = when (codigo) {
    CodigoErro.SEM_CONEXAO -> "Sem conexão com a internet"
    CodigoErro.TEMPO_ESGOTADO, CodigoErro.ANILIST_TEMPO -> "Tempo limite esgotado"
    CodigoErro.FALHA_REDE, CodigoErro.ANILIST_INDISPONIVEL -> "Falha de conexão"
    CodigoErro.SESSAO -> "Sessão expirada"
    CodigoErro.NAO_ENCONTRADO -> "Conteúdo não encontrado"
    CodigoErro.LIMITE, CodigoErro.ANILIST_LIMITE -> "Muitos pedidos seguidos"
    CodigoErro.LIMITE_TELAS -> "Limite de telas atingido"
    CodigoErro.SERVIDOR -> "Servidor da Crunchyroll indisponível"
    CodigoErro.RESPOSTA_INVALIDA, CodigoErro.ANILIST_RESPOSTA -> "Resposta inesperada"
    CodigoErro.CLIENTE -> "Falha ao abrir login por código"
    CodigoErro.DADOS_LOCAIS, CodigoErro.CHAVE_INVALIDA -> "Dados inválidos"
    CodigoErro.PERFIL_ATIVO -> "Perfil em uso"
    CodigoErro.PERFIL_RECUSADO -> CatalogoErros.PerfilRecusado.titulo
    CodigoErro.DISPOSITIVO_ATUAL -> "Aparelho em uso"
    CodigoErro.LIMITE_LISTAS -> "Limite de listas atingido"
    CodigoErro.LIMITE_SERIES_LISTA -> "Limite de séries na lista"
    CodigoErro.LIMITE_PERFIS -> "Limite de perfis atingido"
    CodigoErro.ERRO_INTERNO -> if (status != null) "Pedido recusado pelo servidor" else "Falha ao processar ação"
    CodigoErro.PERFIL_TRAVADO, CodigoErro.LOGIN_INVALIDO, CodigoErro.CODIGO_EXPIRADO -> codigo.mensagem
}

private fun causasDeCodigoErro(codigo: CodigoErro, status: Int?): List<String> = when (codigo) {
    CodigoErro.SEM_CONEXAO, CodigoErro.FALHA_REDE, CodigoErro.ANILIST_INDISPONIVEL ->
        CatalogoErros.SemInternet.causas
    CodigoErro.TEMPO_ESGOTADO, CodigoErro.ANILIST_TEMPO ->
        CatalogoErros.TempoEsgotado.causas
    CodigoErro.SESSAO -> CatalogoErros.SessaoExpirada.causas
    CodigoErro.NAO_ENCONTRADO -> listOf(
        "O item foi removido ou mudou de endereço na Crunchyroll.",
        "O conteúdo não está mais disponível na sua região.",
    )
    CodigoErro.LIMITE, CodigoErro.ANILIST_LIMITE -> listOf(
        "Muitas solicitações foram enviadas em um curto intervalo.",
        "Aguarde alguns segundos antes de tentar novamente.",
    )
    CodigoErro.LIMITE_TELAS -> listOf(
        "O número máximo de reproduções simultâneas do plano foi atingido.",
        "Feche o vídeo em outro aparelho e tente de novo.",
    )
    CodigoErro.SERVIDOR -> CatalogoErros.ServidorCrunchyroll.causas
    CodigoErro.RESPOSTA_INVALIDA, CodigoErro.ANILIST_RESPOSTA ->
        CatalogoErros.DadosInvalidos.causas
    CodigoErro.CLIENTE -> listOf(
        "A configuração de autenticação do aplicativo está incompleta.",
        "Use a opção de entrar com e-mail e senha.",
    )
    CodigoErro.DADOS_LOCAIS, CodigoErro.CHAVE_INVALIDA -> listOf(
        "Algum campo obrigatório ficou vazio ou em formato inválido.",
        "Confira os dados informados e tente novamente.",
    )
    CodigoErro.PERFIL_ATIVO -> listOf(
        "O perfil selecionado no momento não pode ser apagado.",
        "Entre em outro perfil antes de excluir este.",
    )
    CodigoErro.PERFIL_RECUSADO -> CatalogoErros.PerfilRecusado.causas
    CodigoErro.DISPOSITIVO_ATUAL -> listOf(
        "Não é possível desativar o aparelho que está em uso.",
        "Use outro aparelho ou encerre a sessão antes.",
    )
    CodigoErro.LIMITE_LISTAS -> listOf(
        "A conta atingiu o máximo de listas personalizadas permitidas.",
        "Apague uma lista antiga para criar outra.",
    )
    CodigoErro.LIMITE_SERIES_LISTA -> listOf(
        "Esta lista atingiu o máximo de séries permitidas.",
        "Remova uma série antes de adicionar outra.",
    )
    CodigoErro.LIMITE_PERFIS -> listOf(
        "Todos os espaços de perfil da assinatura já estão ocupados.",
        "Apague um perfil existente para liberar espaço.",
    )
    CodigoErro.ERRO_INTERNO -> if (status != null) {
        listOf(
            "A Crunchyroll recusou a operação com o código HTTP $status.",
            "Os dados enviados podem estar em conflito ou fora do padrão aceito.",
        )
    } else {
        CatalogoErros.ErroInterno.causas
    }
    CodigoErro.PERFIL_TRAVADO, CodigoErro.LOGIN_INVALIDO, CodigoErro.CODIGO_EXPIRADO ->
        CatalogoErros.ErroInterno.causas
}

/**
 * R21 D1 (pick-ui-library: base-ui -> dialog de erro acessível com focus trap):
 * Popup único de erro com título, ID estável, o que aconteceu, principais causas (2-3 itens)
 * e botões "Tentar de novo" (foco inicial) e "Fechar".
 */
@Composable
fun PopupErroTV(
    erro: ErroCatalogo,
    focoTentar: FocusRequester,
    aoTentar: () -> Unit,
    aoFechar: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val progresso = remember { Animatable(0f) }
    LaunchedEffect(erro.id) {
        progresso.snapTo(0f)
        progresso.animateTo(1f, tween(200, easing = CurvaMovimento))
    }
    val focoFechar = remember { FocusRequester() }
    val forma = RoundedCornerShape(Formas.painel)

    BackHandler(enabled = true) {
        aoFechar()
    }

    Box(
        modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.62f * progresso.value))
            .testTag("erro:popup"),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .width(480.dp)
                .graphicsLayer {
                    val p = progresso.value
                    alpha = p
                    val s = 0.96f + 0.04f * p
                    scaleX = s
                    scaleY = s
                }
                .clip(forma)
                .background(Cores.vidroPainel)
                .border(1.dp, Color.White.copy(alpha = 0.18f), forma)
                .padding(horizontal = 26.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Texto(
                    texto = erro.titulo,
                    estilo = Textos.tituloFileira.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold),
                    cor = Cores.texto,
                    modifier = Modifier.weight(1f).padding(end = 12.dp),
                )
                Box(
                    Modifier
                        .testTag("erro:id")
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.White.copy(alpha = 0.12f))
                        .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Texto(
                        texto = erro.id,
                        estilo = Textos.metaDestaque.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                        cor = Cores.texto,
                    )
                }
            }

            Texto(
                texto = erro.oQueAconteceu,
                estilo = Textos.sinopseDestaque.copy(fontSize = 13.5.sp, lineHeight = 19.sp),
                cor = Color.White.copy(alpha = 0.85f),
            )

            Spacer(Modifier.height(2.dp))

            Texto(
                texto = "Principais causas",
                estilo = Textos.botao.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                cor = Cores.texto72,
            )

            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                erro.causas.take(3).forEach { causa ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Texto(
                            texto = "•",
                            estilo = Textos.sinopseDestaque.copy(fontSize = 13.sp),
                            cor = Cores.destaque,
                        )
                        Texto(
                            texto = causa,
                            estilo = Textos.sinopseDestaque.copy(fontSize = 12.5.sp, lineHeight = 17.sp),
                            cor = Cores.texto72,
                        )
                    }
                }
            }

            erro.detalhe?.let { detalhe ->
                Texto(
                    texto = "Detalhe: $detalhe",
                    estilo = Textos.sinopseDestaque.copy(fontSize = 12.sp, lineHeight = 16.sp),
                    cor = Cores.texto60,
                    modifier = Modifier.testTag("erro:detalhe"),
                )
            }

            Spacer(Modifier.height(8.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BotaoTV(
                    texto = "Tentar de novo",
                    aoClicar = aoTentar,
                    foco = focoTentar,
                    testTag = "erro:tentar",
                    larguraMinima = 170.dp,
                    altura = 34.dp,
                    modifier = Modifier.onPreviewKeyEvent { evento ->
                        if (evento.type == KeyEventType.KeyDown) {
                            when (evento.key) {
                                Key.DirectionRight -> {
                                    focoFechar.tentarFocar()
                                    true
                                }
                                Key.DirectionLeft, Key.DirectionUp, Key.DirectionDown -> true
                                else -> false
                            }
                        } else false
                    },
                )
                BotaoTV(
                    texto = "Fechar",
                    aoClicar = aoFechar,
                    foco = focoFechar,
                    testTag = "erro:fechar",
                    larguraMinima = 120.dp,
                    altura = 34.dp,
                    modifier = Modifier.onPreviewKeyEvent { evento ->
                        if (evento.type == KeyEventType.KeyDown) {
                            when (evento.key) {
                                Key.DirectionLeft -> {
                                    focoTentar.tentarFocar()
                                    true
                                }
                                Key.DirectionRight, Key.DirectionUp, Key.DirectionDown -> true
                                else -> false
                            }
                        } else false
                    },
                )
            }
        }
    }
}
