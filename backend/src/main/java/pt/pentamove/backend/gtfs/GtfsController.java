package pt.pentamove.backend.gtfs;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * Consulta (só leitura) do que o pipeline GTFS fez: feeds recebidos e erros registados.
 * Quem escreve estas tabelas é o serviço pipeline (Importação, Publicação e Registo de Erros GTFS).
 *   GET /api/gtfs/feeds
 *   GET /api/gtfs/rejections?feedId=DEMO-2026-12-06
 */
@RestController
@RequestMapping("/api/gtfs")
public class GtfsController {

    private final JdbcTemplate jdbc;

    public GtfsController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/feeds")
    public List<Map<String, Object>> feeds() {
        return jdbc.queryForList("""
                SELECT feed_id AS "feedId", source, CAST(feed_date AS VARCHAR) AS "feedDate", status,
                       records, invalid_records AS "invalidRecords", corrected_records AS "correctedRecords",
                       published_file AS "publishedFile", message,
                       CAST(received_at AS VARCHAR) AS "receivedAt", CAST(finished_at AS VARCHAR) AS "finishedAt"
                FROM gtfs_feeds ORDER BY received_at DESC""");
    }

    @GetMapping("/rejections")
    public List<Map<String, Object>> rejections(@RequestParam(required = false) String feedId) {
        String sql = """
                SELECT feed_id AS "feedId", failed_at AS "failedAt", file, line, record_id AS "recordId",
                       reason_code AS "reasonCode", reason, CAST(rejected_at AS VARCHAR) AS "rejectedAt"
                FROM gtfs_rejections %s ORDER BY id DESC LIMIT 200""";
        return feedId == null || feedId.isBlank()
                ? jdbc.queryForList(sql.formatted(""))
                : jdbc.queryForList(sql.formatted("WHERE feed_id = ?"), feedId);
    }
}
