package com.nikhilamin.cooknote.profile;

import com.nikhilamin.cooknote.shared.web.ApiProblemException;
import org.springframework.http.HttpStatus;

/** Profile errors and their API codes. */
public final class ProfileErrors {

    private ProfileErrors() {}

    /** 404: unknown, malformed, deleted and non-user addresses all look the same. */
    public static final class ProfileNotFoundException extends ApiProblemException {
        public ProfileNotFoundException() {
            super(HttpStatus.NOT_FOUND, "PROFILE_NOT_FOUND", "This profile could not be found.");
        }
    }
}
