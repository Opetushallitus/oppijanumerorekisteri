package fi.vm.sade.oppijanumerorekisteri.clients.impl;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.function.Function;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.springframework.stereotype.Component;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import fi.vm.sade.oppijanumerorekisteri.clients.VtjMuutostietoClient;
import fi.vm.sade.oppijanumerorekisteri.clients.model.VtjMuutostietoResponse;
import fi.vm.sade.oppijanumerorekisteri.configurations.properties.OppijanumerorekisteriProperties;
import fi.vm.sade.oppijanumerorekisteri.models.VtjPerustieto;
import fi.vm.sade.oppijanumerorekisteri.services.vtj.MuutostietoRetryException;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import software.amazon.awssdk.auth.signer.Aws4Signer;
import software.amazon.awssdk.auth.signer.params.Aws4SignerParams;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.ExecutableHttpRequest;
import software.amazon.awssdk.http.HttpExecuteRequest;
import software.amazon.awssdk.http.HttpExecuteResponse;
import software.amazon.awssdk.http.SdkHttpClient;
import software.amazon.awssdk.http.SdkHttpFullRequest;
import software.amazon.awssdk.http.SdkHttpMethod;
import software.amazon.awssdk.http.apache.ApacheHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sts.StsClient;
import software.amazon.awssdk.services.sts.auth.StsAssumeRoleCredentialsProvider;
import software.amazon.awssdk.services.sts.model.AssumeRoleRequest;

@Component
@Slf4j
public class VtjMuutostietoClientImpl implements VtjMuutostietoClient {
    private static final int MAX_VIIKKOKANTA_PAGES = 1000;

    private final OppijanumerorekisteriProperties properties;
    private final ObjectMapper objectMapper;
    private final StsAssumeRoleCredentialsProvider credentialsProvider;

    public VtjMuutostietoClientImpl(OppijanumerorekisteriProperties properties, ObjectMapper objectMapper, StsClient stsClient) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.credentialsProvider = StsAssumeRoleCredentialsProvider.builder()
                    .stsClient(stsClient)
                    .refreshRequest(() -> AssumeRoleRequest.builder()
                            .roleArn(properties.getVtjMuutosrajapinta().getApigwRoleArn())
                            .roleSessionName("palveluvayla")
                            .build())
                    .build();
    }

    @NoArgsConstructor
    @Setter
    @Getter
    private static class AvainResponse {
        public Long viimeisinKirjausavain;
    }

    @RequiredArgsConstructor
    @Getter
    private static class MuutostietoRequestBody {
        public final Long viimeisinKirjausavain;
        public final List<String> hetulista;
    }

    @RequiredArgsConstructor
    @Getter
    private static class PerustietoRequestBody {
        public final List<String> hetulista;
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    private record PerustietoViikkokantaRequestBody(
            List<String> hetulista, List<String> tietoryhmat, Long viimeisinAvain) {
    }

    @NoArgsConstructor
    @Setter
    @Getter
    private static class PerustietoResponse {
        public boolean ajanTasalla;
        public List<VtjPerustieto> perustiedot;
    }

    @NoArgsConstructor
    @Setter
    @Getter
    private static class PerustietoViikkokantaResponse {
        public Boolean ajanTasalla;
        public List<VtjPerustieto> perustiedot;
        public String poimintapv;
        public Long viimeisinAvain;
    }


    AvainResponse parseAvainResponse(InputStream content) {
        try {
            return objectMapper.readValue(content, new TypeReference<AvainResponse>() {
            });
        } catch (Exception ioe) {
            throw new CompletionException(ioe);
        }
    }

    VtjMuutostietoResponse parseMuutostietoResponse(InputStream content) {
        try {
            return objectMapper.readValue(content, new TypeReference<VtjMuutostietoResponse>() {
            });
        } catch (Exception ioe) {
            throw new CompletionException(ioe);
        }
    }

    PerustietoResponse parsePerustietoResponse(InputStream content) {
        try {
            return objectMapper.readValue(content, new TypeReference<PerustietoResponse>() {
            });
        } catch (Exception ioe) {
            throw new CompletionException(ioe);
        }
    }

    PerustietoViikkokantaResponse parsePerustietoViikkokantaResponse(InputStream content) {
        try {
            return objectMapper.readValue(content, new TypeReference<PerustietoViikkokantaResponse>() {
            });
        } catch (Exception ioe) {
            throw new CompletionException(ioe);
        }
    }

    private final String getBasicAuthentication() {
        String creds = properties.getVtjMuutosrajapinta().getUsername() + ":" + properties.getVtjMuutosrajapinta().getPassword();
        return "Basic " + Base64.getEncoder().encodeToString(creds.getBytes());
    }

    private final String getPalveluvaylaHeader() {
        return properties.getVtjMuutosrajapinta().getPalveluvaylaEnv() + "/GOV/2769790-1/vtj-oph-client";
    }

    private final String getPalveluvaylaPathPrefix() {
        return properties.getVtjMuutosrajapinta().getBaseUrl() +
                "/r1/" +
                properties.getVtjMuutosrajapinta().getPalveluvaylaEnv() +
                "/GOV/0245437-2/VTJmutpa/VTJmutpa";
    }

    private HttpExecuteResponse executeRequest(SdkHttpClient httpClient, SdkHttpFullRequest request) throws IOException {
        HttpExecuteRequest executeRequest = HttpExecuteRequest.builder()
                .request(request)
                .contentStreamProvider(request.contentStreamProvider().orElse(null))
                .build();
        ExecutableHttpRequest executableHttpRequest = httpClient.prepareRequest(executeRequest);
        return executableHttpRequest.call();
    }

    private <T> T executeRequestWithRetry(
            SdkHttpFullRequest request, Function<InputStream, T> parseResponse, boolean logErrorBody)
            throws IOException, InterruptedException {
        try (SdkHttpClient httpClient = ApacheHttpClient.builder().build()) {
            for (int attempt = 1; attempt <= 3; attempt++) {
                var res = executeRequest(httpClient, request);
                try (var body = res.responseBody().orElse(null)) {
                    if (res.httpResponse().isSuccessful()) {
                        if (body == null) {
                            throw new IllegalStateException("no response body found for request " + request.getUri());
                        }
                        return parseResponse.apply(body);
                    }

                    int code = res.httpResponse().statusCode();
                    if (code != 429 && code != 500 && code != 502) {
                        String error = "unsuccessful request (status " + code + ") to " + request.getUri();
                        if (logErrorBody && body != null) {
                            log.error("{}. response body was: {}", error, new String(body.readAllBytes(), StandardCharsets.UTF_8));
                        } else {
                            log.error(error);
                        }
                        throw new IllegalStateException(error);
                    }
                    log.warn("VTJ response status {} for {}, attempt {}/3", code, request.getUri(), attempt);
                }
                if (attempt < 3) {
                    Thread.sleep(15000);
                }
            }
        }
        throw new MuutostietoRetryException("failed to request after 2 retries " + request.getUri());
    }

    private SdkHttpFullRequest signRequest(SdkHttpFullRequest request) {
        Aws4Signer signer = Aws4Signer.create();
        Aws4SignerParams signerParams = Aws4SignerParams.builder()
                .signingRegion(Region.EU_WEST_1)
                .awsCredentials(credentialsProvider.resolveCredentials())
                .signingName("execute-api")
                .build();
        return signer.sign(request, signerParams);
    }

    private SdkHttpFullRequest httpRequestBuilder(String path, SdkHttpMethod method, Object body) {
        URI uri = URI.create(getPalveluvaylaPathPrefix() + path);
        final SdkHttpFullRequest.Builder builder = SdkHttpFullRequest.builder()
                .method(method)
                .uri(uri)
                .appendHeader("Accept", "application/json")
                .appendHeader("Content-Type", "application/json")
                .appendHeader("x-authorization", getBasicAuthentication())
                .appendHeader("x-road-client", getPalveluvaylaHeader());
        if (body != null) {
            builder.contentStreamProvider(RequestBody.fromString(objectMapper.writeValueAsString(body)).contentStreamProvider());
        }

        SdkHttpFullRequest request = builder.build();
        return signRequest(request);
    }

    @Override
    public Long fetchMuutostietoKirjausavain() throws InterruptedException, ExecutionException, IOException {
        String date = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd"));
        SdkHttpFullRequest request = httpRequestBuilder("/api/v1/kirjausavain/" + date, SdkHttpMethod.GET, null);
        return executeRequestWithRetry(request, this::parseAvainResponse, true).getViimeisinKirjausavain();
    }

    @Override
    public VtjMuutostietoResponse fetchHenkiloMuutostieto(Long avain, List<String> allHetus)
            throws InterruptedException, ExecutionException, IOException {
        MuutostietoRequestBody body = new MuutostietoRequestBody(avain, allHetus);
        SdkHttpFullRequest request = httpRequestBuilder("/api/v1/muutokset", SdkHttpMethod.POST, body);
        return executeRequestWithRetry(request, this::parseMuutostietoResponse, true);
    }

    @Override
    public List<VtjPerustieto> fetchHenkiloPerustieto(List<String> hetus)
            throws InterruptedException, ExecutionException, IOException {
        PerustietoRequestBody body = new PerustietoRequestBody(hetus);
        SdkHttpFullRequest request = httpRequestBuilder("/api/v1/perustiedot", SdkHttpMethod.POST, body);
        return executeRequestWithRetry(request, this::parsePerustietoResponse, true).perustiedot;
    }

    @Override
    public List<VtjPerustieto> fetchHenkiloPerustietoViikkokannasta(List<String> hetus, List<String> tietoryhmat)
            throws InterruptedException, IOException {
        if (hetus.isEmpty() || hetus.size() > 1000 || tietoryhmat.isEmpty()) {
            throw new IllegalArgumentException("Expected 1 to 1000 henkilötunnukset and at least one tietoryhmä");
        }

        var perustiedot = new ArrayList<VtjPerustieto>();
        Long viimeisinAvain = null;
        String poimintapv = null;
        for (int pageNumber = 1; pageNumber <= MAX_VIIKKOKANTA_PAGES; pageNumber++) {
            var body = new PerustietoViikkokantaRequestBody(hetus, tietoryhmat, viimeisinAvain);
            var request = httpRequestBuilder("/api/v1/perustiedot-vko", SdkHttpMethod.POST, body);
            var page = executeRequestWithRetry(request, this::parsePerustietoViikkokantaResponse, false);
            if (page == null || page.perustiedot == null || page.ajanTasalla == null) {
                throw new IllegalStateException("Incomplete VTJ viikkokanta response");
            }
            if (viimeisinAvain != null && !Objects.equals(poimintapv, page.poimintapv)) {
                throw new IllegalStateException("VTJ viikkokanta snapshot changed during pagination");
            }
            perustiedot.addAll(page.perustiedot);
            if (page.ajanTasalla) {
                return perustiedot;
            }
            if (page.viimeisinAvain == null || (viimeisinAvain != null && page.viimeisinAvain <= viimeisinAvain)) {
                throw new IllegalStateException("VTJ viikkokanta pagination did not advance");
            }
            viimeisinAvain = page.viimeisinAvain;
            poimintapv = page.poimintapv;
        }
        throw new IllegalStateException("VTJ viikkokanta pagination exceeded " + MAX_VIIKKOKANTA_PAGES + " pages");
    }
}
