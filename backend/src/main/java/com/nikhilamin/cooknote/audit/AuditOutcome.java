package com.nikhilamin.cooknote.audit;

/** Whether the action happened. A refused one carries the error code as its reason. */
public enum AuditOutcome {
    SUCCESS,
    REFUSED
}
