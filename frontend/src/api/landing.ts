import { apiClient } from "./axios";

/** Enveloppe {@code ApiResponse<T>} renvoyée par le backend. */
export type ApiEnvelope<T> = {
  success: boolean;
  message?: string | null;
  data?: T | null;
  timestamp?: string;
};

export type RolePublic = {
  id?: number | null;
  code: string;
  libelle: string;
};

export type LaboratoirePublic = {
  id: number;
  code: string;
  raisonSociale: string;
  ville?: string | null;
  adresse?: string | null;
  telephone?: string | null;
  email?: string | null;
  ice?: string | null;
  statut: string;
  latitude?: number | null;
  longitude?: number | null;
  /** Sept plages HH:MM-HH:MM du lundi au dimanche, séparées par des points-virgules (vide = fermé). */
  horaires?: string | null;
  /** Domaines d analyse du catalogue actif. */
  domaines?: string[] | null;
  nombreAnalyses?: number | null;
  tarifMin?: number | null;
  tarifMax?: number | null;
};

export type LandingStatistiques = {
  nombreRoles: number;
  nombreLaboratoiresActifs: number;
  nombreStatutsDemande: number;
  nombreAnalyses?: number;
  nombreVilles?: number;
  nombreDomaines?: number;
};

export type LandingPublic = {
  statistiques: LandingStatistiques;
  roles: RolePublic[];
  laboratoires: LaboratoirePublic[];
  statutsDemande: string[];
};

export function unwrapApi<T>(envelope: ApiEnvelope<T>, fallbackMessage: string): T {
  if (!envelope.success || envelope.data == null) {
    throw new Error(envelope.message ?? fallbackMessage);
  }
  return envelope.data;
}

export async function fetchLandingPublic(): Promise<LandingPublic> {
  const envelope = await apiClient.get<ApiEnvelope<LandingPublic>>("/public/landing");
  const payload = unwrapApi(envelope, "Impossible de charger les données de la landing");
  return {
    statistiques: payload.statistiques,
    roles: payload.roles ?? [],
    laboratoires: payload.laboratoires ?? [],
    statutsDemande: payload.statutsDemande ?? [],
  };
}
