package com.damlink.transfusion.security;

import com.damlink.transfusion.exception.BusinessException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

@Component
public class SecurityUtils {

    public Long getCurrentHospitalId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof Jwt jwt)) {
            throw new BusinessException(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Jeton JWT manquant ou invalide");
        }
        Object claim = jwt.getClaim("hospital_id");
        if (claim == null) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "MISSING_HOSPITAL_ID", "Le claim hospital_id est absent du jeton JWT");
        }
        if (claim instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(claim.toString());
        } catch (NumberFormatException e) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "INVALID_HOSPITAL_ID", "Format de hospital_id invalide dans le JWT");
        }
    }
}