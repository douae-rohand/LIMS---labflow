import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Link } from "@tanstack/react-router";
import { useEffect, useMemo, useRef, useState } from "react";
import { CalendarClock, Layers, UserCheck } from "lucide-react";
import { toast } from "sonner";
import { Badge, Button, Input, Label, Textarea } from "@/components/lab";
import { Container } from "@/components/layout/Container";
import {
  affecterAnalyses,
  declarerNonRealisable,
  listerAnalyses,
  listerTechniciens,
  type AnalyseTravail,
  type FiltreAnalyses,
} from "@/api/responsable";
import { Dialogue } from "@/features/super-admin/Fenetres";
import {
  Actualisation,
  BarreFiltres,
  BadgeStatutAnalyse,
  bloqueeParEchantillon,
  contient,
  EnTeteResponsable,
  EtatChargement,
  formaterDate,
  messageErreur,
  FiltreSelect,
  Recherche,
} from "./commun";

const ONGLETS: { id: FiltreAnalyses; libelle: string }[] = [
  { id: "A_AFFECTER", libelle: "À affecter" },
  { id: "AFFECTEES", libelle: "Affectées" },
  { id: "EN_RETARD", libelle: "En retard" },
];

/** Une analyse s'affecte seulement avec un échantillon conforme reçu et une facture au moins en partie payée. */
function blocage(analyse: AnalyseTravail): string | null {
  if (analyse.etatEchantillon !== "CONFORME") {
    return analyse.etatEchantillon === "NON_CONFORME"
      ? "Échantillon non conforme"
      : "Échantillon non reçu";
  }
  if (analyse.etatPaiement !== "PARTIELLE" && analyse.etatPaiement !== "PAYEE") return "Aucun paiement";
  return null;
}

const ECHANTILLON: Record<string, [string, string]> = {
  CONFORME: ["Échantillon reçu", "bg-emerald-50 text-emerald-800"],
  NON_CONFORME: ["Échantillon non conforme", "bg-rose-50 text-rose-800"],
  ATTENDU: ["Échantillon attendu", "bg-amber-50 text-amber-900"],
};
const PAIEMENT: Record<string, [string, string]> = {
  PAYEE: ["Payée", "bg-emerald-50 text-emerald-800"],
  PARTIELLE: ["Payée en partie", "bg-sky-50 text-sky-800"],
  NON_PAYEE: ["Non payée", "bg-amber-50 text-amber-900"],
  AUCUNE_FACTURE: ["Sans facture", "bg-surface-alt text-muted-foreground"],
};

function Pastille({
  valeur,
  table,
}: {
  valeur: string | undefined;
  table: Record<string, [string, string]>;
}) {
  const [libelle, classes] = table[valeur ?? ""] ?? ["—", "bg-surface-alt text-muted-foreground"];
  return (
    <span
      className={`rounded-full px-2 py-0.5 text-[11px] font-semibold whitespace-nowrap ${classes}`}
    >
      {libelle}
    </span>
  );
}

/** Durée estimée du catalogue (minutes) en texte lisible. */
function duree(minutes: number): string {
  if (minutes < 60) return `${minutes} min`;
  if (minutes < 1440)
    return minutes % 60 === 0
      ? `${minutes / 60} h`
      : `${Math.floor(minutes / 60)} h ${minutes % 60} min`;
  const jours = Math.round((minutes / 1440) * 10) / 10;
  return `${jours} j`;
}

export function PagePlanification({
  filtre,
  onFiltre,
}: {
  filtre: FiltreAnalyses;
  onFiltre: (filtre: FiltreAnalyses) => void;
}) {
  const queryClient = useQueryClient();
  const [selection, setSelection] = useState<number[]>([]);
  const [dialogue, setDialogue] = useState(false);
  const [recherche, setRecherche] = useState("");
  const [domaine, setDomaine] = useState("");
  const [technicien, setTechnicien] = useState("");
  const [pretes, setPretes] = useState(true);
  const [aClore, setAClore] = useState<AnalyseTravail | null>(null);

  const analyses = useQuery({
    queryKey: ["responsable-analyses", filtre],
    queryFn: () => listerAnalyses(filtre),
  });
  useEffect(() => setSelection([]), [filtre, domaine, technicien]);
  // Technicien à filtrer après un changement d'onglet (clic sur sa charge depuis « À affecter »).
  const technicienAttendu = useRef("");
  useEffect(() => {
    setTechnicien(technicienAttendu.current);
    technicienAttendu.current = "";
  }, [filtre]);

  const domaines = useMemo(() => {
    const parCode = new Map<string, string>();
    for (const a of analyses.data ?? [])
      if (a.domaineCode) parCode.set(a.domaineCode, a.domaineLibelle ?? a.domaineCode);
    return [...parCode.entries()].sort((x, y) => x[1].localeCompare(y[1], "fr"));
  }, [analyses.data]);
  const techniciensListes = useMemo(() => {
    const parId = new Map<number, string>();
    for (const a of analyses.data ?? [])
      if (a.technicienId != null)
        parId.set(a.technicienId, a.technicienNom ?? `#${a.technicienId}`);
    return [...parId.entries()].sort((x, y) => x[1].localeCompare(y[1], "fr"));
  }, [analyses.data]);

  // Le serveur renvoie les demandes les plus récentes d'abord ; on garde cet ordre en regroupant.
  const groupes = useMemo(() => {
    const parDemande = new Map<number, AnalyseTravail[]>();
    (analyses.data ?? [])
      .filter((a) => !domaine || a.domaineCode === domaine)
      .filter((a) => !technicien || String(a.technicienId) === technicien)
      .filter(
        (a) => !(pretes && filtre === "A_AFFECTER") || blocage(a) === null || a.technicienDesactive,
      )
      .filter(
        (a) =>
          !recherche.trim() ||
          contient(a.demandeReference, recherche) ||
          contient(a.demandeTitre, recherche) ||
          contient(a.essaiLibelle, recherche) ||
          contient(a.technicienNom, recherche),
      )
      .forEach((analyse) => {
        parDemande.set(analyse.demandeId, [...(parDemande.get(analyse.demandeId) ?? []), analyse]);
      });
    return [...parDemande.values()];
  }, [analyses.data, recherche, domaine, technicien, pretes, filtre]);
  const enAttente =
    filtre === "A_AFFECTER" ? (analyses.data ?? []).filter((a) => blocage(a) !== null).length : 0;

  const choisies = (analyses.data ?? []).filter((analyse) => selection.includes(analyse.id));
  const affectable = (analyse: AnalyseTravail) => blocage(analyse) === null;
  const selectionReaffectation = choisies.some((analyse) => analyse.technicienId != null);
  // Charge de chaque technicien, visible avant de choisir les analyses à confier.
  const charges = useQuery({ queryKey: ["responsable-techniciens"], queryFn: listerTechniciens });
  // Affectation groupée : analyses prêtes d'un même domaine, toutes demandes confondues.
  const parDomaine = useMemo(() => {
    if (filtre !== "A_AFFECTER") return [];
    const groupesDomaine = new Map<string, { libelle: string; ids: number[] }>();
    for (const analyse of groupes.flat()) {
      if (!affectable(analyse) || !analyse.domaineCode) continue;
      const g = groupesDomaine.get(analyse.domaineCode) ?? { libelle: analyse.domaineLibelle ?? analyse.domaineCode, ids: [] };
      g.ids.push(analyse.id);
      groupesDomaine.set(analyse.domaineCode, g);
    }
    return [...groupesDomaine.entries()].sort((x, y) => y[1].ids.length - x[1].ids.length);
  }, [groupes, filtre]);
  const domainesSelection = new Set(choisies.map((analyse) => analyse.domaineCode ?? ""));
  const basculer = (id: number, coche: boolean) =>
    setSelection((courant) =>
      coche ? [...new Set([...courant, id])] : courant.filter((element) => element !== id),
    );

  return (
    <Container className="py-8">
      <EnTeteResponsable
        icone={CalendarClock}
        titre="Planification"
        description="Affectez aux techniciens les analyses prêtes : échantillon conforme reçu et facture payée, au moins en partie."
        action={
          <Actualisation
            misAJour={analyses.dataUpdatedAt}
            enCours={analyses.isFetching}
            onActualiser={() => void analyses.refetch()}
          />
        }
      />

      <BarreFiltres>
        <div
          className="flex shrink-0 gap-1 rounded-xl bg-surface-alt p-1"
          role="tablist"
          aria-label="Filtrer les analyses"
        >
          {ONGLETS.map((onglet) => (
            <button
              key={onglet.id}
              type="button"
              role="tab"
              aria-selected={filtre === onglet.id}
              onClick={() => onFiltre(onglet.id)}
              className={`flex-1 rounded-lg px-3 py-1.5 text-sm font-semibold whitespace-nowrap focus-visible:outline-2 focus-visible:outline-brand-900 lg:flex-none ${
                filtre === onglet.id
                  ? "bg-brand-900 text-primary-foreground shadow-sm"
                  : "text-brand-900 hover:bg-card"
              }`}
            >
              {onglet.libelle}
            </button>
          ))}
        </div>
        <Recherche
          className="w-full lg:flex-1"
          valeur={recherche}
          onChange={setRecherche}
          placeholder="Rechercher une demande, une analyse, un technicien…"
        />
        {filtre === "A_AFFECTER" && (
          <button
            type="button"
            aria-pressed={pretes}
            onClick={() => setPretes(!pretes)}
            title="Prêtes : échantillon conforme reçu et facture au moins en partie payée"
            className={`inline-flex h-10 shrink-0 items-center justify-center gap-2 rounded-xl border px-3 text-sm font-semibold whitespace-nowrap ${
              pretes
                ? "border-brand-900 bg-brand-900/5 text-brand-900"
                : "border-brand-900/15 bg-card text-ink-900"
            }`}
          >
            {pretes ? "Prêtes uniquement" : "Toutes"}
            {enAttente > 0 && (
              <span className="rounded-full bg-amber-100 px-2 text-[11px] leading-4 text-amber-900">
                {enAttente} en attente
              </span>
            )}
          </button>
        )}
        <FiltreSelect
          className="w-full lg:w-44"
          libelle="Filtrer par domaine"
          tous="Tous les domaines"
          valeur={domaine}
          onChange={setDomaine}
          options={domaines}
        />
        {filtre !== "A_AFFECTER" && (
          <FiltreSelect
            className="w-full lg:w-48"
            libelle="Filtrer par technicien"
            tous="Tous les techniciens"
            valeur={technicien}
            onChange={setTechnicien}
            options={techniciensListes.map(([id, nom]) => [String(id), nom])}
          />
        )}
        <Button
          className="h-10 shrink-0"
          icon={<UserCheck className="size-4" aria-hidden="true" />}
          iconPosition="left"
          disabled={selection.length === 0}
          onClick={() => setDialogue(true)}
        >
          {filtre !== "A_AFFECTER" || selectionReaffectation ? "Réaffecter" : "Affecter"}
          {selection.length > 0 ? ` (${selection.length})` : ""}
        </Button>
      </BarreFiltres>

      {(charges.data?.length ?? 0) > 0 && (
        <section aria-label="Charge des techniciens" className="mb-4 rounded-2xl border border-brand-900/10 bg-card p-3">
          <p className="mb-2 text-xs font-semibold text-muted-foreground">Charge actuelle des techniciens</p>
          <ul className="flex gap-2 overflow-x-auto pb-1">
            {[...(charges.data ?? [])]
              .sort((x, y) => x.aFaire + x.enCours - (y.aFaire + y.enCours))
              .map((t) => {
                const charge = t.aFaire + t.enCours;
                return (
                  <li key={t.id} className="shrink-0">
                    <button
                      type="button"
                      onClick={() => {
                        if (filtre === "A_AFFECTER") {
                          technicienAttendu.current = String(t.id);
                          onFiltre("AFFECTEES");
                        } else {
                          setTechnicien(String(t.id));
                        }
                      }}
                      title="Voir les analyses confiées à ce technicien"
                      className="flex min-w-44 flex-col rounded-xl border border-brand-900/10 bg-surface-alt px-3 py-2 text-left hover:border-brand-900/30"
                    >
                      <span className="truncate text-sm font-semibold text-ink-900">{t.nomComplet}</span>
                      <span className="text-[11px] text-muted-foreground">
                        {t.aFaire} à faire · {t.enCours} en cours
                        {t.enRetard > 0 ? <span className="font-semibold text-rose-700"> · {t.enRetard} en retard</span> : ""}
                      </span>
                      <span className="mt-1.5 h-1.5 w-full overflow-hidden rounded-full bg-brand-900/10" aria-hidden="true">
                        <span
                          className={`block h-full rounded-full ${charge >= 10 ? "bg-rose-500" : charge >= 5 ? "bg-amber-500" : "bg-emerald-500"}`}
                          style={{ width: `${Math.min(100, charge * 10)}%` }}
                        />
                      </span>
                    </button>
                  </li>
                );
              })}
          </ul>
        </section>
      )}

      {parDomaine.length > 0 && (
        <section aria-label="Affecter par domaine" className="mb-4 flex flex-wrap items-center gap-2 rounded-2xl border border-brand-900/10 bg-card p-3">
          <span className="inline-flex items-center gap-1.5 text-xs font-semibold text-muted-foreground">
            <Layers className="size-4" aria-hidden="true" /> Affecter par domaine :
          </span>
          {parDomaine.map(([code, g]) => (
            <Button
              key={code}
              size="sm"
              variant="secondary"
              onClick={() => {
                setSelection(g.ids);
                setDialogue(true);
              }}
            >
              {g.libelle} · {g.ids.length} prête{g.ids.length > 1 ? "s" : ""}
            </Button>
          ))}
        </section>
      )}

      {domainesSelection.size > 1 && (
        <p className="mb-4 rounded-2xl border border-amber-200 bg-amber-50 px-4 py-2 text-xs text-amber-900">
          La sélection mêle {domainesSelection.size} domaines : seul un technicien qui les couvre tous pourra la recevoir.
          Pour confier chaque domaine à son technicien, utilisez « Affecter par domaine ».
        </p>
      )}

      <EtatChargement
        chargement={analyses.isLoading}
        erreur={analyses.isError}
        vide={!analyses.isLoading && groupes.length === 0}
        messageVide={
          recherche.trim() || domaine || technicien
            ? "Aucune analyse ne correspond aux filtres."
            : filtre === "A_AFFECTER"
              ? "Toutes les analyses sont affectées."
              : filtre === "EN_RETARD"
                ? "Aucune analyse en retard."
                : "Aucune analyse affectée en cours."
        }
        onReessayer={() => void analyses.refetch()}
      />

      <div className="flex flex-col gap-4">
        {groupes.map((groupe) => {
          const premiere = groupe[0];
          if (!premiere) return null;
          const affectables = groupe.filter(affectable);
          const tousCoches =
            affectables.length > 0 &&
            affectables.every((analyse) => selection.includes(analyse.id));
          return (
            <section
              key={premiere.demandeId}
              className="overflow-hidden rounded-2xl border border-brand-900/10 bg-card"
            >
              <header className="flex flex-wrap items-center justify-between gap-2 border-b border-brand-900/10 bg-surface-alt px-4 py-3">
                <label className="flex items-center gap-3 text-sm font-semibold text-ink-900">
                  <input
                    type="checkbox"
                    className="size-4 accent-brand-900"
                    checked={tousCoches}
                    disabled={affectables.length === 0}
                    aria-label={`Sélectionner toutes les analyses de ${premiere.demandeReference}`}
                    onChange={(event) =>
                      affectables.forEach((analyse) => basculer(analyse.id, event.target.checked))
                    }
                  />
                  {premiere.demandeReference}
                  {premiere.demandeTitre && (
                    <span className="font-normal text-muted-foreground">
                      · {premiere.demandeTitre}
                    </span>
                  )}
                </label>
                <div className="flex items-center gap-3 text-xs text-muted-foreground">
                  <Pastille valeur={premiere.etatPaiement} table={PAIEMENT} />
                  <span>
                    Reçue le {formaterDate(premiere.demandeDateSoumission)} · {groupe.length}{" "}
                    analyse(s)
                  </span>
                  <Link
                    to="/app/demandes-clients"
                    search={{
                      page: 1,
                      tri: "dateSoumission",
                      direction: "desc",
                      demande: premiere.demandeId,
                    }}
                    className="font-semibold text-brand-900 underline-offset-4 hover:underline"
                  >
                    Voir la demande
                  </Link>
                </div>
              </header>
              <ul>
                {groupe.map((analyse) => (
                  <li
                    key={analyse.id}
                    className="flex flex-wrap items-center gap-3 border-t border-brand-900/5 px-4 py-3 first:border-t-0"
                  >
                    <input
                      type="checkbox"
                      className="size-4 accent-brand-900"
                      checked={selection.includes(analyse.id)}
                      disabled={!affectable(analyse)}
                      title={blocage(analyse) ?? undefined}
                      aria-label={`Sélectionner ${analyse.essaiLibelle ?? analyse.code}`}
                      onChange={(event) => basculer(analyse.id, event.target.checked)}
                    />
                    <div className="min-w-0 flex-1">
                      <p className="font-semibold text-ink-900">
                        {analyse.essaiLibelle ?? analyse.code}
                      </p>
                      <p className="text-xs text-muted-foreground">
                        {analyse.domaineLibelle ?? "Sans domaine"}
                        {analyse.dureeEstimeeMinutes != null
                          ? ` · ${duree(analyse.dureeEstimeeMinutes)} estimé(s)`
                          : ""}
                        {analyse.technicienNom ? ` · ${analyse.technicienNom}` : ""}
                        {analyse.dateAttribution
                          ? ` · affectée le ${formaterDate(analyse.dateAttribution)}`
                          : ""}
                        {analyse.echeance ? ` · échéance ${formaterDate(analyse.echeance)}` : ""}
                      </p>
                      {analyse.technicienDesactive && (
                        <span className="mt-1 inline-flex rounded-full bg-rose-100 px-2 py-0.5 text-[11px] font-semibold text-rose-800">
                          Technicien désactivé
                        </span>
                      )}
                    </div>
                    <Pastille valeur={analyse.etatEchantillon} table={ECHANTILLON} />
                    {blocage(analyse) && (
                      <span className="text-[11px] font-semibold text-amber-900">
                        Non affectable : {blocage(analyse)?.toLowerCase()}
                      </span>
                    )}
                    {/* La pastille d'échantillon dit déjà ce qui bloque : pas de second badge identique. */}
                    {(analyse.enRetard || !bloqueeParEchantillon(analyse)) && (
                      <BadgeStatutAnalyse analyse={analyse} />
                    )}
                    {cloturable(analyse) && (
                      <Button size="sm" variant="ghost" onClick={() => setAClore(analyse)}>
                        Non réalisable
                      </Button>
                    )}
                  </li>
                ))}
              </ul>
            </section>
          );
        })}
      </div>

      <DialogueNonRealisable
        analyse={aClore}
        onFermer={() => setAClore(null)}
        onClos={async () => {
          setAClore(null);
          await queryClient.invalidateQueries({ queryKey: ["responsable-analyses"] });
          await queryClient.invalidateQueries({ queryKey: ["responsable-suivi"] });
        }}
      />

      <DialogueAffectation
        ouvert={dialogue}
        analyses={choisies}
        onFermer={() => setDialogue(false)}
        onAffecte={async () => {
          setDialogue(false);
          setSelection([]);
          await queryClient.invalidateQueries({ queryKey: ["responsable-analyses"] });
          await queryClient.invalidateQueries({ queryKey: ["responsable-suivi"] });
          await queryClient.invalidateQueries({ queryKey: ["responsable-techniciens"] });
        }}
      />
    </Container>
  );
}

/**
 * Analyse non démarrée sans échantillon conforme : elle ne peut être ni affectée ni démarrée.
 * Le responsable peut la clore si le laboratoire ne la réalisera pas.
 */
function cloturable(analyse: AnalyseTravail): boolean {
  const nonDemarree = !analyse.statut || analyse.statut === "ATTENTE_ECHANTILLON";
  return nonDemarree && analyse.etatEchantillon !== "CONFORME";
}

function DialogueNonRealisable({
  analyse,
  onFermer,
  onClos,
}: {
  analyse: AnalyseTravail | null;
  onFermer: () => void;
  onClos: () => Promise<void>;
}) {
  const [motif, setMotif] = useState("");
  useEffect(() => setMotif(""), [analyse]);
  const cloture = useMutation({
    mutationFn: () => declarerNonRealisable((analyse as AnalyseTravail).id, motif.trim()),
    onSuccess: async () => {
      toast.success("Analyse déclarée non réalisable.");
      await onClos();
    },
    onError: (erreur) => toast.error(messageErreur(erreur, "La clôture de l'analyse a échoué.")),
  });
  return (
    <Dialogue
      ouvert={analyse != null}
      titre={`Analyse non réalisable : ${analyse?.essaiLibelle ?? analyse?.code ?? ""}`}
      description={
        analyse?.etatEchantillon === "NON_CONFORME"
          ? "L'échantillon reçu est non conforme. Si aucun échantillon de remplacement ne sera reçu, l'analyse est close. Si toutes les analyses de la demande sont closes, la demande est annulée et l'administrateur est prévenu pour l'avoir."
          : "Aucun échantillon n'a été reçu. Si l'analyse ne sera pas réalisée, elle est close. Si toutes les analyses de la demande sont closes, la demande est annulée et l'administrateur est prévenu pour l'avoir."
      }
      onFermer={onFermer}
    >
      <div className="flex flex-col gap-4 text-sm">
        <div className="flex flex-col gap-1.5">
          <Label htmlFor="motif-non-realisable">Motif (obligatoire, inscrit au journal)</Label>
          <Textarea
            id="motif-non-realisable"
            rows={3}
            maxLength={500}
            value={motif}
            onChange={(event) => setMotif(event.target.value)}
          />
        </div>
        <div className="flex justify-end gap-2">
          <Button variant="ghost" onClick={onFermer}>
            Annuler
          </Button>
          <Button
            loading={cloture.isPending}
            disabled={motif.trim().length < 5}
            onClick={() => cloture.mutate()}
          >
            Déclarer non réalisable
          </Button>
        </div>
      </div>
    </Dialogue>
  );
}

function DialogueAffectation({
  ouvert,
  analyses,
  onFermer,
  onAffecte,
}: {
  ouvert: boolean;
  analyses: AnalyseTravail[];
  onFermer: () => void;
  onAffecte: () => Promise<void>;
}) {
  const [technicienId, setTechnicienId] = useState<number | null>(null);
  const [datePrevue, setDatePrevue] = useState("");
  const [motif, setMotif] = useState("");
  const techniciens = useQuery({
    queryKey: ["responsable-techniciens"],
    queryFn: listerTechniciens,
    enabled: ouvert,
  });

  useEffect(() => {
    if (ouvert) {
      setTechnicienId(null);
      setDatePrevue("");
      setMotif("");
    }
  }, [ouvert]);

  // Réaffectation : une des analyses est déjà confiée à un autre technicien que celui choisi.
  const reaffectees =
    technicienId == null
      ? []
      : analyses.filter((a) => a.technicienId != null && a.technicienId !== technicienId);
  const motifManquant = reaffectees.length > 0 && !motif.trim();
  const estReaffectation = analyses.some((analyse) => analyse.technicienId != null);
  const affectation = useMutation({
    mutationFn: () =>
      affecterAnalyses(
        analyses.map((a) => a.id),
        technicienId as number,
        datePrevue || undefined,
        reaffectees.length > 0 ? motif.trim() : undefined,
      ),
    onSuccess: async () => {
      toast.success(`${analyses.length} analyse(s) affectée(s).`);
      await onAffecte();
    },
    onError: (erreur) => toast.error(messageErreur(erreur, "L'affectation a échoué.")),
  });

  return (
    <Dialogue
      ouvert={ouvert}
      titre={`${estReaffectation ? "Réaffecter" : "Affecter"} ${analyses.length} analyse(s)`}
      description="Les techniciens les moins chargés sont proposés en premier. Seuls ceux qui couvrent le domaine des analyses peuvent être choisis."
      onFermer={onFermer}
    >
      <div className="flex flex-col gap-4 text-sm">
        {techniciens.isLoading && (
          <p className="text-muted-foreground">Chargement des techniciens…</p>
        )}
        {techniciens.data?.length === 0 && (
          <p className="rounded-2xl bg-surface-alt px-4 py-3 text-ink-900">
            Aucun technicien actif dans le laboratoire.
          </p>
        )}
        <fieldset className="flex max-h-72 flex-col gap-2 overflow-y-auto">
          <legend className="sr-only">Technicien</legend>
          {[...(techniciens.data ?? [])]
            .map((technicien) => ({
              technicien,
              couvre:
                technicien.domaines.length > 0 &&
                analyses.every((a) => a.domaineCode != null && technicien.domaines.includes(a.domaineCode)),
            }))
            // Ceux qui couvrent les domaines d'abord, du moins chargé au plus chargé.
            .sort((x, y) =>
              x.couvre !== y.couvre
                ? x.couvre ? -1 : 1
                : x.technicien.aFaire + x.technicien.enCours - (y.technicien.aFaire + y.technicien.enCours),
            )
            .map(({ technicien, couvre }) => {
            const sansDomaine = technicien.domaines.length === 0;
            return (
              <label
                key={technicien.id}
                className={`flex items-center gap-3 rounded-2xl border px-4 py-3 ${
                  !couvre
                    ? "cursor-not-allowed opacity-50"
                    : technicienId === technicien.id
                      ? "border-brand-900 bg-brand-900/5"
                      : "border-brand-900/10"
                }`}
              >
                <input
                  type="radio"
                  name="technicien"
                  className="size-4 accent-brand-900"
                  disabled={!couvre}
                  checked={technicienId === technicien.id}
                  onChange={() => setTechnicienId(technicien.id)}
                />
                <div className="min-w-0 flex-1">
                  <p className="font-semibold text-ink-900">{technicien.nomComplet}</p>
                  <p className="text-xs text-muted-foreground">
                    {sansDomaine ? "Aucun domaine attribué" : technicien.domaines.join(", ")}
                    {!couvre && !sansDomaine ? " · domaine non couvert" : ""}
                  </p>
                </div>
                <div className="flex gap-1">
                  <Badge size="sm" variant="outline">
                    {technicien.aFaire} à faire · {technicien.enCours} en cours
                  </Badge>
                  {technicien.enRetard > 0 && (
                    <Badge size="sm" variant="dark">
                      {technicien.enRetard} en retard
                    </Badge>
                  )}
                </div>
              </label>
            );
          })}
        </fieldset>
        <div className="flex max-w-xs flex-col gap-1.5">
          <Label htmlFor="date-prevue">Début prévu (facultatif)</Label>
          <Input
            id="date-prevue"
            type="date"
            min={new Date().toLocaleDateString("en-CA", { timeZone: "Africa/Casablanca" })}
            value={datePrevue}
            onChange={(event) => setDatePrevue(event.target.value)}
          />
        </div>
        {reaffectees.length > 0 && (
          <div className="flex flex-col gap-1.5 rounded-2xl border border-amber-200 bg-amber-50 p-3">
            <Label htmlFor="motif-reaffectation">Motif de la réaffectation (obligatoire)</Label>
            <p className="text-xs text-amber-900">
              {reaffectees.length} analyse(s) déjà confiée(s) à{" "}
              {[...new Set(reaffectees.map((a) => a.technicienNom ?? "un autre technicien"))].join(
                ", ",
              )}
              . Le motif est inscrit au journal d'audit.
            </p>
            <Textarea
              id="motif-reaffectation"
              rows={2}
              maxLength={500}
              value={motif}
              onChange={(event) => setMotif(event.target.value)}
            />
          </div>
        )}
        <div className="flex justify-end gap-2">
          <Button variant="ghost" onClick={onFermer}>
            Annuler
          </Button>
          <Button
            loading={affectation.isPending}
            disabled={technicienId == null || motifManquant}
            onClick={() => affectation.mutate()}
          >
            Affecter
          </Button>
        </div>
      </div>
    </Dialogue>
  );
}
