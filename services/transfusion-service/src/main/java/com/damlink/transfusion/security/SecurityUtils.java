package com.damlink.transfusion.security;

import com.damlink.transfusion.exception.BusinessException;
import com.damlink.transfusion.exception.ErrorCodes;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

@Component
public class SecurityUtils {

    /** Vrai si l'utilisateur courant possède le rôle de realm donné (sans préfixe ROLE_). */
    public boolean hasRole(String role) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) {
            return false;
        }
        String authority = "ROLE_" + role;
        return auth.getAuthorities().stream().anyMatch(a -> authority.equals(a.getAuthority()));
    }

    public Long getCurrentHospitalId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof Jwt jwt)) {
            throw new BusinessException(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Jeton JWT manquant ou invalide");
        }
        Object claim = jwt.getClaim("hospital_id");
        if (claim == null) {
            throw new BusinessException(HttpStatus.FORBIDDEN, ErrorCodes.HOSPITAL_CLAIM_MISSING, "Le claim hospital_id est absent du jeton JWT");
        }
        if (claim instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(claim.toString());
        } catch (NumberFormatException e) {
            throw new BusinessException(HttpStatus.FORBIDDEN, ErrorCodes.HOSPITAL_CLAIM_MISSING, "Format de hospital_id invalide dans le JWT");
        }
    }
}