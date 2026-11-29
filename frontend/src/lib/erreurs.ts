import { ApiError } from "@/api/axios";

/**
 * Cause lisible d'un échec : message du serveur (sans le code technique entre crochets), cause
 * réseau détaillée par le client HTTP, ou message de l'erreur JavaScript.
 */
export function causeErreur(erreur: unknown, defaut = "Erreur inattendue dans le navigateur : rechargez la page."): string {
  if (erreur instanceof ApiError) {
    return erreur.message.replace(/^\[[A-Z0-9_]+\]\s*/, "").trim() || defaut;
  }
  if (erreur instanceof Error && erreur.message && erreur.message !== "Network Error") return erreur.message;
  return defaut;
}
