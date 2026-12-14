package org.mwolff.manban.publishorder.application;

import org.mwolff.manban.publishorder.domain.PublishOrder;

/**
 * Ein Veröffentlichungsauftrag, wie ihn Vertrag V3 dem lesenden Zugang nennt (Issue #2319, Plan
 * #2310 E8, E12, E14).
 *
 * @param auftrag der Eintrag
 * @param requestedOn der Rechner des Auftrags; leer, wenn der Inhaber des lesenden Zugangs echter
 *     Kunde des Projekts ist (E12)
 * @param approversDefined ob die Liste der Freigabeberechtigten jemanden nennt
 * @param approversUrl Adresse der Seite mit der Liste
 */
public record GelesenerAuftrag(
    PublishOrder auftrag, String requestedOn, boolean approversDefined, String approversUrl) {}
