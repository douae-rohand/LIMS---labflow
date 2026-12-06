/**
 * Horaires d'ouverture d'un laboratoire : sept plages « HH:MM-HH:MM » du lundi au dimanche,
 * séparées par « ; » ; une plage vide signifie fermé ce jour-là.
 */

export const JOURS = ["Lundi", "Mardi", "Mercredi", "Jeudi", "Vendredi", "Samedi", "Dimanche"] as const;
const COURTS = ["Lun", "Mar", "Mer", "Jeu", "Ven", "Sam", "Dim"] as const;

export type Plage = { ouverture: string; fermeture: string } | null;

const PLAGE = /^([01]\d|2[0-3]):[0-5]\d-([01]\d|2[0-3]):[0-5]\d$/;

/** Sept plages (lundi → dimanche) ; null si les horaires ne sont pas communiqués. */
export function lireHoraires(valeur: string | null | undefined): Plage[] | null {
  if (!valeur || !valeur.replace(/;/g, "").trim()) return null;
  const morceaux = valeur.split(";");
  return Array.from({ length: 7 }, (_, i) => {
    const plage = (morceaux[i] ?? "").trim();
    if (!PLAGE.test(plage)) return null;
    const [ouverture, fermeture] = plage.split("-") as [string, string];
    return { ouverture, fermeture };
  });
}

export function ecrireHoraires(plages: Plage[]): string {
  return Array.from({ length: 7 }, (_, i) => {
    const p = plages[i];
    return p ? `${p.ouverture}-${p.fermeture}` : "";
  }).join(";");
}

/** Jour (0 = lundi) et minute de la journée au Maroc, quel que soit le fuseau du visiteur. */
function maintenantMaroc(date = new Date()): { jour: number; minutes: number } {
  const parties = new Intl.DateTimeFormat("en-GB", {
    timeZone: "Africa/Casablanca",
    weekday: "short",
    hour: "2-digit",
    minute: "2-digit",
    hourCycle: "h23",
  }).formatToParts(date);
  const valeur = (type: string) => parties.find((p) => p.type === type)?.value ?? "";
  const jour = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"].indexOf(valeur("weekday"));
  return { jour: jour < 0 ? 0 : jour, minutes: Number(valeur("hour")) * 60 + Number(valeur("minute")) };
}

const enMinutes = (heure: string) => {
  const [h, m] = heure.split(":").map(Number);
  return (h ?? 0) * 60 + (m ?? 0);
};

/** true/false si les horaires sont connus, null sinon. */
export function estOuvert(valeur: string | null | undefined, date = new Date()): boolean | null {
  const plages = lireHoraires(valeur);
  if (!plages) return null;
  const { jour, minutes } = maintenantMaroc(date);
  const plage = plages[jour];
  if (!plage) return false;
  const debut = enMinutes(plage.ouverture);
  const fin = enMinutes(plage.fermeture);
  // Plage qui passe minuit (ex. 20:00-02:00)
  return fin > debut ? minutes >= debut && minutes < fin : minutes >= debut || minutes < fin;
}

/** Résumé compact : « Lun–Ven 08:00–18:00 · Sam 08:00–12:00 · Dim fermé ». */
export function resumerHoraires(valeur: string | null | undefined): string | null {
  const plages = lireHoraires(valeur);
  if (!plages) return null;
  const texte = (p: Plage) => (p ? `${p.ouverture}–${p.fermeture}` : "fermé");
  const groupes: { debut: number; fin: number; texte: string }[] = [];
  plages.forEach((p, i) => {
    const t = texte(p);
    const dernier = groupes[groupes.length - 1];
    if (dernier && dernier.texte === t) dernier.fin = i;
    else groupes.push({ debut: i, fin: i, texte: t });
  });
  return groupes
    .map((g) => `${COURTS[g.debut]}${g.fin > g.debut ? `–${COURTS[g.fin]}` : ""} ${g.texte}`)
    .join(" · ");
}
