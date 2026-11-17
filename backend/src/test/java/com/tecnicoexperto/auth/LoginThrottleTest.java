package com.tecnicoexperto.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

class LoginThrottleTest {

    // reloj que se mueve a mano, para no esperar 15 minutos de verdad
    private static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant start) {
            this.now = start;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private final MutableClock clock = new MutableClock(Instant.parse("2026-11-16T10:00:00Z"));
    private final LoginThrottle throttle = new LoginThrottle(
            new LoginThrottleProperties(5, 20, Duration.ofMinutes(15)), clock);

    private void fail(String username, String ip, int times) {
        for (int i = 0; i < times; i++) {
            throttle.recordFailure(username, ip);
        }
    }

    @Test
    void bloquea_al_llegar_al_limite_de_fallos_por_usuario() {
        fail("ana", "10.0.0.1", 4);
        assertThat(throttle.blockedFor("ana", "10.0.0.1")).isEmpty();

        fail("ana", "10.0.0.1", 1);

        assertThat(throttle.blockedFor("ana", "10.0.0.1")).isPresent();
        assertThat(throttle.blockedFor("ana", "10.0.0.1").get()).isLessThanOrEqualTo(Duration.ofMinutes(15));
    }

    @Test
    void el_bloqueo_termina_cuando_pasa_la_ventana() {
        fail("ana", "10.0.0.1", 5);

        clock.advance(Duration.ofMinutes(16));

        assertThat(throttle.blockedFor("ana", "10.0.0.1")).isEmpty();
    }

    @Test
    void un_login_correcto_reinicia_el_contador_del_usuario() {
        fail("ana", "10.0.0.1", 4);
        throttle.recordSuccess("ana");

        fail("ana", "10.0.0.1", 4);

        assertThat(throttle.blockedFor("ana", "10.0.0.1")).isEmpty();
    }

    @Test
    void el_limite_por_ip_cuenta_a_todos_los_usuarios() {
        LoginThrottle porIp = new LoginThrottle(
                new LoginThrottleProperties(5, 3, Duration.ofMinutes(15)), clock);
        porIp.recordFailure("uno", "10.0.0.1");
        porIp.recordFailure("dos", "10.0.0.1");
        porIp.recordFailure("tres", "10.0.0.1");

        assertThat(porIp.blockedFor("cuatro", "10.0.0.1")).isPresent();
        assertThat(porIp.blockedFor("cuatro", "10.0.0.2")).isEmpty();
    }

    @Test
    void ignora_mayusculas_y_espacios_en_el_usuario() {
        fail(" Ana ", "10.0.0.1", 5);

        assertThat(throttle.blockedFor("ana", "10.0.0.9")).isPresent();
    }

    @Test
    void bloquear_a_un_usuario_no_bloquea_a_otro() {
        fail("ana", "10.0.0.1", 5);

        assertThat(throttle.blockedFor("luis", "10.0.0.9")).isEmpty();
    }
}
