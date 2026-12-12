package app.samedream.server.storage

import app.samedream.core.level.LevelCodec
import app.samedream.core.level.LevelPackV1
import app.samedream.protocol.CommunityLevelSummary
import app.samedream.protocol.GlobalStats
import java.security.MessageDigest
import java.sql.Connection
import java.sql.DriverManager
import java.util.UUID

class CommunityLevelStore(dbPath: String = "samedream_levels.db") {

    private val jdbcUrl = "jdbc:sqlite:$dbPath"

    init {
        withConnection { conn ->
            conn.createStatement().use { st ->
                st.execute(
                    """
                    CREATE TABLE IF NOT EXISTS community_levels (
                        level_code TEXT PRIMARY KEY,
                        level_json TEXT NOT NULL,
                        edit_key_hash TEXT NOT NULL,
                        play_count INTEGER NOT NULL DEFAULT 0,
                        clear_count INTEGER NOT NULL DEFAULT 0,
                        likes INTEGER NOT NULL DEFAULT 0,
                        created_at INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                st.execute(
                    """
                    CREATE TABLE IF NOT EXISTS global_stats (
                        metric_key TEXT PRIMARY KEY,
                        count INTEGER NOT NULL DEFAULT 0,
                        updated_at INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
            }
        }
    }

    fun getGlobalStats(): GlobalStats = withConnection { conn ->
        readGlobalStats(conn)
    }

    fun incrementGlobalStat(metricKey: String): GlobalStats = withConnection { conn ->
        val now = System.currentTimeMillis()
        conn.prepareStatement(
            """
            INSERT INTO global_stats(metric_key, count, updated_at)
            VALUES (?, 1, ?)
            ON CONFLICT(metric_key) DO UPDATE SET count = count + 1, updated_at = excluded.updated_at
            """.trimIndent()
        ).use { ps ->
            ps.setString(1, metricKey)
            ps.setLong(2, now)
            ps.executeUpdate()
        }
        readGlobalStats(conn)
    }

    private fun readGlobalStats(conn: Connection): GlobalStats {
        val counts = mutableMapOf<String, Long>()
        conn.createStatement().use { st ->
            st.executeQuery("SELECT metric_key, count FROM global_stats").use { rs ->
                while (rs.next()) {
                    counts[rs.getString(1)] = rs.getLong(2)
                }
            }
        }
        return GlobalStats(
            pageViews = counts["page_views"] ?: 0L,
            totalMatches = counts["total_matches"] ?: 0L,
            agentVisits = counts["agent_visits"] ?: 0L,
        )
    }

    fun publish(level: LevelPackV1): Pair<String, String> {
        val code = "LV-" + UUID.randomUUID().toString().replace("-", "").take(4).uppercase()
        val editKey = UUID.randomUUID().toString().replace("-", "")
        val hash = sha256(editKey)
        val json = LevelCodec.encode(level.copy(meta = level.meta.copy(levelId = code)))
        val now = System.currentTimeMillis()
        withConnection { conn ->
            conn.prepareStatement(
                "INSERT INTO community_levels(level_code, level_json, edit_key_hash, created_at) VALUES (?, ?, ?, ?)"
            ).use { ps ->
                ps.setString(1, code)
                ps.setString(2, json)
                ps.setString(3, hash)
                ps.setLong(4, now)
                ps.executeUpdate()
            }
        }
        return code to editKey
    }

    fun getLevel(code: String): LevelPackV1? = withConnection { conn ->
        conn.prepareStatement("SELECT level_json FROM community_levels WHERE level_code = ?").use { ps ->
            ps.setString(1, code.uppercase())
            ps.executeQuery().use { rs ->
                if (rs.next()) LevelCodec.decodeAndValidate(rs.getString(1)).getOrNull() else null
            }
        }
    }

    fun listSummaries(limit: Int = 50): List<CommunityLevelSummary> = withConnection { conn ->
        val out = mutableListOf<CommunityLevelSummary>()
        conn.prepareStatement(
            "SELECT level_code, level_json, play_count, clear_count, likes, created_at FROM community_levels ORDER BY likes DESC, created_at DESC LIMIT ?"
        ).use { ps ->
            ps.setInt(1, limit.coerceIn(1, 100))
            ps.executeQuery().use { rs ->
                while (rs.next()) {
                    val level = LevelCodec.decodeAndValidate(rs.getString(2)).getOrNull() ?: continue
                    out += CommunityLevelSummary(
                        levelCode = rs.getString(1),
                        meta = level.meta,
                        playCount = rs.getInt(3),
                        clearCount = rs.getInt(4),
                        likes = rs.getInt(5),
                        createdAtEpochMs = rs.getLong(6),
                    )
                }
            }
        }
        out
    }

    fun recordPlay(code: String, cleared: Boolean) = withConnection { conn ->
        val sql = if (cleared) {
            "UPDATE community_levels SET play_count = play_count + 1, clear_count = clear_count + 1 WHERE level_code = ?"
        } else {
            "UPDATE community_levels SET play_count = play_count + 1 WHERE level_code = ?"
        }
        conn.prepareStatement(sql).use { ps ->
            ps.setString(1, code.uppercase())
            ps.executeUpdate()
        }
    }

    fun like(code: String): Boolean = withConnection { conn ->
        conn.prepareStatement("UPDATE community_levels SET likes = likes + 1 WHERE level_code = ?").use { ps ->
            ps.setString(1, code.uppercase())
            ps.executeUpdate() > 0
        }
    }

    fun deleteWithEditKey(code: String, editKey: String): Boolean = withConnection { conn ->
        conn.prepareStatement("DELETE FROM community_levels WHERE level_code = ? AND edit_key_hash = ?").use { ps ->
            ps.setString(1, code.uppercase())
            ps.setString(2, sha256(editKey))
            ps.executeUpdate() > 0
        }
    }

    private fun <T> withConnection(block: (Connection) -> T): T =
        DriverManager.getConnection(jdbcUrl).use(block)

    private fun sha256(input: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray())
            .joinToString("") { "%02x".format(it) }
}
