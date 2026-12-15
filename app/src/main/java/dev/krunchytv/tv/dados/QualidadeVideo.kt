package dev.krunchytv.tv.dados

/**
 * Seleção de qualidade de vídeo para o player Media3, sem tocar em DRM.
 *
 * Como ligar no `ControleFaixasPlayer` (ui/Player.kt, R18-7):
 * 1. `qualidadesDisponiveis`: leia as faixas de vídeo de `player.currentTracks.groups`
 *    (tipo `C.TRACK_TYPE_VIDEO`), pegando `Format.height` de cada faixa e usando
 *    [SeletorQualidade.rotulo]. A primeira opção é [SeletorQualidade.AUTOMATICA].
 * 2. `selecionarQualidade(qualidade)`: chame [SeletorQualidade.escolher] com as faixas
 *    atuais e fixe a faixa escolhida com `TrackSelectionOverride` (ver
 *    `parametrosDeQualidade` em ui/PlayerReal.kt). Limite de tamanho ou de bitrate não serve:
 *    é só um teto, e o ABR continua trocando de faixa abaixo dele.
 *    Para "Automática", remova os overrides de vídeo.
 * 3. `qualidadeAtual`: o `Format.height` da faixa selecionada
 *    (`player.trackSelectionParameters` ou `player.videoFormat`).
 * 4. `infoReproducao`: só leitura de `player.videoFormat` (resolução, taxa de bits,
 *    codec) e de `player.videoDecoderCounters` (quadros perdidos, buffer).
 *
 * O `MediaDrm`, a licença Widevine e o `DrmSessionManager` NÃO entram aqui: a seleção
 * de faixa é independente do DRM e não muda a licença.
 */
data class FaixaVideo(
    val altura: Int,
    val largura: Int? = null,
    val bitrate: Int? = null,
    val codec: String? = null,
)

object SeletorQualidade {
    const val AUTOMATICA = "Automática"

    fun rotulo(faixa: FaixaVideo): String = "${faixa.altura}p"

    /**
     * Faixa a fixar para a qualidade pedida: a maior que não passe da altura, ou a menor
     * disponível se pedirem abaixo do que existe. Em [AUTOMATICA], devolve a maior só
     * como referência de rótulo; no Media3, "Automática" é limpar os limites e deixar o ABR.
     */
    fun escolher(faixas: List<FaixaVideo>, qualidade: String): FaixaVideo? {
        if (faixas.isEmpty()) return null
        val alvo = qualidade.removeSuffix("p").toIntOrNull()
        if (alvo == null) return faixas.maxByOrNull { it.altura }
        return faixas.filter { it.altura <= alvo }.maxByOrNull { it.altura }
            ?: faixas.minByOrNull { it.altura }
    }
}
