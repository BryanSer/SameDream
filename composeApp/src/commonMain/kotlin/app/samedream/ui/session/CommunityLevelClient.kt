package app.samedream.ui.session

import app.samedream.core.level.LevelCodec
import app.samedream.core.level.LevelPackV1
import app.samedream.protocol.CommunityLevelSummary
import app.samedream.protocol.GlobalStats
import app.samedream.protocol.PublishLevelRequest
import app.samedream.protocol.PublishLevelResponse
import app.samedream.protocol.StatsEventRequest
import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*

class CommunityLevelClient {
    private val http = HttpClient {
        install(ContentNegotiation) { json(LevelCodec.json) }
    }

    suspend fun listCommunityLevels(serverBaseUrl: String): Result<List<CommunityLevelSummary>> = runCatching {
        val base = serverBaseUrl.trimEnd('/')
        val res = http.get("$base/api/levels/community")
        if (!res.status.isSuccess()) error("无法拉取社区广场，请稍后重试")
        res.body<List<CommunityLevelSummary>>()
    }

    suspend fun getCommunityLevel(serverBaseUrl: String, levelCode: String): Result<LevelPackV1> = runCatching {
        val base = serverBaseUrl.trimEnd('/')
        val code = levelCode.trim().uppercase()
        val res = http.get("$base/api/levels/community/$code")
        if (!res.status.isSuccess()) {
            error("未找到该关卡码或网络异常")
        }
        res.body<LevelPackV1>()
    }

    suspend fun publishLevel(serverBaseUrl: String, pack: LevelPackV1): Result<PublishLevelResponse> = runCatching {
        val base = serverBaseUrl.trimEnd('/')
        val res = http.post("$base/api/levels/publish") {
            contentType(ContentType.Application.Json)
            setBody(PublishLevelRequest(level = pack))
        }
        if (!res.status.isSuccess()) {
            error("发布未通过验关或网络繁忙，请稍后再试")
        }
        res.body<PublishLevelResponse>()
    }

    suspend fun getGlobalStats(serverBaseUrl: String): Result<GlobalStats> = runCatching {
        val base = serverBaseUrl.trimEnd('/')
        val res = http.get("$base/api/stats")
        if (!res.status.isSuccess()) error("无法拉取全局统计")
        res.body<GlobalStats>()
    }

    suspend fun recordStatsEvent(serverBaseUrl: String, event: String): Result<GlobalStats> = runCatching {
        val base = serverBaseUrl.trimEnd('/')
        val res = http.post("$base/api/stats/event") {
            contentType(ContentType.Application.Json)
            setBody(StatsEventRequest(event = event))
        }
        if (!res.status.isSuccess()) error("统计上报失败")
        res.body<GlobalStats>()
    }
}
