package dev.krunchytv.tv.dados

import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import androidx.tvprovider.media.tv.TvContractCompat
import androidx.tvprovider.media.tv.WatchNextProgram
import android.content.Intent
import java.util.concurrent.ConcurrentHashMap

/** Publica a retomada do perfil atual no provedor local da TV. */
interface PublicacaoWatchNext {
    suspend fun atualizar(episodioId: String)
    suspend fun aoSairDoPlayer(episodioId: String)
}

object AcessoWatchNext {
    @Volatile var publicador: PublicacaoWatchNext? = null
}

class PublicadorWatchNext(
    private val contexto: Context,
    private val repositorio: Repositorio,
    private val agora: () -> Long = System::currentTimeMillis,
) : PublicacaoWatchNext {
    private val animePorEpisodio = ConcurrentHashMap<String, String>()

    /** Gancho de abertura; o chamador pode invocar em escopo de coroutine. */
    suspend fun aoAbrirApp() = sincronizar()

    /** Gancho de troca: limpa os cards existentes antes de publicar o perfil novo. */
    suspend fun aoTrocarPerfil() {
        limparPerfilAnterior()
        sincronizar()
    }

    /** Gancho para salvarProgresso e saída do player. */
    override suspend fun aoSairDoPlayer(episodioId: String) { atualizar(episodioId) }

    suspend fun sincronizar() {
        var inseridos = 0
        var atualizados = 0
        var removidos = 0
        var ocultos = 0
        try {
            if (contexto.checkSelfPermission("com.android.providers.tv.permission.WRITE_EPG_DATA") != PackageManager.PERMISSION_GRANTED) {
                Log.i("KrunchyTV", "Watch Next sync: ignorada; WRITE_EPG_DATA indisponível")
                return
            }
            val existentes = existentes()
            val itens = repositorio.continuar()
            val idsAtuais = itens.map { it.episodio.id }.toSet()
            animePorEpisodio.clear()
            itens.forEach { item ->
                animePorEpisodio[item.episodio.id] = item.anime.id
                item.episodio.outrosIds.forEach { animePorEpisodio[it] = item.anime.id }
            }
            existentes.filterKeys { it !in idsAtuais }.values.forEach {
                contexto.contentResolver.delete(TvContractCompat.buildWatchNextProgramUri(it.rowId), null, null)
                removidos++
            }
            itens.forEach { item ->
                val id = item.episodio.id
                val linha = existentes[id]
                // browsable=false significa que a pessoa removeu o card na tela inicial.
                if (decidirAcaoWatchNext(linha?.browsable, true) == AcaoWatchNext.PRESERVAR_REMOVIDO) {
                    ocultos++
                    return@forEach
                }
                val programa = mapear(item)
                if (linha == null) {
                    if (contexto.contentResolver.insert(TvContractCompat.WatchNextPrograms.CONTENT_URI, programa.toContentValues()) != null) inseridos++
                } else {
                    if (contexto.contentResolver.update(TvContractCompat.buildWatchNextProgramUri(linha.rowId), programa.toContentValues(), null, null) > 0) atualizados++
                }
            }
            Log.i("KrunchyTV", "Watch Next sync: inseridos=$inseridos atualizados=$atualizados removidos=$removidos ocultos=$ocultos")
            registrarLinhasSeguras()
        } catch (erro: Exception) {
            Log.i("KrunchyTV", "Watch Next sync: erro=${erro.javaClass.simpleName}; inseridos=$inseridos atualizados=$atualizados removidos=$removidos")
            Log.w("KrunchyTV", "Falha no provider Watch Next (${erro.javaClass.simpleName})")
        }
    }

    override suspend fun atualizar(episodioId: String) {
        var inseridos = 0
        var atualizados = 0
        var removidos = 0
        var ocultos = 0
        try {
            if (contexto.checkSelfPermission("com.android.providers.tv.permission.WRITE_EPG_DATA") != PackageManager.PERMISSION_GRANTED) {
                Log.i("KrunchyTV", "Watch Next sync: ignorada; WRITE_EPG_DATA indisponível")
                return
            }
            val existentes = existentes()
            val itens = repositorio.continuar()
            val item = itens.firstOrNull { it.episodio.id == episodioId || episodioId in it.episodio.outrosIds }
                ?: animePorEpisodio[episodioId]?.let { animeId -> itens.firstOrNull { it.anime.id == animeId } }
            val linha = existentes[episodioId] ?: item?.let { existentes[it.episodio.id] }
            val itemAtual = item != null && (item.episodio.id == episodioId || episodioId in item.episodio.outrosIds)
            val proximo = item != null && !itemAtual
            when {
                item == null && linha != null -> {
                    contexto.contentResolver.delete(TvContractCompat.buildWatchNextProgramUri(linha.rowId), null, null)
                    removidos++
                }
                item != null && linha?.browsable == false -> ocultos++
                item != null && linha == null -> {
                    if (contexto.contentResolver.insert(TvContractCompat.WatchNextPrograms.CONTENT_URI, mapear(item, proximo).toContentValues()) != null) inseridos++
                }
                item != null -> {
                    if (contexto.contentResolver.update(TvContractCompat.buildWatchNextProgramUri(linha!!.rowId), mapear(item, proximo).toContentValues(), null, null) > 0) atualizados++
                }
            }
            if (item == null) animePorEpisodio.remove(episodioId)
            else {
                if (item.episodio.id != episodioId) animePorEpisodio.remove(episodioId)
                animePorEpisodio[item.episodio.id] = item.anime.id
                item.episodio.outrosIds.forEach { animePorEpisodio[it] = item.anime.id }
            }
            Log.i("KrunchyTV", "Watch Next sync: inseridos=$inseridos atualizados=$atualizados removidos=$removidos ocultos=$ocultos")
            registrarLinhasSeguras()
        } catch (erro: Exception) {
            Log.i("KrunchyTV", "Watch Next sync: erro=${erro.javaClass.simpleName}; inseridos=$inseridos atualizados=$atualizados removidos=$removidos")
            Log.w("KrunchyTV", "Falha no provider Watch Next (${erro.javaClass.simpleName})")
        }
    }

    fun remover(episodioId: String) = silencioso("remover") {
        existentes()[episodioId]?.let { apagar(it.rowId) }
    }

    /** Chamar imediatamente depois de trocar perfil; os ids expostos ao provider são só episódio. */
    fun limparPerfilAnterior() = silencioso("limpar perfil") {
        existentes().values.forEach { apagar(it.rowId) }
        animePorEpisodio.clear()
    }

    private data class Linha(val rowId: Long, val browsable: Boolean)

    private fun existentes(): Map<String, Linha> {
        val mapa = linkedMapOf<String, Linha>()
        contexto.contentResolver.query(
            TvContractCompat.WatchNextPrograms.CONTENT_URI,
            arrayOf(TvContractCompat.WatchNextPrograms._ID, TvContractCompat.WatchNextPrograms.COLUMN_INTERNAL_PROVIDER_ID, TvContractCompat.WatchNextPrograms.COLUMN_BROWSABLE),
            null, null, null,
        )?.use { cursor ->
            val idCol = cursor.getColumnIndex(TvContractCompat.WatchNextPrograms._ID)
            val providerCol = cursor.getColumnIndex(TvContractCompat.WatchNextPrograms.COLUMN_INTERNAL_PROVIDER_ID)
            val browsableCol = cursor.getColumnIndex(TvContractCompat.WatchNextPrograms.COLUMN_BROWSABLE)
            while (cursor.moveToNext()) {
                val providerId = cursor.getString(providerCol) ?: continue
                mapa[providerId] = Linha(cursor.getLong(idCol), cursor.getInt(browsableCol) != 0)
            }
        }
        return mapa
    }

    /** Dump útil para diagnóstico sem registrar parâmetros de URL, IDs ou credenciais. */
    private fun registrarLinhasSeguras() {
        val projection = arrayOf(
            TvContractCompat.WatchNextPrograms.COLUMN_INTERNAL_PROVIDER_ID,
            TvContractCompat.WatchNextPrograms.COLUMN_WATCH_NEXT_TYPE,
            TvContractCompat.PreviewPrograms.COLUMN_TYPE,
            TvContractCompat.WatchNextPrograms.COLUMN_TITLE,
            TvContractCompat.WatchNextPrograms.COLUMN_EPISODE_TITLE,
            TvContractCompat.WatchNextPrograms.COLUMN_SEASON_DISPLAY_NUMBER,
            TvContractCompat.WatchNextPrograms.COLUMN_EPISODE_DISPLAY_NUMBER,
            TvContractCompat.WatchNextPrograms.COLUMN_DURATION_MILLIS,
            TvContractCompat.WatchNextPrograms.COLUMN_LAST_PLAYBACK_POSITION_MILLIS,
            TvContractCompat.WatchNextPrograms.COLUMN_LAST_ENGAGEMENT_TIME_UTC_MILLIS,
            TvContractCompat.WatchNextPrograms.COLUMN_POSTER_ART_URI,
            TvContractCompat.WatchNextPrograms.COLUMN_POSTER_ART_ASPECT_RATIO,
            TvContractCompat.WatchNextPrograms.COLUMN_INTENT_URI,
            TvContractCompat.WatchNextPrograms.COLUMN_BROWSABLE,
        )
        contexto.contentResolver.query(TvContractCompat.WatchNextPrograms.CONTENT_URI, projection, null, null, null)?.use { cursor ->
            val campos = projection.map { cursor.getColumnIndex(it) }
            while (cursor.moveToNext()) {
                fun valor(indice: Int): String = if (indice >= 0 && !cursor.isNull(indice)) cursor.getString(indice) else ""
                fun uriSeguro(raw: String): String = runCatching {
                    Uri.parse(raw).let { "${it.scheme ?: ""}://${it.authority ?: ""}" }
                }.getOrDefault("inválido")
                Log.i(
                    "KrunchyTV",
                    "Watch Next row: id=${valor(campos[0]).isNotBlank()} watchNext=${valor(campos[1])} type=${valor(campos[2])} " +
                        "title=${valor(campos[3])} episode=${valor(campos[4])} season=${valor(campos[5])} episodeNumber=${valor(campos[6])} " +
                        "durationMs=${valor(campos[7])} positionMs=${valor(campos[8])} engagementMs=${valor(campos[9])} " +
                        "poster=${uriSeguro(valor(campos[10]))} posterAspect=${valor(campos[11])} " +
                        "intent=${uriSeguro(valor(campos[12]))} browsable=${valor(campos[13])}",
                )
            }
        }
    }

    internal fun mapear(item: Continuar, proximo: Boolean = false): WatchNextProgram {
        val episodio = item.episodio
        val tempo = episodio.duracaoSeg.coerceAtLeast(0) * 1000L
        val posicao = episodio.progressoSeg.coerceAtLeast(0) * 1000L
        val tipo = if (proximo || episodio.terminado) TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_NEXT
        else TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE
        val linhaEp = "T${episodio.temporada} E${episodio.numero} · ${episodio.titulo}"
        return WatchNextProgram.Builder()
            .setType(TvContractCompat.WatchNextPrograms.TYPE_TV_EPISODE)
            .setWatchNextType(tipo)
            .setTitle(item.anime.titulo)
            .setEpisodeTitle(linhaEp)
            .setSeasonNumber(episodio.temporada)
            .setEpisodeNumber(episodio.numero)
            .setPosterArtUri(Uri.parse(episodio.miniatura))
            .setPosterArtAspectRatio(TvContractCompat.WatchNextPrograms.ASPECT_RATIO_16_9)
            .setDurationMillis(tempo.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
            .setLastPlaybackPositionMillis(posicao.coerceAtMost(tempo).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
            .setLastEngagementTimeUtcMillis(agora())
            .setInternalProviderId(episodio.id)
            .setIntent(Intent(Intent.ACTION_VIEW, Uri.parse("krunchytv://assistir?episodio=${Uri.encode(episodio.id)}")).setClass(contexto, dev.krunchytv.tv.MainActivity::class.java))
            .build()
    }

    private fun apagar(rowId: Long) {
        contexto.contentResolver.delete(TvContractCompat.buildWatchNextProgramUri(rowId), null, null)
    }

    private inline fun <T> silencioso(acao: String, bloco: () -> T): T? = try {
        if (contexto.checkSelfPermission("com.android.providers.tv.permission.WRITE_EPG_DATA") != PackageManager.PERMISSION_GRANTED) return null
        bloco()
    } catch (erro: Exception) {
        Log.w("WatchNext", "Falha ao $acao no provedor de TV (${erro.javaClass.simpleName})")
        null
    }
}

internal enum class AcaoWatchNext { INSERIR_OU_ATUALIZAR, REMOVER, PRESERVAR_REMOVIDO }

/** Decisão pura para reconciliar o snapshot do app com o que ainda existe no provedor. */
internal fun decidirAcaoWatchNext(browsable: Boolean?, estaNoContinuar: Boolean): AcaoWatchNext = when {
    browsable == false && estaNoContinuar -> AcaoWatchNext.PRESERVAR_REMOVIDO
    !estaNoContinuar -> AcaoWatchNext.REMOVER
    else -> AcaoWatchNext.INSERIR_OU_ATUALIZAR
}
