package org.mwolff.manban.publishorder.domain;

import java.time.Instant;

/**
 * Eine Person auf der Liste der Freigabeberechtigten eines Projekts (Issue #2317, fachlich #2306
 * Kriterium 4): wer sie ist und seit wann sie auf der Liste steht.
 *
 * @param userId Kennung der Person
 * @param displayName Anzeigename der Person
 * @param addedAt Zeitpunkt, zu dem sie auf die Liste kam
 */
public record PublishApprover(long userId, String displayName, Instant addedAt) {}
