package com.backend.common.audit;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Lit le statut enregistré dans {@code valeur_avant} / {@code valeur_apres} du journal.
 *
 * <p>Les valeurs sont du JSON, écrit sous plusieurs formes selon l'époque et le service :
 * {@code {"statut":"X"}}, {@code {"statut": "X", ...}} ou simplement {@code "X"}.
 * Une lecture par analyseur JSON les accepte toutes, contrairement à une recherche de texte.
 */
public final class StatutAudit {

    private static final ObjectMapper JSON = new ObjectMapper();

    private StatutAudit() {
    }

    public static String extraire(String valeur) {
        if (valeur == null || valeur.isBlank()) {
            return null;
        }
        try {
            JsonNode noeud = JSON.readTree(valeur);
            if (noeud == null) {
                return null;
            }
            if (noeud.isTextual()) {
                return texte(noeud.asText());
            }
            JsonNode statut = noeud.get("statut");
            return statut != null && statut.isValueNode() ? texte(statut.asText()) : null;
        } catch (Exception ex) {
            return null;
        }
    }

    /** Valeur JSON {@code {"statut":"X"}} pour le journal. */
    public static String json(String statut) {
        if (statut == null) {
            return null;
        }
        return JSON.createObjectNode().put("statut", statut).toString();
    }

    private static String texte(String valeur) {
        return valeur == null || valeur.isBlank() ? null : valeur;
    }
}
