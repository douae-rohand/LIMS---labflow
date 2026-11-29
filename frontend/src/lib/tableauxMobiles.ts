/**
 * Tableaux larges en cartes sur mobile, sur toutes les pages (espaces et pages publiques).
 *
 * Tout tableau avec un en-tête d'au moins 4 colonnes reçoit la classe `cartes-mobile` ; chaque cellule
 * reçoit en `data-label` le titre de sa colonne. Sous 768 px, la feuille de style affiche alors une
 * carte par ligne, chaque valeur précédée de son libellé (voir styles.css). Un tableau peut s'en
 * exclure avec `data-cartes="non"`.
 */

const COLONNES_MIN = 4;

function libelles(table: HTMLTableElement): string[] | null {
  const ligne = table.tHead?.rows[0];
  if (!ligne) return null;
  const titres: string[] = [];
  for (const cellule of Array.from(ligne.cells)) {
    const texte = (cellule.textContent ?? "").replace(/\s+/g, " ").trim();
    for (let i = 0; i < Math.max(1, cellule.colSpan); i++) titres.push(texte);
  }
  return titres;
}

function preparer(table: HTMLTableElement) {
  if (table.dataset["cartes"] === "non") return;
  const titres = libelles(table);
  if (!titres || titres.length < COLONNES_MIN) return;
  table.classList.add("cartes-mobile");
  for (const corps of Array.from(table.tBodies).concat(table.tFoot ? [table.tFoot as HTMLTableSectionElement] : [])) {
    for (const ligne of Array.from(corps.rows)) {
      let colonne = 0;
      for (const cellule of Array.from(ligne.cells)) {
        // Une cellule qui couvre toute la ligne (message « aucun résultat ») n'a pas de libellé.
        const libelle = cellule.colSpan >= titres.length ? "" : (titres[colonne] ?? "");
        if (cellule.getAttribute("data-label") !== libelle) cellule.setAttribute("data-label", libelle);
        colonne += Math.max(1, cellule.colSpan);
      }
    }
  }
}

function tout(racine: ParentNode) {
  racine.querySelectorAll("table").forEach((table) => preparer(table));
}

export function activerTableauxMobiles() {
  if (typeof window === "undefined" || typeof MutationObserver === "undefined") return;
  let attente: number | null = null;
  const planifier = () => {
    if (attente != null) return;
    attente = window.requestAnimationFrame(() => {
      attente = null;
      tout(document);
    });
  };
  new MutationObserver(planifier).observe(document.body, { childList: true, subtree: true });
  planifier();
}
