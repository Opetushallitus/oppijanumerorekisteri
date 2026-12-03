package fi.vm.sade.oppijanumerorekisteri.services.vtj.kotikuntahistoria;

import fi.vm.sade.oppijanumerorekisteri.models.Henkilo;
import fi.vm.sade.oppijanumerorekisteri.models.KotikuntaHistoria;
import fi.vm.sade.oppijanumerorekisteri.models.VtjPerustieto;
import fi.vm.sade.oppijanumerorekisteri.repositories.KotikuntaHistoriaRepository;
import fi.vm.sade.oppijanumerorekisteri.services.VtjMuutostietoTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class KotikuntaHistoriaMassUpdateTest extends VtjMuutostietoTestBase {
    private static final String HETU = "010105A901U";
    private static final String MISSING_HETU = "010105A902V";
    private static final List<String> TIETORYHMAT = List.of("EDELLINEN_KOTIKUNTA");
    private static final LocalDate EARLIEST_BIRTH_DATE = LocalDate.of(2005, 1, 1);
    private static final LocalDate LATEST_DEATH_DATE = LocalDate.of(2023, 12, 31);

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TransactionTemplate transaction;

    private KotikuntaHistoriaMassUpdateRepository progress;

    @BeforeEach
    void setUp() {
        progress = new KotikuntaHistoriaMassUpdateRepository(jdbc);
    }

    @Test
    void updatesPassivoituHenkiloOnceAndPreservesHistoryForMissingResponse() throws Exception {
        var included = person("1.2.3.4.10", HETU, EARLIEST_BIRTH_DATE, LATEST_DEATH_DATE);
        var missing = person("1.2.3.4.11", MISSING_HETU, EARLIEST_BIRTH_DATE, LATEST_DEATH_DATE);
        person("1.2.3.4.12", "311204A001S", EARLIEST_BIRTH_DATE.minusDays(1), LATEST_DEATH_DATE);
        person("1.2.3.4.13", "010105A002S", EARLIEST_BIRTH_DATE, LATEST_DEATH_DATE.plusDays(1));
        jdbc.update("INSERT INTO kotikunta_historia_mass_update (henkilo_id, updated) VALUES (?, true)", included.getId());
        addKotikuntahistoria(included, "092", EARLIEST_BIRTH_DATE, null);
        addKotikuntahistoria(missing, "049", EARLIEST_BIRTH_DATE, null);
        var hetut = List.of(HETU, MISSING_HETU);
        when(muutostietoClient.fetchHenkiloPerustietoViikkokannasta(hetut, TIETORYHMAT))
                .thenReturn(List.of(historyResponse()));

        updater(kotikuntaHistoriaRepository).run();
        updater(kotikuntaHistoriaRepository).run();

        verify(muutostietoClient).fetchHenkiloPerustietoViikkokannasta(hetut, TIETORYHMAT);
        verifyNoMoreInteractions(muutostietoClient);
        assertThat(progress.isComplete()).isTrue();
        assertThat(status(included)).isEqualTo("UPDATED");
        assertThat(status(missing)).isEqualTo("MISSING");
        assertThat(jdbc.queryForObject("""
                SELECT updated FROM kotikunta_historia_mass_update WHERE ajo = 'OPHYK-69' AND henkilo_id = ?
                """, Boolean.class, included.getId())).isTrue();
        assertThat(henkiloRepository.findById(included.getId()).orElseThrow().getKotikunta()).isNull();
        assertThat(kotikuntaHistoriaRepository.findAllByHenkiloId(included.getId()))
                .extracting(KotikuntaHistoria::getKotikunta, KotikuntaHistoria::getKuntaanMuuttopv,
                        KotikuntaHistoria::getKunnastaPoisMuuttopv)
                .containsExactly(tuple("091", null, LATEST_DEATH_DATE));
        assertThat(kotikuntaHistoriaRepository.findAllByHenkiloId(missing.getId()))
                .extracting(KotikuntaHistoria::getKotikunta)
                .containsExactly("049");
    }

    @Test
    void recordsCompletionEvenWhenNoCandidatesAreFound() {
        updater(kotikuntaHistoriaRepository).run();
        assertThat(progress.isComplete()).isTrue();

        person("1.2.3.4.10", HETU, EARLIEST_BIRTH_DATE, LATEST_DEATH_DATE);
        updater(kotikuntaHistoriaRepository).run();

        verifyNoInteractions(muutostietoClient);
    }

    @Test
    void rollsBackHistoryAndProgressTogetherAndResumes() throws Exception {
        var person = person("1.2.3.4.10", HETU, EARLIEST_BIRTH_DATE, LATEST_DEATH_DATE);
        addKotikuntahistoria(person, "092", EARLIEST_BIRTH_DATE, null);
        when(muutostietoClient.fetchHenkiloPerustietoViikkokannasta(List.of(HETU), TIETORYHMAT))
                .thenReturn(List.of(historyResponse()));
        var failingHistory = mock(KotikuntaHistoriaRepository.class, delegatesTo(kotikuntaHistoriaRepository));
        doThrow(new IllegalStateException("storage failed")).when(failingHistory).saveAll(any());

        assertThatThrownBy(() -> updater(failingHistory).run()).hasMessage("storage failed");

        assertThat(progress.isComplete()).isFalse();
        assertThat(status(person)).isEqualTo("PENDING");
        assertThat(kotikuntaHistoriaRepository.findAllByHenkiloId(person.getId()))
                .extracting(KotikuntaHistoria::getKotikunta)
                .containsExactly("092");

        updater(kotikuntaHistoriaRepository).run();

        assertThat(progress.isComplete()).isTrue();
        assertThat(status(person)).isEqualTo("UPDATED");
    }

    private KotikuntaHistoriaMassUpdater updater(KotikuntaHistoriaRepository history) {
        return new KotikuntaHistoriaMassUpdater(progress, muutostietoClient, history, objectMapper, transaction);
    }

    private Henkilo person(String oid, String hetu, LocalDate birth, LocalDate death) {
        return transaction.execute(status -> henkiloRepository.save(makeHenkilo()
                .oidHenkilo(oid)
                .hetu(hetu)
                .kaikkiHetut(set(hetu))
                .syntymaaika(birth)
                .kuolinpaiva(death)
                .yksiloityVTJ(true)
                .passivoitu(true)
                .build()));
    }

    private VtjPerustieto historyResponse() {
        return new VtjPerustieto(HETU, """
                [{
                    "tietoryhma": "EDELLINEN_KOTIKUNTA",
                    "kuntakoodi": "091",
                    "kunnastaPoisMuuttopv": {"arvo": "2023-12-31", "tarkkuus": "PAIVA"}
                }]
                """);
    }

    private String status(Henkilo person) {
        return jdbc.queryForObject("""
                SELECT status FROM kotikunta_historia_mass_update WHERE ajo = ? AND henkilo_id = ?
                """, String.class, KotikuntaHistoriaMassUpdateRepository.RUN_NAME, person.getId());
    }
}
