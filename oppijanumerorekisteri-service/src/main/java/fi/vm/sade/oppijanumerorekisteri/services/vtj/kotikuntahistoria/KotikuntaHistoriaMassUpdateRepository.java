package fi.vm.sade.oppijanumerorekisteri.services.vtj.kotikuntahistoria;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Map;

@RequiredArgsConstructor
class KotikuntaHistoriaMassUpdateRepository {
    static final String RUN_NAME = "vainajat-2005-2023";

    private static final String ELIGIBLE_HENKILO = """
            h.syntymaaika >= DATE '2005-01-01'
            AND h.kuolinpaiva < DATE '2024-01-01'
            AND h.hetu IS NOT NULL
            AND h.yksiloityvtj = true
            """;

    private final JdbcTemplate jdbc;

    record Target(long henkiloId, String hetu) {
    }

    enum Status {
        UPDATED, MISSING, NO_HISTORY, INVALID, SKIPPED
    }

    boolean isComplete() {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM kotikunta_historia_mass_update
                    WHERE ajo = ? AND henkilo_id IS NULL AND status = 'COMPLETED'
                )
                """, Boolean.class, RUN_NAME));
    }

    int initialize() {
        return jdbc.update("""
                WITH new_run AS (
                    INSERT INTO kotikunta_historia_mass_update (ajo, status)
                    VALUES (?, 'RUNNING')
                    ON CONFLICT (ajo, henkilo_id) DO NOTHING
                    RETURNING ajo
                )
                INSERT INTO kotikunta_historia_mass_update (ajo, henkilo_id, status)
                SELECT new_run.ajo, h.id, 'PENDING'
                FROM henkilo h CROSS JOIN new_run
                WHERE %s
                """.formatted(ELIGIBLE_HENKILO), RUN_NAME);
    }

    List<Target> findPending(int limit) {
        return jdbc.query("""
                SELECT q.henkilo_id, h.hetu
                FROM kotikunta_historia_mass_update q
                LEFT JOIN henkilo h ON h.id = q.henkilo_id AND (%s)
                WHERE q.ajo = ? AND q.status = 'PENDING'
                ORDER BY q.henkilo_id
                LIMIT ?
                """.formatted(ELIGIBLE_HENKILO),
                (rs, row) -> new Target(rs.getLong("henkilo_id"), rs.getString("hetu")), RUN_NAME, limit);
    }

    boolean lockEligibleHenkilo(Target target) {
        return !jdbc.queryForList("""
                SELECT h.id
                FROM henkilo h
                WHERE h.id = ? AND h.hetu = ? AND (%s)
                FOR UPDATE
                """.formatted(ELIGIBLE_HENKILO), Long.class, target.henkiloId(), target.hetu()).isEmpty();
    }

    boolean setStatus(Target target, Status status) {
        return jdbc.update("""
                UPDATE kotikunta_historia_mass_update
                SET status = ?, updated = ?
                WHERE ajo = ? AND henkilo_id = ? AND status = 'PENDING'
                """, status.name(), status == Status.UPDATED, RUN_NAME, target.henkiloId()) == 1;
    }

    void complete() {
        jdbc.update("""
                UPDATE kotikunta_historia_mass_update
                SET status = 'COMPLETED'
                WHERE ajo = ? AND henkilo_id IS NULL AND status = 'RUNNING'
                """, RUN_NAME);
    }

    List<Map<String, Object>> countByStatus() {
        return jdbc.queryForList("""
                SELECT status, count(*) AS henkiloita
                FROM kotikunta_historia_mass_update
                WHERE ajo = ? AND henkilo_id IS NOT NULL
                GROUP BY status ORDER BY status
                """, RUN_NAME);
    }
}
