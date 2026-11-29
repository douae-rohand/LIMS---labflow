package com.backend.modules.auth.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;

class ConnexionRateLimiterTest {

    private final ConnexionRateLimiter limiteur = new ConnexionRateLimiter();

    @BeforeEach
    void configurer() {
        ReflectionTestUtils.setField(limiteur, "maxParEmail", 3);
        ReflectionTestUtils.setField(limiteur, "maxParIp", 5);
        ReflectionTestUtils.setField(limiteur, "fenetreSecondes", 900);
    }

    @Test
    void bloqueLEmailApresLesEchecsAutorises() {
        for (int i = 0; i < 3; i++) {
            assertThat(limiteur.estBloque("1.1.1.1", "A@test.ma")).isFalse();
            limiteur.enregistrerEchec("1.1.1.1", "A@test.ma");
        }
        assertThat(limiteur.estBloque("2.2.2.2", "a@test.ma")).isTrue();
        assertThat(limiteur.estBloque("1.1.1.1", "b@test.ma")).isFalse();
    }

    @Test
    void bloqueLIpQuelQueSoitLEmail() {
        for (int i = 0; i < 5; i++) {
            limiteur.enregistrerEchec("3.3.3.3", "u" + i + "@test.ma");
        }
        assertThat(limiteur.estBloque("3.3.3.3", "autre@test.ma")).isTrue();
    }

    @Test
    void uneConnexionReussieEffaceLesEchecsDeLEmail() {
        limiteur.enregistrerEchec("4.4.4.4", "c@test.ma");
        limiteur.enregistrerEchec("4.4.4.4", "c@test.ma");
        limiteur.enregistrerSucces("c@test.ma");
        limiteur.enregistrerEchec("4.4.4.4", "c@test.ma");
        assertThat(limiteur.estBloque("4.4.4.4", "c@test.ma")).isFalse();
    }
}
