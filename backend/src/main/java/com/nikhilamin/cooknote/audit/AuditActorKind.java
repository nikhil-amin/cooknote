package com.nikhilamin.cooknote.audit;

/** Who acted: a signed-in administrator, or the first-administrator bootstrap. */
public enum AuditActorKind {
    ADMIN,
    BOOTSTRAP
}
