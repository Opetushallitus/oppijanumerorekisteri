package fi.vm.sade.oppijanumerorekisteri.services.vtj.kotikuntahistoria;

import com.github.kagkarlsson.scheduler.SchedulerClient;
import com.github.kagkarlsson.scheduler.task.helper.OneTimeTask;
import com.github.kagkarlsson.scheduler.task.helper.Tasks;
import fi.vm.sade.oppijanumerorekisteri.clients.VtjMuutostietoClient;
import fi.vm.sade.oppijanumerorekisteri.repositories.KotikuntaHistoriaRepository;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(
        name = "oppijanumerorekisteri.tasks.kotikuntahistoria-mass-update.enabled",
        havingValue = "true"
)
@ConditionalOnProperty(name = "db-scheduler.enabled", matchIfMissing = true)
@ConditionalOnExpression("'${env.name:}' == 'qa' or '${env.name:}' == 'prod'")
public class KotikuntaHistoriaMassUpdateConfiguration {
    @Bean
    KotikuntaHistoriaMassUpdateRepository kotikuntaHistoriaMassUpdateRepository(JdbcTemplate jdbcTemplate) {
        return new KotikuntaHistoriaMassUpdateRepository(jdbcTemplate);
    }

    @Bean
    OneTimeTask<Void> kotikuntaHistoriaMassUpdateTask(
            KotikuntaHistoriaMassUpdateRepository progress,
            VtjMuutostietoClient vtjClient,
            KotikuntaHistoriaRepository historia,
            ObjectMapper objectMapper,
            TransactionTemplate transaction) {
        var updater = new KotikuntaHistoriaMassUpdater(progress, vtjClient, historia, objectMapper, transaction);
        return Tasks.oneTime("vainajien kotikuntahistoria mass update")
                .execute((instance, ctx) -> updater.run());
    }

    @Bean
    ApplicationListener<ApplicationReadyEvent> scheduleKotikuntaHistoriaMassUpdate(
            SchedulerClient scheduler,
            OneTimeTask<Void> kotikuntaHistoriaMassUpdateTask,
            KotikuntaHistoriaMassUpdateRepository progress) {
        return event -> {
            if (!progress.isComplete()) {
                scheduler.scheduleIfNotExists(kotikuntaHistoriaMassUpdateTask
                        .schedulableInstance(KotikuntaHistoriaMassUpdateRepository.RUN_NAME));
            }
        };
    }
}
