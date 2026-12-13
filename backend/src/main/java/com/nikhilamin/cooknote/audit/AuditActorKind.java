package com.nikhilamin.cooknote.audit;

/** Who acted: a signed-in administrator, or the first-administrator bootstrap (ADR-0012). */
public enum AuditActorKind {
    ADMIN,
    BOOTSTRAP
}
