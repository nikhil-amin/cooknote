package com.nikhilamin.cooknote.audit;

/** What an administrator, or the bootstrap, did (009 data-model.md audit_entry.action). */
public enum AuditAction {
    ADMIN_CREATED,
    SIGN_IN,
    SIGN_OUT,
    PASSWORD_CHANGED,
    SUBMISSION_VIEWED,
    RETRY_REQUESTED
}
