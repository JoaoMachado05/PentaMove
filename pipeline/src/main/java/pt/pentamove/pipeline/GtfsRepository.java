package pt.pentamove.pipeline;

import com.fasterxml.jackson.databind.node.ObjectNode;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDate;
import java.util.Optional;

/**
 * Estado dos feeds e registo dos erros (tabelas gtfs_feeds e gtfs_rejections, migração V7 do backend).
 * O backend mostra-as em GET /api/gtfs/feeds e GET /api/gtfs/rejections.
 */
public class GtfsRepository {

    public record ActiveFeed(String feedId, LocalDate feedDate, String sha256) {
    }

    private final DataSource dataSource;

    public GtfsRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public Optional<ActiveFeed> activeFeed(String source) {
        String sql = "SELECT feed_id, feed_date, sha256 FROM gtfs_feeds WHERE source = ? AND status = 'ACTIVE' "
                + "ORDER BY feed_date DESC, finished_at DESC LIMIT 1";
        try (Connection c = dataSource.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, source);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(new ActiveFeed(rs.getString(1), rs.getDate(2).toLocalDate(), rs.getString(3)))
                        : Optional.empty();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Base de dados indisponível: " + e.getMessage(), e);
        }
    }

    /** Novo feed recebido (ou repetido depois de uma falha): fica RECEIVING até ao FEED_END. */
    public void startFeed(FeedName feed, String sha256, long sizeBytes, String status, String message) {
        String sql = """
                INSERT INTO gtfs_feeds (feed_id, source, feed_date, sha256, size_bytes, status, message, received_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, now())
                ON CONFLICT (feed_id) DO UPDATE SET sha256 = EXCLUDED.sha256, size_bytes = EXCLUDED.size_bytes,
                    status = EXCLUDED.status, message = EXCLUDED.message, received_at = now(), finished_at = NULL,
                    records = NULL, invalid_records = NULL, corrected_records = NULL, published_file = NULL
                """;
        update(sql, ps -> {
            ps.setString(1, feed.feedId());
            ps.setString(2, feed.source());
            ps.setDate(3, Date.valueOf(feed.feedDate()));
            ps.setString(4, sha256);
            ps.setLong(5, sizeBytes);
            ps.setString(6, status);
            ps.setString(7, message);
        });
        if (!"RECEIVING".equals(status)) {
            update("UPDATE gtfs_feeds SET finished_at = now() WHERE feed_id = ?", ps -> ps.setString(1, feed.feedId()));
        }
    }

    public void finishFeed(FeedPublisher.Result r) {
        String sql = """
                UPDATE gtfs_feeds SET status = ?, message = ?, records = ?, invalid_records = ?, corrected_records = ?,
                    published_file = ?, finished_at = now() WHERE feed_id = ?
                """;
        update(sql, ps -> {
            ps.setString(1, r.status().name());
            ps.setString(2, r.message());
            ps.setInt(3, r.records());
            ps.setInt(4, r.invalid());
            ps.setInt(5, r.corrected());
            if (r.publishedFile() == null) ps.setNull(6, Types.VARCHAR);
            else ps.setString(6, r.publishedFile());
            ps.setString(7, r.feedId());
        });
        if (r.status() == FeedPublisher.Status.ACTIVE) {
            update("UPDATE gtfs_feeds SET status = 'SUPERSEDED' WHERE source = ? AND status = 'ACTIVE' AND feed_id <> ?", ps -> {
                ps.setString(1, r.source());
                ps.setString(2, r.feedId());
            });
        }
    }

    public void markIncomplete(String feedId, String message) {
        update("UPDATE gtfs_feeds SET status = 'INCOMPLETE', message = ?, finished_at = now() WHERE feed_id = ? AND status = 'RECEIVING'",
                ps -> {
                    ps.setString(1, message);
                    ps.setString(2, feedId);
                });
    }

    /** Ao arrancar: feeds que ficaram a meio (o pipeline parou) passam a INCOMPLETE. */
    public int abandonReceiving() {
        return update("UPDATE gtfs_feeds SET status = 'INCOMPLETE', message = 'O pipeline parou a meio do feed', "
                + "finished_at = now() WHERE status = 'RECEIVING'", ps -> { });
    }

    public void saveRejection(ObjectNode r) {
        String sql = """
                INSERT INTO gtfs_rejections (message_id, feed_id, source, failed_at, source_topic, file, line, record_id,
                    reason_code, reason, original)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (message_id) DO NOTHING
                """;
        update(sql, ps -> {
            ps.setString(1, r.path("messageId").asText());
            ps.setString(2, r.path("feedId").asText());
            ps.setString(3, r.path("source").asText(""));
            ps.setString(4, r.path("failedAt").asText());
            ps.setString(5, r.path("sourceTopic").asText(""));
            ps.setString(6, r.hasNonNull("file") ? r.get("file").asText() : null);
            if (r.hasNonNull("line")) ps.setInt(7, r.get("line").asInt());
            else ps.setNull(7, Types.INTEGER);
            ps.setString(8, r.hasNonNull("recordId") ? r.get("recordId").asText() : null);
            ps.setString(9, r.path("reasonCode").asText());
            ps.setString(10, r.path("reason").asText());
            ps.setString(11, r.has("original") ? Messages.write((ObjectNode) r.get("original")) : null);
        });
    }

    private interface Binder {
        void bind(PreparedStatement ps) throws SQLException;
    }

    private int update(String sql, Binder binder) {
        try (Connection c = dataSource.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            binder.bind(ps);
            return ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Base de dados indisponível: " + e.getMessage(), e);
        }
    }
}
