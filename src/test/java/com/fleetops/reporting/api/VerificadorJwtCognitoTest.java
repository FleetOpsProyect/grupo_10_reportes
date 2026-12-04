package com.fleetops.reporting.api;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fleetops.reporting.Fixtures;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.math.BigInteger;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class VerificadorJwtCognitoTest {

    private static final String KID = "clave-1";
    private final JsonMapper json = JsonMapper.builder().build();
    private HttpServer servidor;
    private String issuer;
    private KeyPair parClaves;
    private final AtomicInteger estadoJwks = new AtomicInteger(200);
    private VerificadorJwtCognito verificador;

    @BeforeEach
    void iniciar() throws Exception {
        KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
        gen.initialize(2048);
        parClaves = gen.generateKeyPair();
        RSAPublicKey pub = (RSAPublicKey) parClaves.getPublic();
        String jwks = """
                {"keys":[{"kty":"RSA","kid":"%s","use":"sig","alg":"RS256","n":"%s","e":"%s"}]}"""
                .formatted(KID, b64Unsigned(pub.getModulus()), b64Unsigned(pub.getPublicExponent()));

        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/pool/.well-known/jwks.json", intercambio -> {
            byte[] bytes = jwks.getBytes(StandardCharsets.UTF_8);
            intercambio.sendResponseHeaders(estadoJwks.get(), bytes.length);
            intercambio.getResponseBody().write(bytes);
            intercambio.close();
        });
        servidor.start();
        issuer = "http://127.0.0.1:" + servidor.getAddress().getPort() + "/pool";
        verificador = new VerificadorJwtCognito(HttpClient.newHttpClient(), json, Fixtures.RELOJ, issuer,
                List.of("FLEET_ADMIN", "MANAGEMENT"));
    }

    @AfterEach
    void detener() {
        servidor.stop(0);
    }

    @Test
    void aceptaTokensValidosDeFleetAdminYManagement() throws Exception {
        long futuro = Fixtures.RELOJ.instant().plusSeconds(3600).getEpochSecond();
        String admin = firmar(header("RS256", KID), payload(issuer, "id", futuro, "[\"FLEET_ADMIN\"]"));
        String manager = firmar(header("RS256", KID), payload(issuer, "id", futuro, "\"MANAGEMENT\""));

        assertThatCode(() -> verificador.verificar("Bearer " + admin)).doesNotThrowAnyException();
        assertThatCode(() -> verificador.verificar("Bearer " + manager)).doesNotThrowAnyException();
    }

    @Test
    void rechazaRolNoPermitidoConAccesoDenegado() throws Exception {
        long futuro = Fixtures.RELOJ.instant().plusSeconds(3600).getEpochSecond();
        String driver = firmar(header("RS256", KID), payload(issuer, "id", futuro, "[\"DRIVER\"]"));

        assertThatThrownBy(() -> verificador.verificar("Bearer " + driver))
                .isInstanceOf(VerificadorJwtCognito.AccesoDenegadoException.class);
    }

    @Test
    void rechazaTokensAusentesMalFormadosExpiradosOConFirmaInvalida() throws Exception {
        long futuro = Fixtures.RELOJ.instant().plusSeconds(3600).getEpochSecond();
        long pasado = Fixtures.RELOJ.instant().minusSeconds(10).getEpochSecond();

        assertThatThrownBy(() -> verificador.verificar(null))
                .isInstanceOf(VerificadorJwtCognito.TokenInvalidoException.class);
        assertThatThrownBy(() -> verificador.verificar("Bearer a.b"))
                .isInstanceOf(VerificadorJwtCognito.TokenInvalidoException.class);
        assertThatThrownBy(() -> verificador.verificar(
                "Bearer " + firmar(header("HS256", KID), payload(issuer, "id", futuro, "[\"FLEET_ADMIN\"]"))))
                .isInstanceOf(VerificadorJwtCognito.TokenInvalidoException.class);
        assertThatThrownBy(() -> verificador.verificar(
                "Bearer " + firmar(header("RS256", "otro-kid"), payload(issuer, "id", futuro, "[\"FLEET_ADMIN\"]"))))
                .isInstanceOf(VerificadorJwtCognito.TokenInvalidoException.class);
        assertThatThrownBy(() -> verificador.verificar(
                "Bearer " + firmar(header("RS256", KID), payload(issuer, "id", pasado, "[\"FLEET_ADMIN\"]"))))
                .isInstanceOf(VerificadorJwtCognito.TokenInvalidoException.class);
        assertThatThrownBy(() -> verificador.verificar(
                "Bearer " + firmar(header("RS256", KID), payload("https://otro", "id", futuro, "[\"FLEET_ADMIN\"]"))))
                .isInstanceOf(VerificadorJwtCognito.TokenInvalidoException.class);
        assertThatThrownBy(() -> verificador.verificar(
                "Bearer " + firmar(header("RS256", KID), payload(issuer, "access", futuro, "[\"FLEET_ADMIN\"]"))))
                .isInstanceOf(VerificadorJwtCognito.TokenInvalidoException.class);

        String valido = firmar(header("RS256", KID), payload(issuer, "id", futuro, "[\"FLEET_ADMIN\"]"));
        String alterado = valido.substring(0, valido.length() - 2) + "xx";
        assertThatThrownBy(() -> verificador.verificar("Bearer " + alterado))
                .isInstanceOf(VerificadorJwtCognito.TokenInvalidoException.class);
    }

    @Test
    void rechazaSiJwksRespondeError() throws Exception {
        estadoJwks.set(503);
        long futuro = Instant.now().plusSeconds(3600).getEpochSecond();
        String tok = firmar(header("RS256", KID), payload(issuer, "id", futuro, "[\"FLEET_ADMIN\"]"));

        assertThatThrownBy(() -> verificador.verificar("Bearer " + tok))
                .isInstanceOf(VerificadorJwtCognito.TokenInvalidoException.class);
    }

    private String firmar(String hdr, String pay) throws Exception {
        Base64.Encoder enc = Base64.getUrlEncoder().withoutPadding();
        String datos = enc.encodeToString(hdr.getBytes(StandardCharsets.UTF_8)) + "."
                + enc.encodeToString(pay.getBytes(StandardCharsets.UTF_8));
        Signature sig = Signature.getInstance("SHA256withRSA");
        sig.initSign(parClaves.getPrivate());
        sig.update(datos.getBytes(StandardCharsets.US_ASCII));
        return datos + "." + enc.encodeToString(sig.sign());
    }

    private static String header(String alg, String kid) {
        return "{\"alg\":\"%s\",\"kid\":\"%s\",\"typ\":\"JWT\"}".formatted(alg, kid);
    }

    private static String payload(String iss, String use, long exp, String groupsJson) {
        return "{\"iss\":\"%s\",\"token_use\":\"%s\",\"exp\":%d,\"cognito:groups\":%s}"
                .formatted(iss, use, exp, groupsJson);
    }

    private static String b64Unsigned(BigInteger n) {
        byte[] bytes = n.toByteArray();
        if (bytes.length > 1 && bytes[0] == 0) {
            byte[] sinSigno = new byte[bytes.length - 1];
            System.arraycopy(bytes, 1, sinSigno, 0, sinSigno.length);
            bytes = sinSigno;
        }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
