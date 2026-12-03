package fi.vm.sade.oppijanumerorekisteri.services.vtj.kotikuntahistoria;

import fi.vm.sade.oppijanumerorekisteri.clients.VtjMuutostietoClient;
import fi.vm.sade.oppijanumerorekisteri.models.KotikuntaHistoria;
import fi.vm.sade.oppijanumerorekisteri.models.VtjPerustieto;
import fi.vm.sade.oppijanumerorekisteri.repositories.KotikuntaHistoriaRepository;
import fi.vm.sade.oppijanumerorekisteri.services.vtj.PerustietoMapper;
import fi.vm.sade.oppijanumerorekisteri.services.vtj.kotikuntahistoria.KotikuntaHistoriaMassUpdateRepository.Status;
import fi.vm.sade.oppijanumerorekisteri.services.vtj.kotikuntahistoria.KotikuntaHistoriaMassUpdateRepository.Target;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import static fi.vm.sade.oppijanumerorekisteri.services.vtj.TietoryhmaMapper.getStringValue;

@Slf4j
@RequiredArgsConstructor
class KotikuntaHistoriaMassUpdater {
    private static final String TIETORYHMA = "EDELLINEN_KOTIKUNTA";
    private static final int BATCH_SIZE = 100;
    private static final Duration BATCH_DELAY = Duration.ofSeconds(2);

    private final KotikuntaHistoriaMassUpdateRepository progress;
    private final VtjMuutostietoClient vtjClient;
    private final KotikuntaHistoriaRepository historia;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transaction;

    void run() {
        if (progress.isComplete()) {
            return;
        }

        log.info("Starting vainajien kotikuntahistoria mass update, added {} candidates", progress.initialize());
        try {
            var batch = progress.findPending(BATCH_SIZE);
            while (!batch.isEmpty()) {
                if (Thread.currentThread().isInterrupted()) {
                    throw new InterruptedException();
                }
                processBatch(batch);
                batch = progress.findPending(BATCH_SIZE);
                if (!batch.isEmpty()) {
                    Thread.sleep(BATCH_DELAY);
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Kotikuntahistoria mass update interrupted", e);
        } catch (IOException e) {
            throw new UncheckedIOException("Kotikuntahistoria mass update request failed", e);
        }
        progress.complete();
        log.info("Completed vainajien kotikuntahistoria mass update. Results: {}", progress.countByStatus());
    }

    private void processBatch(List<Target> batch) throws IOException, InterruptedException {
        var hetut = batch.stream().map(Target::hetu).filter(hetu -> hetu != null).toList();
        var byHetu = new HashMap<String, VtjPerustieto>();
        if (!hetut.isEmpty()) {
            for (var perustieto : vtjClient.fetchHenkiloPerustietoViikkokannasta(hetut, List.of(TIETORYHMA))) {
                if (perustieto == null || perustieto.getHenkilotunnus() == null
                        || byHetu.putIfAbsent(perustieto.getHenkilotunnus(), perustieto) != null) {
                    throw new IllegalStateException("Unexpected person entry in VTJ viikkokanta response");
                }
            }
        }
        for (var target : batch) {
            processTarget(target, byHetu.get(target.hetu()));
        }
    }

    private void processTarget(Target target, VtjPerustieto perustieto) {
        if (target.hetu() == null) {
            progress.setStatus(target, Status.SKIPPED);
            return;
        }
        if (perustieto == null) {
            progress.setStatus(target, Status.MISSING);
            return;
        }

        List<KotikuntaHistoria> records;
        try {
            records = mapHistoria(target.henkiloId(), perustieto.getTietoryhmat());
        } catch (JacksonException | DateTimeParseException | IllegalArgumentException e) {
            log.warn("Invalid VTJ kotikuntahistoria for henkilo id {}", target.henkiloId());
            progress.setStatus(target, Status.INVALID);
            return;
        }
        if (records.isEmpty()) {
            progress.setStatus(target, Status.NO_HISTORY);
            return;
        }

        transaction.executeWithoutResult(status -> {
            if (!progress.lockEligibleHenkilo(target)) {
                progress.setStatus(target, Status.SKIPPED);
            } else if (progress.setStatus(target, Status.UPDATED)) {
                historia.deleteAllByHenkiloId(target.henkiloId());
                historia.saveAll(records);
            }
        });
    }

    private List<KotikuntaHistoria> mapHistoria(long henkiloId, String tietoryhmat) {
        var groups = tietoryhmat == null ? null : objectMapper.readTree(tietoryhmat);
        if (groups == null || !groups.isArray()) {
            throw new IllegalArgumentException("Invalid VTJ tietoryhmat");
        }

        var records = new ArrayList<KotikuntaHistoria>();
        for (var group : groups) {
            var name = getStringValue(group, "tietoryhma");
            if (name == null) {
                throw new IllegalArgumentException("Missing VTJ tietoryhma");
            }
            if (TIETORYHMA.equals(name)) {
                var record = PerustietoMapper.mapKotikuntaHistoria(henkiloId, group);
                if (record.getKotikunta() == null || !record.getKotikunta().matches("[0-9]{3}")) {
                    throw new IllegalArgumentException("Invalid VTJ kuntakoodi");
                }
                records.add(record);
            }
        }
        return records;
    }
}
