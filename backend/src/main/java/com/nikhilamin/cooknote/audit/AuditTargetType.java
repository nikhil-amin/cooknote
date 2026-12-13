package com.nikhilamin.cooknote.audit;

/** What an action was about; actions on the actor's own session have no target. */
public enum AuditTargetType {
    SUBMISSION,
    ACCOUNT
}
