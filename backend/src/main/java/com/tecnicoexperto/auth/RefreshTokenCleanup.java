package com.tecnicoexperto.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
class RefreshTokenCleanup {

    private static final Logger log = LoggerFactory.getLogger(RefreshTokenCleanup.class);

    private final RefreshTokenService tokens;

    RefreshTokenCleanup(RefreshTokenService tokens) {
        this.tokens = tokens;
    }

    @Scheduled(initialDelayString = "PT5M", fixedDelayString = "PT1H")
    void purge() {
        int deleted = tokens.purgeExpired();
        if (deleted > 0) {
            log.info("refresh tokens caducados borrados={}", deleted);
        }
    }
}
