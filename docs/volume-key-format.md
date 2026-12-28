# Volume-aware local song identity

MediaStore can return the same relative path on multiple physical volumes. Song keys therefore
qualify both paths and same-folder metadata keys with an opaque versioned prefix:
U+001E, `volume1:`, normalized volume ID, U+001F, then the legacy key. The merged `external`
collection does not identify a volume. A known volume is conserved through a generic alias.

Before the first successful scan transaction deletes or changes stored rows, active keys are
refreshed from their verified local MediaStore URIs. Old absent keys cannot be assigned a volume
retroactively. They may relink only when same-folder metadata identifies one compatible candidate
(and an exact matching path is preferred); a path-only/ambiguous legacy key stays orphaned.
Known-volume orphans only match within that volume, including within-volume renames. No Room table
shape or schema version changes; referenced absent keys and user data are preserved.

Source regression tests include different recordings at the same relative path on two physical
volumes, temporary card removal, reattachment under a new MediaStore ID, same-volume rename,
missing volume alias, and legacy ambiguity. The parity backup reader must preserve these opaque
paths and still accepts explicitly imported old relative paths.
